package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.time.Instant;
import nl.janek.portfolio.contact.ContactCaptcha;
import nl.janek.portfolio.guestbook.Guestbook;
import nl.janek.portfolio.guestbook.GuestbookCheckJob;
import nl.janek.portfolio.guestbook.GuestbookEntry;
import nl.janek.portfolio.guestbook.GuestbookEntry.Status;
import nl.janek.portfolio.guestbook.GuestbookRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(
    properties = {
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class GuestbookIntegrationTests {
  @Autowired Guestbook guestbook;
  @Autowired GuestbookCheckJob check;
  @Autowired GuestbookRepository entries;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformTransactionManager transactions;
  @Autowired MockMvc mvc;
  @MockitoBean ContactCaptcha captcha;

  @BeforeEach
  void clear() {
    jdbc.update("DELETE FROM guestbook_entries");
    jdbc.update("DELETE FROM background_jobs");
    when(captcha.verify(any())).thenReturn(true);
  }

  @Test
  void submissionStoresAPendingEntryAndItsCheckTogether() throws Exception {
    mvc.perform(
            post("/api/guestbook")
                .contentType("application/json")
                .content(body("Ada", "Lovely site!", "")))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("PENDING"));
    var entry = entries.findAll().getFirst();
    assertThat(entry.getStatus()).isEqualTo(Status.PENDING);
    assertThat(
            jdbc.queryForObject(
                "SELECT target FROM background_jobs WHERE type='GUESTBOOK_CHECK'", String.class))
        .isEqualTo(entry.getId().toString());
    // Pending entries are not public yet.
    mvc.perform(get("/api/guestbook"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0));

    run(entry.getId());
    mvc.perform(get("/api/guestbook"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.items[0].name").value("Ada"))
        .andExpect(jsonPath("$.items[0].message").value("Lovely site!"))
        .andExpect(jsonPath("$.items[0].status").doesNotExist());
  }

  @Test
  void theCheckPublishesOrFlagsOnceAndARerunChangesNothing() {
    var clean = guestbook.submit("Grace", "Thanks for sharing your notes.");
    var links = guestbook.submit("Bot", "Visit http://spam.example and www.more.example now");
    var original = guestbook.submit("Linus", "Nice wolf!");
    var repeat = guestbook.submit("Linus again", "nice wolf!");
    for (var entry : new GuestbookEntry[] {clean, links, original, repeat}) run(entry.getId());

    assertThat(reload(clean).getStatus()).isEqualTo(Status.PUBLISHED);
    assertThat(reload(links).getStatus()).isEqualTo(Status.SPAM);
    assertThat(reload(links).getCheckReason()).isEqualTo("links");
    assertThat(reload(original).getStatus()).isEqualTo(Status.PUBLISHED);
    assertThat(reload(repeat).getCheckReason()).isEqualTo("repeated");

    long version = reload(clean).getVersion();
    run(clean.getId());
    assertThat(reload(clean).getVersion()).isEqualTo(version);
  }

  @Test
  void moderationRejectsChangesBasedOnAnOutdatedVersion() {
    var pending = guestbook.submit("Margaret", "Hello from Boston.");
    assertThatThrownBy(() -> guestbook.moderate(pending.getId(), Status.HIDDEN, 0))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("pending");

    run(pending.getId());
    long seen = reload(pending).getVersion();
    var hidden = guestbook.moderate(pending.getId(), Status.HIDDEN, seen);
    assertThat(hidden.getStatus()).isEqualTo(Status.HIDDEN);
    assertThat(hidden.getVersion()).isGreaterThan(seen);
    // A second tab still holds the old version: its change must not overwrite the first.
    assertThatThrownBy(() -> guestbook.moderate(pending.getId(), Status.PUBLISHED, seen))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("stale_entry");
    assertThat(reload(pending).getStatus()).isEqualTo(Status.HIDDEN);
  }

  @Test
  void adminEndpointsRequireTheOwnerAndReportConflicts() throws Exception {
    var entry = guestbook.submit("Barbara", "Great journal.");
    run(entry.getId());
    long version = reload(entry).getVersion();
    String path = "/api/admin/guestbook/" + entry.getId();
    String hide = "{\"status\":\"HIDDEN\",\"version\":" + version + "}";

    mvc.perform(put(path).with(csrf()).contentType("application/json").content(hide))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            get("/api/admin/guestbook")
                .param("status", "PUBLISHED")
                .with(user("owner").roles("ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].version").value(version));
    mvc.perform(
            put(path)
                .with(user("owner").roles("ADMIN"))
                .with(csrf())
                .contentType("application/json")
                .content(hide))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("HIDDEN"));
    mvc.perform(
            put(path)
                .with(user("owner").roles("ADMIN"))
                .with(csrf())
                .contentType("application/json")
                .content(hide))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("stale_entry"));
    mvc.perform(
            delete(path)
                .param("version", Long.toString(version + 1))
                .with(user("owner").roles("ADMIN"))
                .with(csrf()))
        .andExpect(status().isNoContent());
    assertThat(entries.count()).isZero();
  }

  @Test
  void botsAreTurnedAwayBeforeAnythingIsStored() throws Exception {
    mvc.perform(
            post("/api/guestbook")
                .contentType("application/json")
                .content(body("Bot", "Hello", "http://spam.example")))
        .andExpect(status().isAccepted());
    when(captcha.verify(any())).thenReturn(false);
    mvc.perform(
            post("/api/guestbook").contentType("application/json").content(body("Ada", "Hi!", "")))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/guestbook")
                .header("Accept-Language", "nl")
                .contentType("application/json")
                .content(body("", "x", "")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors.name").value("Vul je naam in."))
        .andExpect(jsonPath("$.errors.message").value("Gebruik 2 tot 500 tekens voor je bericht."));
    assertThat(entries.count()).isZero();
  }

  @Test
  void openPagesHearAboutAChangeOnlyAfterItCommits() throws Exception {
    var stream =
        mvc.perform(get("/api/guestbook/stream"))
            .andExpect(request().asyncStarted())
            .andExpect(header().string("Content-Type", "text/event-stream"))
            .andReturn()
            .getResponse();
    var entry = guestbook.submit("Ada", "Hello, live wolf!");
    // Submitting alone changes nothing public; the check's commit does.
    run(entry.getId());
    awaitEvents(stream, 1);

    long version = reload(entry).getVersion();
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              guestbook.moderate(entry.getId(), Status.HIDDEN, version);
              status.setRollbackOnly();
            });
    guestbook.moderate(entry.getId(), Status.HIDDEN, version);
    awaitEvents(stream, 2);
    // The rolled-back change sent nothing: only the check and the committed hide arrived.
    Thread.sleep(300);
    assertThat(events(stream)).isEqualTo(2);
  }

  private void awaitEvents(MockHttpServletResponse stream, int expected) throws Exception {
    var deadline = Instant.now().plus(Duration.ofSeconds(5));
    while (events(stream) < expected && Instant.now().isBefore(deadline)) Thread.sleep(25);
    assertThat(events(stream)).isEqualTo(expected);
  }

  private int events(MockHttpServletResponse stream) throws Exception {
    return stream.getContentAsString().split("event:changed", -1).length - 1;
  }

  private void run(long id) {
    new TransactionTemplate(transactions)
        .executeWithoutResult(s -> check.execute(Long.toString(id)));
  }

  private GuestbookEntry reload(GuestbookEntry entry) {
    return entries.findById(entry.getId()).orElseThrow();
  }

  private String body(String name, String message, String website) {
    return """
        {"name":"%s","message":"%s","website":"%s","captchaToken":"token"}
        """
        .formatted(name, message, website);
  }
}
