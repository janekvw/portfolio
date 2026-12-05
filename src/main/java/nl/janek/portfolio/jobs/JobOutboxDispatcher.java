package nl.janek.portfolio.jobs;

import static org.jobrunr.scheduling.JobBuilder.aJob;

import java.time.Instant;
import java.util.UUID;
import org.jobrunr.jobs.Job;
import org.jobrunr.jobs.JobDetails;
import org.jobrunr.jobs.JobParameter;
import org.jobrunr.jobs.states.FailedState;
import org.jobrunr.scheduling.JobScheduler;
import org.jobrunr.storage.JobNotFoundException;
import org.jobrunr.storage.StorageProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "jobs.worker.enabled", havingValue = "true", matchIfMissing = true)
public class JobOutboxDispatcher {
  private final JdbcClient jdbc;
  private final JobScheduler scheduler;
  private final StorageProvider storage;

  public JobOutboxDispatcher(JdbcClient jdbc, JobScheduler scheduler, StorageProvider storage) {
    this.jdbc = jdbc;
    this.scheduler = scheduler;
    this.storage = storage;
  }

  @Scheduled(fixedDelayString = "${jobs.outbox.interval-ms:1000}", initialDelay = 1000)
  @Transactional
  public void dispatch() {
    var pending =
        jdbc.sql(
                """
        SELECT id,jobrunr_id,type,target,status,available_at,max_attempts,last_error
        FROM background_jobs
        WHERE delivery_mode='jobrunr' AND jobrunr_dispatched_at IS NULL AND status <> 'SUCCEEDED'
        ORDER BY id LIMIT 100 FOR UPDATE SKIP LOCKED
        """)
            .query(
                (rs, n) ->
                    new Delivery(
                        rs.getLong("id"),
                        rs.getObject("jobrunr_id", UUID.class),
                        rs.getString("type"),
                        rs.getString("target"),
                        rs.getString("status"),
                        rs.getTimestamp("available_at").toInstant(),
                        rs.getInt("max_attempts"),
                        rs.getString("last_error")))
            .list();
    for (var item : pending) {
      try {
        // Separate commits in OSS: the stable UUID makes handoff replay safe.
        storage.getJobById(item.jobId());
      } catch (JobNotFoundException missing) {
        if (item.status().equals("FAILED")) {
          // Import old failures for inspection, without automatically executing them.
          var details =
              new JobDetails(
                  BackgroundJobs.class.getName(),
                  null,
                  "execute",
                  java.util.List.of(new JobParameter(long.class, item.id())));
          var job =
              new Job(
                  item.jobId(),
                  details,
                  new FailedState(
                      "Imported legacy failure",
                      new IllegalStateException(
                          item.error() == null ? "Legacy worker failed" : item.error())));
          job.setJobName(item.type() + " · " + item.target());
          storage.save(job);
        } else {
          long id = item.id();
          scheduler.create(
              aJob()
                  .withId(item.jobId())
                  .withName(item.type() + " · " + item.target())
                  .withAmountOfRetries(item.maxAttempts() - 1)
                  .scheduleAt(item.availableAt())
                  .withJobLambda((BackgroundJobs jobs) -> jobs.execute(id)));
        }
      }
      jdbc.sql("UPDATE background_jobs SET jobrunr_dispatched_at=CURRENT_TIMESTAMP WHERE id=:id")
          .param("id", item.id())
          .update();
    }
  }

  private record Delivery(
      long id,
      UUID jobId,
      String type,
      String target,
      String status,
      Instant availableAt,
      int maxAttempts,
      String error) {}
}
