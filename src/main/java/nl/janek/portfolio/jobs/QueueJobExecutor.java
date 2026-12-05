package nl.janek.portfolio.jobs;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** SQL leases count crashes as attempts; handler work remains protected by the row lock. */
@Service
@ConditionalOnProperty(name = "jobs.delivery", havingValue = "storage-queue")
public class QueueJobExecutor {
  private final JdbcClient jdbc;
  private final JobQueue queue;
  private final Map<JobType, JobHandler> handlers;
  private final TransactionTemplate transaction;

  public QueueJobExecutor(
      JdbcClient jdbc,
      JobQueue queue,
      List<JobHandler> handlers,
      PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.queue = queue;
    this.handlers =
        handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
    transaction = new TransactionTemplate(manager);
    transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  private record Claim(BackgroundJob job, UUID token, Duration delay) {}

  /** ZERO means acknowledge; positive delay means keep the notification for a later attempt. */
  public Duration execute(JobSignal signal) {
    var claim = transaction.execute(status -> claim(signal));
    if (claim.job() == null) return claim.delay();
    try {
      transaction.executeWithoutResult(
          status -> {
            var job = queue.lock(signal.id());
            if (!claim.token().equals(job.lockToken()) || !job.status().equals("RUNNING")) return;
            var handler = handler(job);
            handler.retrying(job.target());
            handler.execute(job.target());
            jdbc.sql(
                    "UPDATE background_jobs SET status='SUCCEEDED',finished_at=CURRENT_TIMESTAMP,last_error=NULL,locked_until=NULL,lock_token=NULL WHERE id=:id")
                .param("id", job.id())
                .update();
          });
      return Duration.ZERO;
    } catch (RuntimeException error) {
      return transaction.execute(status -> failed(signal, claim.token(), error));
    }
  }

  private Claim claim(JobSignal signal) {
    boolean current =
        jdbc.sql(
                "SELECT EXISTS(SELECT 1 FROM background_jobs WHERE id=:id AND jobrunr_id=:generation AND delivery_mode='storage-queue')")
            .param("id", signal.id())
            .param("generation", signal.generation())
            .query(Boolean.class)
            .single();
    if (!current) return new Claim(null, null, Duration.ZERO);
    var selected =
        jdbc.sql(
                "SELECT id FROM background_jobs WHERE id=:id AND jobrunr_id=:generation AND delivery_mode='storage-queue' FOR UPDATE SKIP LOCKED")
            .param("id", signal.id())
            .param("generation", signal.generation())
            .query(Long.class)
            .optional();
    if (selected.isEmpty()) return new Claim(null, null, Duration.ofSeconds(30));
    var job = queue.find(signal.id());
    if (List.of("SUCCEEDED", "FAILED").contains(job.status()))
      return new Claim(null, null, Duration.ZERO);
    Instant now = Instant.now();
    Instant due = job.status().equals("RUNNING") ? job.lockedUntil() : job.availableAt();
    if (due != null && due.isAfter(now))
      return new Claim(null, null, Duration.between(now, due).plusSeconds(1));
    if (job.attempts() >= job.maxAttempts()) {
      queue.terminalFailure(job.id());
      handler(job).failed(job.target());
      return new Claim(null, null, Duration.ZERO);
    }
    UUID token = UUID.randomUUID();
    jdbc.sql(
            "UPDATE background_jobs SET status='RUNNING',attempts=attempts+1,lock_token=:token,locked_until=CURRENT_TIMESTAMP + INTERVAL '5 minutes' WHERE id=:id")
        .param("token", token)
        .param("id", job.id())
        .update();
    return new Claim(job, token, Duration.ZERO);
  }

  private Duration failed(JobSignal signal, UUID token, RuntimeException error) {
    var job = queue.lock(signal.id());
    if (!token.equals(job.lockToken()) || !job.status().equals("RUNNING")) return Duration.ZERO;
    boolean terminal = job.attempts() >= job.maxAttempts();
    var delay = retryDelay(job.attempts());
    jdbc.sql(
            "UPDATE background_jobs SET status=:state,available_at=CURRENT_TIMESTAMP + (:delay * INTERVAL '1 second'),last_error=:error,locked_until=NULL,lock_token=NULL,finished_at=CASE WHEN :terminal THEN CURRENT_TIMESTAMP ELSE NULL END WHERE id=:id")
        .param("state", terminal ? "FAILED" : "PENDING")
        .param("delay", delay.toSeconds())
        .param("error", error.getClass().getSimpleName())
        .param("terminal", terminal)
        .param("id", job.id())
        .update();
    if (terminal) handler(job).failed(job.target());
    return terminal ? Duration.ZERO : delay;
  }

  static Duration retryDelay(int attempt) {
    return Duration.ofSeconds(
        switch (attempt) {
          case 1 -> 5;
          case 2 -> 20;
          case 3 -> 80;
          default -> 300;
        });
  }

  private JobHandler handler(BackgroundJob job) {
    var handler = handlers.get(job.type());
    if (handler == null) throw new IllegalStateException("No handler for " + job.type());
    return handler;
  }
}
