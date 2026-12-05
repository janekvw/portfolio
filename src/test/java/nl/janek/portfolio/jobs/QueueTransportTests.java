package nl.janek.portfolio.jobs;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class QueueTransportTests {
  @Test
  void contradictoryQueueRolesFailBeforeStartingServices() {
    var runner =
        new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(QueueModeConfiguration.class);
    runner
        .withPropertyValues("spring.profiles.active=queue-worker")
        .run(context -> assertThat(context).hasNotFailed());
    runner
        .withPropertyValues("spring.profiles.active=queue-worker", "jobs.worker.enabled=true")
        .run(context -> assertThat(context).hasFailed());
    runner
        .withPropertyValues("spring.profiles.active=queue-worker,queue-reconcile")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void signalsAreBoundedIdentifiersAndRoundTrip() {
    var signal = new JobSignal(42, UUID.randomUUID());
    assertThat(JobSignal.decode(signal.encode())).isEqualTo(signal);
    for (String invalid :
        new String[] {
          "",
          "0:" + signal.generation(),
          "-1:" + signal.generation(),
          "9223372036854775808:" + signal.generation(),
          "42:not-a-uuid",
          "private content"
        })
      assertThatThrownBy(() -> JobSignal.decode(invalid))
          .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void notificationsWaitForCommitAndBrokerFailureDoesNotInvalidateSavedContent() {
    var messages = mock(JobMessages.class);
    var notifications = new QueueNotifications(messages);
    var signal = new JobSignal(1, UUID.randomUUID());
    assertThatThrownBy(() -> notifications.afterCommit(signal))
        .isInstanceOf(IllegalStateException.class);
    TransactionSynchronizationManager.initSynchronization();
    try {
      notifications.afterCommit(signal);
      verifyNoInteractions(messages);
      doThrow(new IllegalStateException("unavailable")).when(messages).send(signal);
      assertThatCode(
              () ->
                  TransactionSynchronizationManager.getSynchronizations()
                      .forEach(s -> s.afterCommit()))
          .doesNotThrowAnyException();
      verify(messages).send(signal);
    } finally {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void aWorkerConsumesAtMostOneMessageAndAcknowledgesOnlyAfterExecution() {
    var messages = mock(JobMessages.class);
    var executor = mock(QueueJobExecutor.class);
    var signal = new JobSignal(1, UUID.randomUUID());
    var message = new JobMessages.Message("id", "receipt", signal.encode());
    when(messages.receive()).thenReturn(Optional.of(message));
    when(executor.execute(signal)).thenReturn(Duration.ZERO);
    new QueueJobWorker(messages, executor).runOnce();
    var ordered = inOrder(messages, executor);
    ordered.verify(messages).receive();
    ordered.verify(executor).execute(signal);
    ordered.verify(messages).acknowledge(message);
    ordered.verifyNoMoreInteractions();
  }

  @Test
  void retriesDeferTheSameMessageAndTransportFailuresAreNotAcknowledged() {
    var messages = mock(JobMessages.class);
    var executor = mock(QueueJobExecutor.class);
    var signal = new JobSignal(1, UUID.randomUUID());
    var message = new JobMessages.Message("id", "receipt", signal.encode());
    when(messages.receive()).thenReturn(Optional.of(message));
    when(executor.execute(signal)).thenReturn(Duration.ofSeconds(20));
    var worker = new QueueJobWorker(messages, executor);
    worker.runOnce();
    verify(messages).defer(message, Duration.ofSeconds(20));
    verify(messages, never()).acknowledge(any());
    when(executor.execute(signal)).thenThrow(new IllegalStateException("Database unavailable"));
    assertThatThrownBy(worker::runOnce).isInstanceOf(IllegalStateException.class);
    verify(messages, never()).acknowledge(any());
  }

  @Test
  void malformedAndEmptyNotificationsCannotRunHandlers() {
    var messages = mock(JobMessages.class);
    var executor = mock(QueueJobExecutor.class);
    var message = new JobMessages.Message("id", "receipt", "not a job");
    when(messages.receive()).thenReturn(Optional.empty(), Optional.of(message));
    var worker = new QueueJobWorker(messages, executor);
    worker.runOnce();
    worker.runOnce();
    verify(messages).acknowledge(message);
    verifyNoInteractions(executor);
  }

  @Test
  void applicationRetryDelayIsBoundedIndependentlyOfQueueDeliveryCount() {
    assertThat(QueueJobExecutor.retryDelay(1)).isEqualTo(Duration.ofSeconds(5));
    assertThat(QueueJobExecutor.retryDelay(2)).isEqualTo(Duration.ofSeconds(20));
    assertThat(QueueJobExecutor.retryDelay(3)).isEqualTo(Duration.ofSeconds(80));
    assertThat(QueueJobExecutor.retryDelay(20)).isEqualTo(Duration.ofMinutes(5));
  }
}
