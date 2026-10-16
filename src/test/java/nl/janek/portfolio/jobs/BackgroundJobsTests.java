package nl.janek.portfolio.jobs;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class BackgroundJobsTests {
  @Test
  void completedJobsAreNotRepeatedAndFailuresReachJobRunr() {
    var queue = mock(JobQueue.class);
    var handler = mock(JobHandler.class);
    when(handler.type()).thenReturn(JobType.CONTACT_EMAIL);
    var tx = mock(PlatformTransactionManager.class);
    when(tx.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
    var worker = new BackgroundJobs(queue, List.of(handler), tx);
    when(queue.lock(1)).thenReturn(job("SUCCEEDED"));
    worker.execute(1);
    verify(handler, never()).execute(any());
    when(queue.lock(1)).thenReturn(job("PENDING"));
    var failure = new IllegalStateException("SMTP unavailable");
    doThrow(failure).when(handler).execute("1");
    assertThatThrownBy(() -> worker.execute(1)).isSameAs(failure);
    verify(queue).recordFailure(1, failure);
    verify(queue, never()).completed(1);
  }

  private BackgroundJob job(String state) {
    return new BackgroundJob(
        1,
        JobType.CONTACT_EMAIL,
        "1",
        state,
        0,
        5,
        Instant.EPOCH,
        null,
        null,
        null,
        Instant.EPOCH,
        null);
  }
}
