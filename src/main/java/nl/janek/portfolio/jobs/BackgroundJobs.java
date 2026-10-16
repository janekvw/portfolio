package nl.janek.portfolio.jobs;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Application handlers; JobRunr owns worker threads, retry timing and recovery. */
@Service
public class BackgroundJobs {
  private final JobQueue queue;
  private final Map<JobType, JobHandler> handlers;
  private final TransactionTemplate transaction;

  public BackgroundJobs(
      JobQueue queue, List<JobHandler> handlers, PlatformTransactionManager manager) {
    this.queue = queue;
    this.handlers =
        handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
    transaction = new TransactionTemplate(manager);
    transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  public void execute(long id) {
    try {
      transaction.executeWithoutResult(
          status -> {
            var job = queue.lock(id);
            // Replayed handoffs or dashboard requeues must not repeat completed work.
            if (job.status().equals("SUCCEEDED")) return;
            var handler = handler(job);
            handler.retrying(job.target());
            handler.execute(job.target());
            queue.completed(id);
          });
    } catch (RuntimeException error) {
      transaction.executeWithoutResult(status -> queue.recordFailure(id, error));
      // JobRunr retains the exception and stack trace and decides when to retry.
      throw error;
    }
  }

  public void terminalFailure(long id) {
    transaction.executeWithoutResult(
        status -> {
          var job = queue.lock(id);
          if (job.status().equals("SUCCEEDED")) return;
          queue.terminalFailure(id);
          handler(job).failed(job.target());
        });
  }

  public BackgroundJob retry(long id) {
    return transaction.execute(
        status -> {
          var job = queue.lock(id);
          queue.retry(job);
          handler(job).retrying(job.target());
          return queue.find(id);
        });
  }

  public void requeued(long id) {
    transaction.executeWithoutResult(
        status -> {
          var job = queue.lock(id);
          if (job.status().equals("SUCCEEDED")) return;
          queue.requeued(id);
          handler(job).retrying(job.target());
        });
  }

  private JobHandler handler(BackgroundJob job) {
    var handler = handlers.get(job.type());
    if (handler == null) throw new IllegalStateException("No handler for " + job.type());
    return handler;
  }
}
