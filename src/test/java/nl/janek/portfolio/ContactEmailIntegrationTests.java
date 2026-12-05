package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import nl.janek.portfolio.contact.*;
import nl.janek.portfolio.email.*;
import nl.janek.portfolio.jobs.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(
    properties = {
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class ContactEmailIntegrationTests {
  @Autowired ContactInbox inbox;
  @Autowired ContactMessageRepository messages;
  @Autowired BackgroundJobs jobs;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformTransactionManager manager;
  @Autowired EmailSettingsService settings;
  @Autowired ObjectMapper json;
  @Autowired MockMvc mvc;
  @MockitoBean JavaMailSender mail;
  @MockitoBean ContactCaptcha captcha;

  @BeforeEach
  void resetData() {
    jdbc.update("DELETE FROM background_jobs");
    jdbc.update("DELETE FROM contact_messages");
    reset(mail);
    when(mail.createMimeMessage())
        .thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
    when(captcha.verify("test")).thenReturn(true);
  }

  private ContactRequest request() {
    return new ContactRequest("Sanne", "sanne@example.test", "Let us build something.", "", "test");
  }

  private long job(String type) {
    return jdbc.queryForObject("SELECT id FROM background_jobs WHERE type=?", Long.class, type);
  }

  @Test
  void contactSavesLanguageAndBothJobsOrRollsBackTogether() throws Exception {
    new TransactionTemplate(manager)
        .executeWithoutResult(
            status -> {
              inbox.receive(request(), Locale.forLanguageTag("nl"));
              assertThat(jdbc.queryForObject("SELECT count(*) FROM background_jobs", Long.class))
                  .isEqualTo(2);
              status.setRollbackOnly();
            });
    assertThat(messages.count()).isZero();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM background_jobs", Long.class)).isZero();
    mvc.perform(
            post("/api/contact")
                .header("Accept-Language", "nl-NL")
                .contentType("application/json")
                .content(json.writeValueAsString(request())))
        .andExpect(status().isCreated());
    assertThat(messages.findAll().getFirst().getLanguage()).isEqualTo("nl");
    assertThat(jdbc.queryForObject("SELECT count(*) FROM background_jobs", Long.class))
        .isEqualTo(2);
    verifyNoInteractions(mail);
  }

  @Test
  void receiptFailureDoesNotResendOwnerNotificationAndRetriesKeepBothMarkers() throws Exception {
    var offline = new AtomicBoolean(true);
    doAnswer(
            call -> {
              var message = call.getArgument(0, MimeMessage.class);
              if (message.getAllRecipients()[0].toString().equals("sanne@example.test")
                  && offline.get()) throw new MailSendException("Receipt SMTP unavailable");
              return null;
            })
        .when(mail)
        .send(any(MimeMessage.class));
    inbox.receive(request(), Locale.forLanguageTag("nl"));
    long owner = job("CONTACT_EMAIL");
    long receipt = job("CONTACT_RECEIPT");
    jobs.execute(owner);
    assertThatThrownBy(() -> jobs.execute(receipt)).isInstanceOf(MailSendException.class);
    var partiallySent = messages.findAll().getFirst();
    assertThat(partiallySent.getNotifiedAt()).isNotNull();
    assertThat(partiallySent.getReceiptSentAt()).isNull();
    offline.set(false);
    jobs.execute(receipt);
    jobs.execute(owner);
    jobs.execute(receipt);
    var complete = messages.findAll().getFirst();
    assertThat(complete.getNotifiedAt()).isEqualTo(partiallySent.getNotifiedAt());
    assertThat(complete.getReceiptSentAt()).isNotNull();
    var captured = org.mockito.ArgumentCaptor.forClass(MimeMessage.class);
    verify(mail, times(3)).send(captured.capture());
    assertThat(captured.getAllValues().get(2).getSubject()).contains("Bedankt", "Sanne");
    assertThat(EmailFixtures.body(captured.getAllValues().get(2), "text/html"))
        .contains("Hallo Sanne", "cid:janek-wordmark")
        .doesNotContain("CONTACT-", "Je referentie is");
  }

  @Test
  void parallelDeliveryCannotOverwriteTheOtherDeliveryMarker() throws Exception {
    inbox.receive(request());
    long owner = job("CONTACT_EMAIL"), receipt = job("CONTACT_RECEIPT");
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var first = executor.submit(() -> jobs.execute(owner));
      var second = executor.submit(() -> jobs.execute(receipt));
      first.get(10, TimeUnit.SECONDS);
      second.get(10, TimeUnit.SECONDS);
    }
    var complete = messages.findAll().getFirst();
    assertThat(complete.getNotifiedAt()).isNotNull();
    assertThat(complete.getReceiptSentAt()).isNotNull();
    verify(mail, times(2)).send(any(MimeMessage.class));
  }

  @Test
  void settingsAndPreviewRequireAdminAndCsrf() throws Exception {
    String path = "/api/admin/settings/email";
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    mvc.perform(get(path).with(user("visitor").roles("USER"))).andExpect(status().isForbidden());
    mvc.perform(
            put(path)
                .with(user("owner").roles("ADMIN"))
                .contentType("application/json")
                .content(json.writeValueAsString(settings.get())))
        .andExpect(status().isForbidden());
    mvc.perform(
            post(path + "/preview")
                .with(user("owner").roles("ADMIN"))
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void settingsPersistRejectStaleSavesAndPreviewUnsavedChangesWithoutSending() throws Exception {
    var original = settings.get();
    var templates = new ArrayList<>(original.templates());
    var base = templates.getFirst();
    templates.set(
        0,
        new EmailSettings.Template(
            base.kind(),
            base.language(),
            "Hello {{name}}",
            base.preheader(),
            base.heading(),
            base.body(),
            base.footer()));
    var edited = new EmailSettings(original.version(), "My website", "#b5d8e3", templates);
    String body = json.writeValueAsString(edited);
    mvc.perform(
            post("/api/admin/settings/email/preview")
                .with(user("owner").roles("ADMIN"))
                .with(csrf())
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        Map.of(
                            "settings",
                            edited,
                            "kind",
                            base.kind(),
                            "language",
                            base.language(),
                            "name",
                            "Alex"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.subject").value("Hello Alex"))
        .andExpect(jsonPath("$.html").value(org.hamcrest.Matchers.containsString("My website")));
    assertThat(settings.get().version()).isEqualTo(original.version());
    mvc.perform(
            put("/api/admin/settings/email")
                .with(user("owner").roles("ADMIN"))
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(original.version() + 1));
    assertThat(settings.get().brandName()).isEqualTo("My website");
    mvc.perform(
            put("/api/admin/settings/email")
                .with(user("owner").roles("ADMIN"))
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isConflict());
    // Return the shared fixture to its original copy, using the current version.
    settings.save(
        new EmailSettings(
            settings.get().version(),
            original.brandName(),
            original.accentColor(),
            original.templates()));
    verifyNoInteractions(mail);
  }

  @Test
  void invalidPlaceholdersAndBrandingNeverReachStorage() throws Exception {
    var original = settings.get();
    var templates = new ArrayList<>(original.templates());
    var base = templates.getFirst();
    templates.set(
        0,
        new EmailSettings.Template(
            base.kind(),
            base.language(),
            "Hello {{password}}",
            base.preheader(),
            base.heading(),
            base.body(),
            base.footer()));
    mvc.perform(
            put("/api/admin/settings/email")
                .with(user("owner").roles("ADMIN"))
                .with(csrf())
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        new EmailSettings(
                            original.version(),
                            original.brandName(),
                            original.accentColor(),
                            templates))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors").exists());
    mvc.perform(
            put("/api/admin/settings/email")
                .with(user("owner").roles("ADMIN"))
                .with(csrf())
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        new EmailSettings(
                            original.version(),
                            original.brandName(),
                            "red;display:none",
                            original.templates()))))
        .andExpect(status().isBadRequest());
    assertThat(settings.get()).isEqualTo(original);
  }
}
