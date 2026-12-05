package nl.janek.portfolio.jobs;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

class QueueExecutionIntegrationTests {
  private static final PostgreSQLContainer DATABASE =
      new PostgreSQLContainer("postgres:18")
          .withLabel("portfolio.check", "queue-sql")
          .withCreateContainerCmdModifier(
              cmd ->
                  cmd.getHostConfig()
                      .withMemory(384L * 1024 * 1024)
                      .withMemorySwap(384L * 1024 * 1024)
                      .withNanoCPUs(1_000_000_000L));
  private JdbcTemplate jdbc;
  private JdbcClient client;
  private JobQueue queue;
  private QueueJobExecutor executor;
  private TransactionTemplate transaction;
  private JobMessages messages;
  private JobHandler handler;

  @BeforeAll
  static void start() {
    DATABASE.start();
  }

  @AfterAll
  static void stop() {
    DATABASE.stop();
  }

  @BeforeEach
  void setup() {
    var source =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    jdbc = new JdbcTemplate(source);
    jdbc.execute("CREATE TABLE IF NOT EXISTS queue_effects (target TEXT PRIMARY KEY)");
    jdbc.update("DELETE FROM background_jobs");
    jdbc.update("DELETE FROM queue_effects");
    client = JdbcClient.create(source);
    var manager = new DataSourceTransactionManager(source);
    transaction = new TransactionTemplate(manager);
    messages = mock(JobMessages.class);
    queue = new JobQueue(client, "storage-queue", Optional.of(new QueueNotifications(messages)));
    handler = mock(JobHandler.class);
    when(handler.type()).thenReturn(JobType.CONTACT_EMAIL);
    doAnswer(
            call -> {
              jdbc.update(
                  "INSERT INTO queue_effects(target) VALUES (?)",
                  call.getArgument(0, String.class));
              return null;
            })
        .when(handler)
        .execute(anyString());
    executor = new QueueJobExecutor(client, queue, List.of(handler), manager);
  }

  private JobSignal enqueue() {
    transaction.executeWithoutResult(status -> queue.enqueue(JobType.CONTACT_EMAIL, "target"));
    return signal();
  }

  private JobSignal signal() {
    return client
        .sql("SELECT id,jobrunr_id FROM background_jobs WHERE target='target'")
        .query((rs, n) -> new JobSignal(rs.getLong("id"), rs.getObject("jobrunr_id", UUID.class)))
        .single();
  }

  @Test
  void rollbackSendsNothingAndCommittedDuplicatesCoalesce() {
    transaction.executeWithoutResult(
        status -> {
          queue.enqueue(JobType.CONTACT_EMAIL, "rolled-back");
          status.setRollbackOnly();
        });
    verifyNoInteractions(messages);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM background_jobs", Integer.class)).isZero();
    var signal = enqueue();
    enqueue();
    verify(messages, times(1)).send(signal);
  }

  @Test
  void duplicateSignalsExecuteOnceAndDoNotCountAsExtraAttempts() {
    var signal = enqueue();
    assertThat(executor.execute(signal)).isZero();
    assertThat(executor.execute(signal)).isZero();
    assertThat(queue.find(signal.id()).status()).isEqualTo("SUCCEEDED");
    assertThat(queue.find(signal.id()).attempts()).isEqualTo(1);
    verify(handler, times(1)).execute("target");
  }

  @Test
  void failedWorkRollsBackAndWaitsUntilItsPersistedRetryTime() {
    var signal = enqueue();
    doAnswer(
            call -> {
              jdbc.update("INSERT INTO queue_effects(target) VALUES ('rolled-back-effect')");
              throw new IllegalStateException("Do not retain private exception details");
            })
        .doNothing()
        .when(handler)
        .execute("target");
    assertThat(executor.execute(signal)).isEqualTo(Duration.ofSeconds(5));
    assertThat(queue.find(signal.id()).status()).isEqualTo("PENDING");
    assertThat(queue.find(signal.id()).lastError()).isEqualTo("IllegalStateException");
    assertThat(jdbc.queryForObject("SELECT count(*) FROM queue_effects", Integer.class)).isZero();
    assertThat(executor.execute(signal)).isPositive();
    assertThat(queue.find(signal.id()).attempts()).isEqualTo(1);
    jdbc.update("UPDATE background_jobs SET available_at=CURRENT_TIMESTAMP - INTERVAL '1 second'");
    assertThat(executor.execute(signal)).isZero();
    assertThat(queue.find(signal.id()).attempts()).isEqualTo(2);
  }

