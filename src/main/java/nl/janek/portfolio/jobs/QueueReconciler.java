package nl.janek.portfolio.jobs;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Explicit bounded sweep, never an always-on database poll in the web process. */
@Service
@ConditionalOnProperty(name = "jobs.delivery", havingValue = "storage-queue")
public class QueueReconciler {
  private final JdbcClient jdbc;
  private final JobMessages messages;

  public QueueReconciler(JdbcClient jdbc, JobMessages messages) {
    this.jdbc = jdbc;
    this.messages = messages;
  }

  public void runOnce() {
    var signals =
        jdbc.sql(
                """
        SELECT id,jobrunr_id FROM background_jobs
        WHERE delivery_mode='storage-queue' AND
          ((status='PENDING' AND available_at<=CURRENT_TIMESTAMP) OR
           (status='RUNNING' AND locked_until<=CURRENT_TIMESTAMP))
        ORDER BY available_at,id LIMIT 100
        """)
            .query(
                (rs, n) -> new JobSignal(rs.getLong("id"), rs.getObject("jobrunr_id", UUID.class)))
            .list();
    signals.forEach(messages::send);
  }
}
