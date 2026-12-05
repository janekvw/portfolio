package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import nl.janek.portfolio.admin.AdminSecurity;
import nl.janek.portfolio.contact.ContactInbox;
import nl.janek.portfolio.contact.ContactRequest;
import org.jobrunr.server.BackgroundJobServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = {
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000",
      "jobrunr.background-job-server.worker-count=2"
    })
@ActiveProfiles("worker")
@Import(WorkerApplicationIntegrationTests.Databases.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class WorkerApplicationIntegrationTests {
  @TestConfiguration(proxyBeanMethods = false)
  static class Databases {
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:18")
          .withLabel("portfolio.check", "worker-postgres")
          .withCreateContainerCmdModifier(
              cmd ->
                  cmd.getHostConfig()
                      .withMemory(384L * 1024 * 1024)
                      .withMemorySwap(384L * 1024 * 1024)
                      .withNanoCPUs(1_000_000_000L));
    }

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redis() {
      return new GenericContainer<>("redis:8.2-alpine")
          .withLabel("portfolio.check", "worker-redis")
          .withCreateContainerCmdModifier(
              cmd ->
                  cmd.getHostConfig()
                      .withMemory(128L * 1024 * 1024)
                      .withMemorySwap(128L * 1024 * 1024)
                      .withNanoCPUs(1_000_000_000L))
          .withExposedPorts(6379);
    }
  }

  @Autowired ApplicationContext context;
  @Autowired ContactInbox inbox;
  @Autowired JdbcTemplate jdbc;
  @MockitoBean JavaMailSender mail;

  @Test
  void headlessApplicationProcessesCommittedEmailsWithoutAWebServer() throws Exception {
    assertThat(context).isNotInstanceOf(WebApplicationContext.class);
    assertThat(context.getBeansOfType(AdminSecurity.class)).isEmpty();
    assertThat(context.getBeansOfType(BackgroundJobServer.class)).hasSize(1);
    when(mail.createMimeMessage())
        .thenAnswer(
            call -> new MimeMessage(jakarta.mail.Session.getInstance(new java.util.Properties())));

    inbox.receive(
        new ContactRequest("Visitor", "visitor@example.test", "Worker profile check", "", "test"));

    long deadline = System.nanoTime() + Duration.ofSeconds(35).toNanos();
    while (completed() < 2 && System.nanoTime() < deadline) Thread.sleep(100);
    assertThat(completed()).as("Both saved email jobs finish in the headless worker").isEqualTo(2);
    verify(mail, times(2)).send(any(MimeMessage.class));
  }

  private int completed() {
    return jdbc.queryForObject(
        "SELECT count(*) FROM background_jobs WHERE status='SUCCEEDED' AND type IN ('CONTACT_EMAIL','CONTACT_RECEIPT')",
        Integer.class);
  }
}
