package nl.janek.portfolio.jobs;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JobQueue {
  private final JdbcClient jdbc;

  private final String delivery;
  private final Optional<QueueNotifications> notifications;

  public JobQueue(JdbcClient jdbc) {
    this(jdbc, "jobrunr", Optional.empty());
  }

  @Autowired
  public JobQueue(
      JdbcClient jdbc,
      @Value("${jobs.delivery:jobrunr}") String delivery,
      Optional<QueueNotifications> notifications) {
    if (!List.of("jobrunr", "storage-queue").contains(delivery))
      throw new IllegalArgumentException("Unsupported jobs.delivery");
    this.jdbc = jdbc;
    this.delivery = delivery;
    this.notifications = notifications;
  }

  // Joins the caller's transaction: saving the content and its job is one commit.
  @Transactional
  public void enqueue(JobType type, String target) {
    jdbc.sql(
            """
        INSERT INTO background_jobs(type, target, delivery_mode) VALUES (:type, :target, :mode)
        ON CONFLICT (type, target) WHERE status IN ('PENDING', 'RUNNING') DO NOTHING
        RETURNING id, jobrunr_id
        """)
        .param("type", type.name())
        .param("target", target)
        .param("mode", delivery)
        .query((rs, n) -> new JobSignal(rs.getLong("id"), rs.getObject("jobrunr_id", UUID.class)))
        .optional()
        .ifPresent(
            signal -> {
              if (delivery.equals("storage-queue")) notifications.orElseThrow().afterCommit(signal);
            });
  }

  void completed(long id) {
    jdbc.sql(
            "UPDATE background_jobs SET status='SUCCEEDED', finished_at=CURRENT_TIMESTAMP, last_error=NULL WHERE id=:id")
        .param("id", id)
        .update();
  }

  void recordFailure(long id, Exception error) {
    jdbc.sql(
            "UPDATE background_jobs SET attempts=LEAST(attempts+1,max_attempts), last_error=:error WHERE id=:id AND status <> 'SUCCEEDED'")
        .param("id", id)
        .param("error", error.getClass().getSimpleName())
        .update();
  }

  void terminalFailure(long id) {
    jdbc.sql(
            "UPDATE background_jobs SET status='FAILED', finished_at=CURRENT_TIMESTAMP, locked_until=NULL, lock_token=NULL WHERE id=:id AND status <> 'SUCCEEDED'")
        .param("id", id)
        .update();
  }

  void requeued(long id) {
    jdbc.sql(
            "UPDATE background_jobs SET status='PENDING', finished_at=NULL, last_error=NULL WHERE id=:id AND status <> 'SUCCEEDED'")
        .param("id", id)
        .update();
  }

  public BackgroundJob find(long id) {
    return jdbc.sql("SELECT * FROM background_jobs WHERE id=:id")
        .param("id", id)
        .query(this::map)
        .optional()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  BackgroundJob lock(long id) {
    return jdbc.sql("SELECT * FROM background_jobs WHERE id=:id FOR UPDATE")
        .param("id", id)
        .query(this::map)
        .optional()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  void retry(BackgroundJob job) {
    if (!job.status().equals("FAILED")) throw new ResponseStatusException(HttpStatus.CONFLICT);
    if (jdbc.sql(
                """
        SELECT count(*) FROM background_jobs WHERE type=:type AND target=:target
        AND status IN ('PENDING', 'RUNNING')
        """)
            .param("type", job.type().name())
            .param("target", job.target())
            .query(Long.class)
            .single()
        > 0) throw new ResponseStatusException(HttpStatus.CONFLICT);
    jdbc.sql(
            """
        UPDATE background_jobs SET status='PENDING', attempts=0, available_at=CURRENT_TIMESTAMP,
        locked_until=NULL, lock_token=NULL, jobrunr_id=gen_random_uuid(), jobrunr_dispatched_at=NULL, last_error=NULL, finished_at=NULL WHERE id=:id
        """)
        .param("id", job.id())
        .update();
    jdbc.sql(
            "SELECT id,jobrunr_id FROM background_jobs WHERE id=:id AND delivery_mode='storage-queue'")
        .param("id", job.id())
        .query((rs, n) -> new JobSignal(rs.getLong("id"), rs.getObject("jobrunr_id", UUID.class)))
        .optional()
        .ifPresent(signal -> notifications.ifPresent(n -> n.afterCommit(signal)));
  }

  public long failedJob(JobType type, String target) {
    return jdbc.sql(
            """
        SELECT id FROM background_jobs WHERE type=:type AND target=:target AND status='FAILED'
        ORDER BY id DESC LIMIT 1
        """)
        .param("type", type.name())
        .param("target", target)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
  }

  public JobPage page(int page) {
    if (page < 0 || page > 100000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    long total = jdbc.sql("SELECT count(*) FROM background_jobs").query(Long.class).single();
    var items =
        jdbc.sql("SELECT * FROM background_jobs ORDER BY id DESC LIMIT 25 OFFSET :offset")
            .param("offset", (long) page * 25)
            .query(this::map)
            .list();
    var counts =
        jdbc
            .sql("SELECT status, count(*) AS total FROM background_jobs GROUP BY status")
            .query((rs, n) -> Map.entry(rs.getString("status"), rs.getLong("total")))
            .list()
            .stream()
            .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    return new JobPage(items, page, (int) ((total + 24) / 25), counts);
  }

  private BackgroundJob map(ResultSet rs, int row) throws SQLException {
    return new BackgroundJob(
        rs.getLong("id"),
        JobType.valueOf(rs.getString("type")),
        rs.getString("target"),
        rs.getString("status"),
        rs.getInt("attempts"),
        rs.getInt("max_attempts"),
        instant(rs, "available_at"),
        instant(rs, "locked_until"),
        rs.getObject("lock_token", UUID.class),
        rs.getString("last_error"),
        instant(rs, "created_at"),
        instant(rs, "finished_at"));
  }

  private Instant instant(ResultSet rs, String column) throws SQLException {
    var value = rs.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }

  public record JobPage(
      List<BackgroundJob> items, int page, int totalPages, Map<String, Long> counts) {}
}
