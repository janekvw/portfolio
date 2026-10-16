package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import nl.janek.portfolio.contact.*;
import nl.janek.portfolio.jobs.*;
import org.jobrunr.jobs.filters.RetryFilter;
import org.jobrunr.jobs.states.StateName;
import org.jobrunr.scheduling.JobScheduler;
import org.jobrunr.server.BackgroundJobServer;
import org.jobrunr.server.BackgroundJobServerConfiguration;
import org.jobrunr.server.JobActivator;
import org.jobrunr.storage.StorageProvider;
import org.jobrunr.utils.mapper.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class JobRunrIntegrationTests {
  @Autowired JdbcTemplate jdbc;
  @Autowired JobQueue queue;
  @Autowired BackgroundJobs jobs;
  @Autowired JobStateListener listener;
  @Autowired ContactInbox inbox;
  @Autowired ContactMessageRepository messages;
  @Autowired StorageProvider storage;
  @Autowired JobScheduler scheduler;
  @Autowired JsonMapper mapper;
  @Autowired JobActivator activator;
  @Autowired PlatformTransactionManager manager;
  @MockitoBean JavaMailSender mail;

  @BeforeEach
  void clear() {
    jdbc.update("DELETE FROM jobrunr_jobs");
    jdbc.update("DELETE FROM background_jobs");
    jdbc.update("DELETE FROM contact_messages");
    reset(mail);
    when(mail.createMimeMessage())
        .thenAnswer(
            call -> new MimeMessage(jakarta.mail.Session.getInstance(new java.util.Properties())));
  }

  private void contact() {
    inbox.receive(
        new ContactRequest("Visitor", "visitor@example.test", "Private message", "", "test"));
    // Isolate the owner-worker scenarios; dual delivery is covered by ContactEmailIntegrationTests.
    jdbc.update("DELETE FROM background_jobs WHERE type='CONTACT_RECEIPT'");
  }

  private long id() {
    return jdbc.queryForObject("SELECT max(id) FROM background_jobs", Long.class);
  }

  private UUID jobId() {
    return jdbc.queryForObject(
        "SELECT jobrunr_id FROM background_jobs WHERE id=?", UUID.class, id());
  }

  private void dispatch() {
    var dispatcher =
        new JobOutboxDispatcher(JdbcClient.create(jdbc.getDataSource()), scheduler, storage);
    new TransactionTemplate(manager).executeWithoutResult(status -> dispatcher.dispatch());
  }

  private BackgroundJobServer server() {
    var server =
        new BackgroundJobServer(
            storage,
            mapper,
            activator,
            BackgroundJobServerConfiguration.usingStandardBackgroundJobServerConfiguration()
                .andWorkerCount(2)
                .andPollInterval(Duration.ofSeconds(5)));
    server.setJobFilters(List.of(new RetryFilter(4, 1), listener));
    return server;
  }

  @Test
  void rollbackDoesNotCreateAJobAndHandoffReplayKeepsTheSameJob() {
    new TransactionTemplate(manager)
        .executeWithoutResult(
            status -> {
              contact();
              status.setRollbackOnly();
            });
    dispatch();
    assertThat(messages.count()).isZero();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM jobrunr_jobs", Long.class)).isZero();
    contact();
    queue.enqueue(JobType.CONTACT_EMAIL, messages.findAll().getFirst().getId().toString());
    dispatch();
    UUID original = jobId();
    jdbc.update("UPDATE background_jobs SET jobrunr_dispatched_at=NULL");
    dispatch();
    assertThat(jobId()).isEqualTo(original);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM jobrunr_jobs", Long.class)).isEqualTo(1);
    verifyNoInteractions(mail);
  }

  @Test
  void workersRetryAutomaticallyAndCompletedWorkIsNotSentAgain() throws Exception {
    doThrow(new MailSendException("SMTP unavailable"))
        .doNothing()
        .when(mail)
        .send(any(MimeMessage.class));
    contact();
    jdbc.update("UPDATE background_jobs SET max_attempts=2");
    dispatch();
    UUID jobId = jobId();
    var server = server();
    try {
      server.start();
      await(() -> storage.getJobById(jobId).hasState(StateName.SUCCEEDED));
      assertThat(messages.findAll().getFirst().getNotifiedAt()).isNotNull();
      assertThat(
              storage
                  .getJobById(jobId)
                  .getJobStatesOfType(org.jobrunr.jobs.states.FailedState.class)
                  .count())
          .isEqualTo(1);
      verify(mail, times(2)).send(any(MimeMessage.class));
      jobs.execute(id());
      verify(mail, times(2)).send(any(MimeMessage.class));
    } finally {
      server.stop();
    }
  }

  @Test
  void terminalFailureRetainsExceptionDetailsAndManualRetryRunsThroughJobRunr() throws Exception {
    doThrow(new MailSendException("Test SMTP unavailable")).when(mail).send(any(MimeMessage.class));
    contact();
    jdbc.update("UPDATE background_jobs SET max_attempts=1");
    dispatch();
    UUID failedId = jobId();
    var server = server();
    try {
      server.start();
      await(() -> storage.getJobById(failedId).hasState(StateName.FAILED));
      var failure =
          storage
              .getJobById(failedId)
              .getLastJobStateOfType(org.jobrunr.jobs.states.FailedState.class)
              .orElseThrow();
      assertThat(failure.getExceptionMessage()).contains("Test SMTP unavailable");
      assertThat(failure.getStackTrace()).contains("ContactNotification");
      await(() -> queue.find(id()).status().equals("FAILED"));
      doNothing().when(mail).send(any(MimeMessage.class));
      int port;
      try (var socket = new java.net.ServerSocket(0)) {
        port = socket.getLocalPort();
      }
      var dashboard =
          new org.jobrunr.dashboard.JobRunrDashboardWebServer(
              storage,
              mapper,
              org.jobrunr.dashboard.JobRunrDashboardWebServerConfiguration
                  .usingStandardDashboardConfiguration()
                  .andPort(port)
                  .andBasicAuthentication("owner", "dashboard-test-password")
                  .andAllowAnonymousDataUsage(false));
      try (var client = java.net.http.HttpClient.newHttpClient()) {
        dashboard.start();
        var detail = java.net.URI.create("http://localhost:" + port + "/api/jobs/" + failedId);
        var anonymous =
            client.send(
                java.net.http.HttpRequest.newBuilder(detail).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(anonymous.statusCode()).isEqualTo(401);
        String auth =
            "Basic "
                + java.util.Base64.getEncoder()
                    .encodeToString(
                        "owner:dashboard-test-password"
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var authorized =
            client.send(
                java.net.http.HttpRequest.newBuilder(detail)
                    .header("Authorization", auth)
                    .GET()
                    .build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(authorized.statusCode()).isEqualTo(200);
        var requeue =
            client.send(
                java.net.http.HttpRequest.newBuilder(java.net.URI.create(detail + "/requeue"))
                    .header("Authorization", auth)
                    .POST(java.net.http.HttpRequest.BodyPublishers.noBody())
                    .build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(requeue.statusCode()).isBetween(200, 299);
        await(() -> storage.getJobById(failedId).hasState(StateName.SUCCEEDED));
      } finally {
        dashboard.stop();
      }
      assertThat(queue.find(id()).status()).isEqualTo("SUCCEEDED");
      verify(mail, times(2)).send(any(MimeMessage.class));
    } finally {
      server.stop();
    }
  }

  @Test
  void legacyFailuresAppearAsFailedWithoutRunningAndSuccessesAreNotReplayed() {
    contact();
    jdbc.update("UPDATE background_jobs SET status='FAILED',last_error='LegacyMailError'");
    dispatch();
    assertThat(storage.getJobById(jobId()).hasState(StateName.FAILED)).isTrue();
    verifyNoInteractions(mail);
    jdbc.update("UPDATE background_jobs SET status='SUCCEEDED',jobrunr_dispatched_at=NULL");
    dispatch();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM jobrunr_jobs", Long.class)).isEqualTo(1);
  }

  private void await(BooleanSupplier condition) throws Exception {
    long deadline = System.nanoTime() + Duration.ofSeconds(35).toNanos();
    while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(100);
    assertThat(condition.getAsBoolean()).as("JobRunr completes within 35 seconds").isTrue();
  }
}
