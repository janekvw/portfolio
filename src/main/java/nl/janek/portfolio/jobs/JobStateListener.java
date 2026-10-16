package nl.janek.portfolio.jobs;

import org.jobrunr.jobs.Job;
import org.jobrunr.jobs.filters.ApplyStateFilter;
import org.jobrunr.jobs.filters.JobServerFilter;
import org.jobrunr.jobs.states.JobState;
import org.jobrunr.jobs.states.StateName;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Reflect terminal failures/requeues in image state; JobRunr owns execution state. */
@Component
public class JobStateListener implements ApplyStateFilter, JobServerFilter {
  private final JdbcClient jdbc;
  private final BackgroundJobs jobs;

  public JobStateListener(JdbcClient jdbc, BackgroundJobs jobs) {
    this.jdbc = jdbc;
    this.jobs = jobs;
  }

  @Override
  public void onProcessing(Job job) {
    jdbc.sql("SELECT id FROM background_jobs WHERE jobrunr_id=:id")
        .param("id", job.getId())
        .query(Long.class)
        .optional()
        .ifPresent(jobs::requeued);
  }

  @Override
  public void onStateApplied(Job job, JobState oldState, JobState newState) {
    var id =
        jdbc.sql("SELECT id FROM background_jobs WHERE jobrunr_id=:id")
            .param("id", job.getId())
            .query(Long.class)
            .optional();
    if (id.isEmpty()) return;
    if (newState.getName() == StateName.FAILED || newState.getName() == StateName.DELETED)
      jobs.terminalFailure(id.get());
    else if (newState.getName() == StateName.ENQUEUED
        && oldState != null
        && (oldState.getName() == StateName.FAILED || oldState.getName() == StateName.DELETED))
      jobs.requeued(id.get());
  }
}