  @Test
  void finalFailureIsNotAutomaticallyRetriedAndOldGenerationsCannotRunManualRetries() {
    var old = enqueue();
    jdbc.update("UPDATE background_jobs SET max_attempts=1");
    doThrow(new IllegalStateException()).when(handler).execute("target");
    assertThat(executor.execute(old)).isZero();
    assertThat(queue.find(old.id()).status()).isEqualTo("FAILED");
    executor.execute(old);
    verify(handler, times(1)).failed("target");
    transaction.executeWithoutResult(status -> queue.retry(queue.find(old.id())));
    var fresh = signal();
    assertThat(fresh.generation()).isNotEqualTo(old.generation());
    assertThat(executor.execute(old)).isZero();
    assertThat(queue.find(old.id()).attempts()).isZero();
    doNothing().when(handler).execute("target");
    assertThat(executor.execute(fresh)).isZero();
    assertThat(queue.find(old.id()).status()).isEqualTo("SUCCEEDED");
  }

  @Test
  void expiredCrashLeasesAreRecoveredAndCountAgainstTheRetryLimit() {
    var signal = enqueue();
    jdbc.update(
        "UPDATE background_jobs SET status='RUNNING',attempts=1,lock_token=gen_random_uuid(),locked_until=CURRENT_TIMESTAMP - INTERVAL '1 second'");
    assertThat(executor.execute(signal)).isZero();
    assertThat(queue.find(signal.id()).attempts()).isEqualTo(2);
    assertThat(queue.find(signal.id()).status()).isEqualTo("SUCCEEDED");
  }

  @Test
  void repeatedCrashesCannotBypassTheMaximumAttemptCount() {
    var signal = enqueue();
    jdbc.update(
        "UPDATE background_jobs SET status='RUNNING',attempts=max_attempts,lock_token=gen_random_uuid(),locked_until=CURRENT_TIMESTAMP - INTERVAL '1 second'");
    assertThat(executor.execute(signal)).isZero();
    assertThat(queue.find(signal.id()).status()).isEqualTo("FAILED");
    assertThat(queue.find(signal.id()).lockToken()).isNull();
    verify(handler, never()).execute(anyString());
    verify(handler).failed("target");
  }

  @Test
  void overlappingDeliveriesDoNotRunTheSameHandlerConcurrently() throws Exception {
    var signal = enqueue();
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    doAnswer(
            call -> {
              entered.countDown();
              if (!release.await(5, TimeUnit.SECONDS))
                throw new IllegalStateException("test timeout");
              return null;
            })
        .when(handler)
        .execute("target");
    try (var thread = Executors.newSingleThreadExecutor()) {
      var first = thread.submit(() -> executor.execute(signal));
      try {
        assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(executor.execute(signal)).isEqualTo(Duration.ofSeconds(30));
      } finally {
        release.countDown();
      }
      assertThat(first.get(3, TimeUnit.SECONDS)).isZero();
    }
    verify(handler, times(1)).execute("target");
  }

  @Test
  void reconciliationRestoresMissingSignalsWithoutTakingOverLegacyWork() {
    var signal = enqueue();
    reset(messages);
    jdbc.update(
        "INSERT INTO background_jobs(type,target,delivery_mode) VALUES ('CONTACT_EMAIL','legacy','jobrunr')");
    new QueueReconciler(client, messages).runOnce();
    verify(messages).send(signal);
    verifyNoMoreInteractions(messages);
  }
}
