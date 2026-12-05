package nl.janek.portfolio.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class QueueMigrationTests {
  @Test
  void restoringRedisPreservesCompletedFailedPendingAndTransitionalWork() {
    try (var database = new PostgreSQLContainer("postgres:18")) {
      database.start();
      var source =
          new DriverManagerDataSource(
              database.getJdbcUrl(), database.getUsername(), database.getPassword());
      var jdbc = new JdbcTemplate(source);
      Flyway.configure().dataSource(source).target("8").load().migrate();
      jdbc.update(
          """
          INSERT INTO background_jobs(type,target,status,attempts,locked_until,finished_at) VALUES
          ('CONTACT_EMAIL','already-sent','SUCCEEDED',1,NULL,CURRENT_TIMESTAMP),
          ('IMAGE_VARIANTS','interrupted','RUNNING',1,CURRENT_TIMESTAMP,NULL),
          ('CONTACT_EMAIL','pending','PENDING',1,NULL,NULL),
          ('IMAGE_VARIANTS','failed','FAILED',5,NULL,CURRENT_TIMESTAMP),
          ('JOURNAL_PUBLICATION','completed-during-transition','RUNNING',1,CURRENT_TIMESTAMP,NULL)
          """);
      Flyway.configure().dataSource(source).target("9").load().migrate();
      jdbc.update(
          "UPDATE job_outbox SET completed_at=CURRENT_TIMESTAMP WHERE target='completed-during-transition'");
      jdbc.update(
          "INSERT INTO job_outbox(id,type,target) VALUES(gen_random_uuid(),'CONTACT_EMAIL','new-during-transition')");
      Flyway.configure().dataSource(source).load().migrate();
      var statuses =
          jdbc
              .query(
                  "SELECT target,status FROM background_jobs",
                  (rs, n) -> java.util.Map.entry(rs.getString(1), rs.getString(2)))
              .stream()
              .collect(
                  java.util.stream.Collectors.toMap(
                      java.util.Map.Entry::getKey, java.util.Map.Entry::getValue));
      assertThat(statuses)
          .containsEntry("already-sent", "SUCCEEDED")
          .containsEntry("interrupted", "PENDING")
          .containsEntry("pending", "PENDING")
          .containsEntry("failed", "FAILED")
          .containsEntry("completed-during-transition", "SUCCEEDED")
          .containsEntry("new-during-transition", "PENDING")
          .hasSize(6);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM background_jobs WHERE status='RUNNING'", Long.class))
          .isZero();
      assertThat(jdbc.queryForObject("SELECT count(*) FROM job_outbox", Long.class)).isEqualTo(6);
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM background_jobs WHERE delivery_mode <> 'jobrunr'",
                  Long.class))
          .isZero();
      // Normal enqueue still works, and repeating an active target coalesces.
      var queue = new JobQueue(org.springframework.jdbc.core.simple.JdbcClient.create(source));
      queue.enqueue(JobType.CONTACT_EMAIL, "after-restoration");
      queue.enqueue(JobType.CONTACT_EMAIL, "after-restoration");
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM background_jobs WHERE target='after-restoration'",
                  Long.class))
          .isEqualTo(1);
    }
  }
}
