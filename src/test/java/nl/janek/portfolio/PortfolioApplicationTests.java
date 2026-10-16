package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import nl.janek.portfolio.contact.ContactMessage;
import nl.janek.portfolio.contact.ContactMessageRepository;
import nl.janek.portfolio.contact.ContactRequest;
import nl.janek.portfolio.project.DevelopmentProjectSeeder;
import nl.janek.portfolio.project.ProjectEntity;
import nl.janek.portfolio.project.ProjectRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
    properties = {
      "admin.username=owner",
      "admin.password=test-password-only",
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class PortfolioApplicationTests {
  @Autowired nl.janek.portfolio.journal.JournalWorkflow journalWorkflow;
  @Autowired nl.janek.portfolio.journal.JournalRepository journalEntries;
  @Autowired nl.janek.portfolio.journal.JournalRevisionRepository journalRevisions;

  private nl.janek.portfolio.journal.JournalEditRequest journalContent(
      String slug, String body, boolean publish, Long version, java.time.Instant at) {
    return new nl.janek.portfolio.journal.JournalEditRequest(
        slug,
        "Journal title",
        "Introduction",
        body,
        "Nederlandse titel",
        null,
        "Nederlands " + body,
        null,
        publish,
        version,
        at);
  }

  @Test
  void draftEditsAndRestoresKeepThePublishedSnapshotPrivate() throws Exception {
    var original =
        journalWorkflow.save(
            null, journalContent("revision-original", "Live story", true, null, null), "owner");
    try {
      var originalRevision = original.getPublishedRevisionId();
      var originalVersion = original.getVersion();
      var draft =
          journalWorkflow.save(
              original.getId(),
              journalContent("revision-renamed", "Private changes", false, originalVersion, null),
              "owner");
      mvc.perform(get("/api/journal/revision-original"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.body").value("Live story"));
      mvc.perform(get("/api/journal/revision-renamed")).andExpect(status().isNotFound());
      assertThat(journalRevisions.countByEntryId(original.getId())).isEqualTo(2);
      org.assertj.core.api.Assertions.assertThatThrownBy(
              () ->
                  journalWorkflow.save(
                      original.getId(),
                      journalContent(
                          "revision-renamed", "Stale overwrite", false, originalVersion, null),
                      "owner"))
          .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
          .hasMessageContaining("409");
      assertThat(journalRevisions.countByEntryId(original.getId())).isEqualTo(2);
      var published =
          journalWorkflow.save(
              original.getId(),
              journalContent("revision-renamed", "New live story", true, draft.getVersion(), null),
              "owner");
      mvc.perform(get("/api/journal/revision-original")).andExpect(status().isNotFound());
      var restored =
          journalWorkflow.restore(
              original.getId(), originalRevision, published.getVersion(), "owner");
      assertThat(restored.getBody()).isEqualTo("Live story");
      assertThat(journalRevisions.countByEntryId(original.getId())).isEqualTo(4);
      mvc.perform(get("/api/journal/revision-renamed"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.body").value("New live story"));
    } finally {
      journalEntries.deleteById(original.getId());
    }
    assertThat(journalRevisions.countByEntryId(original.getId())).isZero();
  }

  @Test
  void scheduledPublishingUsesItsFixedRevisionAndCanBeCancelled() throws Exception {
    var at = java.time.Instant.now().plusSeconds(3600);
    var entry =
        journalWorkflow.save(
            null, journalContent("scheduled-story", "Scheduled version", false, null, at), "owner");
    try {
      var draft =
          journalWorkflow.save(
              entry.getId(),
              journalContent(
                  "scheduled-story", "Later private edit", false, entry.getVersion(), null),
              "owner");
      mvc.perform(get("/api/journal/scheduled-story")).andExpect(status().isNotFound());
      journalWorkflow.publishDue(at.plusSeconds(1));
      mvc.perform(get("/api/journal/scheduled-story"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.body").value("Scheduled version"));
      mvc.perform(get("/api/journal/scheduled-story").header("Accept-Language", "nl"))
          .andExpect(jsonPath("$.body").value("Nederlands Scheduled version"));
      var live = journalEntries.findById(entry.getId()).orElseThrow();
      assertThat(live.getBody()).isEqualTo("Later private edit");
      assertThat(live.getScheduledAt()).isNull();
      assertThat(live.getVersion()).isGreaterThan(draft.getVersion());
      journalWorkflow.publishDue(at.plusSeconds(2));
      assertThat(journalEntries.findById(entry.getId()).orElseThrow().getVersion())
          .isEqualTo(live.getVersion());
      var scheduled =
          journalWorkflow.save(
              entry.getId(),
              journalContent("scheduled-story", "Cancelled version", false, live.getVersion(), at),
              "owner");
      var cancelled =
          journalWorkflow.changeVisibility(entry.getId(), scheduled.getVersion(), false);
      journalWorkflow.publishDue(at.plusSeconds(3));
      assertThat(journalEntries.findById(entry.getId()).orElseThrow().getVersion())
          .isEqualTo(cancelled.getVersion());
      mvc.perform(get("/api/journal/scheduled-story"))
          .andExpect(jsonPath("$.body").value("Scheduled version"));
      org.assertj.core.api.Assertions.assertThatThrownBy(
              () ->
                  journalWorkflow.save(
                      entry.getId(),
                      journalContent(
                          "scheduled-story",
                          "Invalid date",
                          false,
                          cancelled.getVersion(),
                          java.time.Instant.EPOCH),
                      "owner"))
          .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
          .hasMessageContaining("400");
      assertThat(journalRevisions.countByEntryId(entry.getId())).isEqualTo(3);
    } finally {
      journalEntries.deleteById(entry.getId());
    }
  }

  @Test
  @org.springframework.security.test.context.support.WithMockUser(roles = "ADMIN")
  void revisionEndpointsRequireMatchingEntryVersionAndCsrf() throws Exception {
    var first =
        journalWorkflow.save(
            null, journalContent("history-first", "First", false, null, null), "owner");
    var second =
        journalWorkflow.save(
            null, journalContent("history-second", "Second", true, null, null), "owner");
    try {
      mvc.perform(get("/api/admin/journal/" + first.getId() + "/revisions"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.items[0].number").value(1))
          .andExpect(jsonPath("$.items[0].body").doesNotExist());
      mvc.perform(
              get(
                  "/api/admin/journal/"
                      + first.getId()
                      + "/revisions/"
                      + second.getPublishedRevisionId()))
          .andExpect(status().isNotFound());
      var path =
          "/api/admin/journal/" + first.getId() + "/restore/" + second.getPublishedRevisionId();
      mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
          .andExpect(status().isForbidden());
      mvc.perform(
              post(path)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"version\":0}")
                  .with(
                      org.springframework.security.test.web.servlet.request
                          .SecurityMockMvcRequestPostProcessors.csrf()))
          .andExpect(status().isNotFound());
      mvc.perform(
              post("/api/admin/journal/" + first.getId() + "/unpublish")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"version\":99}")
                  .with(
                      org.springframework.security.test.web.servlet.request
                          .SecurityMockMvcRequestPostProcessors.csrf()))
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("stale_revision"));
      mvc.perform(
              delete("/api/admin/journal/" + first.getId() + "?version=0")
                  .with(
                      org.springframework.security.test.web.servlet.request
                          .SecurityMockMvcRequestPostProcessors.csrf()))
          .andExpect(status().isNoContent());
      assertThat(journalRevisions.countByEntryId(first.getId())).isZero();
    } finally {
      if (journalEntries.existsById(first.getId())) journalEntries.deleteById(first.getId());
      journalEntries.deleteById(second.getId());
    }
  }

  @Test
  void concurrentDraftSavesRejectOneStaleWriter() throws Exception {
    var entry =
        journalWorkflow.save(
            null, journalContent("concurrent-story", "Initial", false, null, null), "owner");
    try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
      var ready = new java.util.concurrent.CountDownLatch(2);
      var start = new java.util.concurrent.CountDownLatch(1);
      java.util.concurrent.Callable<Integer> save =
          () -> {
            ready.countDown();
            start.await();
            try {
              journalWorkflow.save(
                  entry.getId(),
                  journalContent("concurrent-story", "Changed", false, entry.getVersion(), null),
                  "owner");
              return 200;
            } catch (org.springframework.web.server.ResponseStatusException failure) {
              return failure.getStatusCode().value();
            }
          };
      var first = executor.submit(save);
      var second = executor.submit(save);
      assertThat(ready.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
      start.countDown();
      assertThat(
              List.of(
                  first.get(10, java.util.concurrent.TimeUnit.SECONDS),
                  second.get(10, java.util.concurrent.TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(200, 409);
      assertThat(journalRevisions.countByEntryId(entry.getId())).isEqualTo(2);
    } finally {
      journalEntries.deleteById(entry.getId());
    }
  }

  @org.junit.jupiter.api.io.TempDir static java.nio.file.Path imageDirectory;

  @org.springframework.test.context.DynamicPropertySource
  static void imageStorage(org.springframework.test.context.DynamicPropertyRegistry properties) {
    properties.add("media.storage.directory", () -> imageDirectory.toString());
  }

  @Test
  @org.springframework.security.test.context.support.WithMockUser(roles = "ADMIN")
  void uploadsImagesAndPublishesBilingualJournalWithoutExposingDrafts() throws Exception {
    var imageBytes = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(
        new java.awt.image.BufferedImage(64, 32, java.awt.image.BufferedImage.TYPE_INT_RGB),
        "png",
        imageBytes);
    var upload =
        mvc.perform(
                multipart("/api/admin/images")
                    .file(
                        new org.springframework.mock.web.MockMultipartFile(
                            "file", "screenshot.png", "image/png", imageBytes.toByteArray()))
                    .param("alt", "Screenshot")
                    .param("altNl", "Schermafbeelding")
                    .with(
                        org.springframework.security.test.web.servlet.request
                            .SecurityMockMvcRequestPostProcessors.csrf()))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.processingStatus").value("QUEUED"))
            .andReturn();
    String imageId = JsonPath.read(upload.getResponse().getContentAsString(), "$.id");
    mvc.perform(get("/api/media/" + imageId + "/thumbnail.jpg")).andExpect(status().isNotFound());
    var worker = context.getBean(nl.janek.portfolio.jobs.BackgroundJobs.class);
    long jobId =
        context
            .getBean(JdbcTemplate.class)
            .queryForObject(
                "SELECT id FROM background_jobs WHERE type='IMAGE_VARIANTS' AND target=?",
                Long.class,
                imageId);
    worker.execute(jobId);
    mvc.perform(get("/api/media/" + imageId + "/thumbnail.jpg"))
        .andExpect(status().isOk())
        .andExpect(content().contentType("image/jpeg"))
        .andExpect(
            header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));
    String draft =
        """
                {"slug":"integration-journal","title":"English note","summary":"A short intro","body":"## English body",
                 "titleNl":"Nederlandse notitie","bodyNl":"## Nederlands verhaal","coverId":"%s","published":false}
                """
            .formatted(imageId);
    var created =
        mvc.perform(
                post("/api/admin/journal")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(draft)
                    .with(
                        org.springframework.security.test.web.servlet.request
                            .SecurityMockMvcRequestPostProcessors.csrf()))
            .andExpect(status().isCreated())
            .andReturn();
    Number id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    try {
      mvc.perform(get("/api/journal/integration-journal")).andExpect(status().isNotFound());
      mvc.perform(get("/api/journal")).andExpect(jsonPath("$.totalElements").value(0));
      mvc.perform(
              put("/api/admin/journal/" + id)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(draft.replace("\"published\":false", "\"published\":true,\"version\":0"))
                  .with(
                      org.springframework.security.test.web.servlet.request
                          .SecurityMockMvcRequestPostProcessors.csrf()))
          .andExpect(status().isOk());
      mvc.perform(get("/api/journal/integration-journal").header("Accept-Language", "nl"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.title").value("Nederlandse notitie"))
          .andExpect(jsonPath("$.summary").value("A short intro"))
          .andExpect(jsonPath("$.body").value("## Nederlands verhaal"))
          .andExpect(jsonPath("$.cover.alt").value("Schermafbeelding"));
      mvc.perform(
              post("/api/admin/journal")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(draft)
                  .with(
                      org.springframework.security.test.web.servlet.request
                          .SecurityMockMvcRequestPostProcessors.csrf()))
          .andExpect(status().isConflict());
      mvc.perform(get("/api/journal")).andExpect(jsonPath("$.items[0].body").doesNotExist());
      // Attach the same library image to a project and verify the JPA fetch graph.
      var galleryProject = new ProjectEntity("Gallery integration", "Description", List.of());
      var image =
          context
              .getBean(nl.janek.portfolio.media.MediaImageRepository.class)
              .findById(java.util.UUID.fromString(imageId))
              .orElseThrow();
      galleryProject.setImages(List.of(image));
      var savedProject = projects.saveAndFlush(galleryProject);
      try {
        mvc.perform(get("/api/projects/" + savedProject.getId()).header("Accept-Language", "nl"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.images[0].alt").value("Schermafbeelding"));
        mvc.perform(get("/api/admin/projects")).andExpect(status().isOk());
      } finally {
        projects.deleteById(savedProject.getId());
      }
      mvc.perform(
              post("/api/admin/journal/" + id + "/unpublish")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      "{\"version\":"
                          + context
                              .getBean(nl.janek.portfolio.journal.JournalRepository.class)
                              .findById(id.longValue())
                              .orElseThrow()
                              .getVersion()
                          + "}")
                  .with(
                      org.springframework.security.test.web.servlet.request
                          .SecurityMockMvcRequestPostProcessors.csrf()))
          .andExpect(status().isOk());
      mvc.perform(get("/api/journal/integration-journal")).andExpect(status().isNotFound());
    } finally {
      context
          .getBean(nl.janek.portfolio.journal.JournalRepository.class)
          .deleteById(id.longValue());
      context
          .getBean(nl.janek.portfolio.media.MediaImageRepository.class)
          .deleteById(java.util.UUID.fromString(imageId));
    }
  }

  @Test
  void protectsNewContentEndpoints() throws Exception {
    mvc.perform(get("/api/admin/journal")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/admin/images")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/admin/journal/1/revisions")).andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/admin/journal")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.csrf()))
        .andExpect(status().isUnauthorized());
    mvc.perform(get("/api/media/" + java.util.UUID.randomUUID() + "/full.jpg"))
        .andExpect(status().isNotFound());
  }

  @Autowired private MockMvc mvc;

  @Test
  void adminSessionCreatesTranslatesAndDeletesAProject() throws Exception {
    var csrfResult = mvc.perform(get("/api/admin/csrf")).andExpect(status().isOk()).andReturn();
    var session = (MockHttpSession) csrfResult.getRequest().getSession();
    String csrf = JsonPath.read(csrfResult.getResponse().getContentAsString(), "$.token");
    mvc.perform(
            post("/api/admin/login")
                .session(session)
                .header("X-CSRF-TOKEN", csrf)
                .param("username", "owner")
                .param("password", "test-password-only"))
        .andExpect(status().isNoContent());
    String refreshed =
        mvc.perform(get("/api/admin/csrf").session(session))
            .andReturn()
            .getResponse()
            .getContentAsString();
    csrf = JsonPath.read(refreshed, "$.token");
    var created =
        mvc.perform(
                post("/api/admin/projects")
                    .session(session)
                    .header("X-CSRF-TOKEN", csrf)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
						{"title":"Integration project","description":"English description","technologies":["Vue"],
						 "titleNl":"Nederlands project","descriptionNl":"Nederlandse beschrijving"}
						"""))
            .andExpect(status().isCreated())
            .andReturn();
    Number id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    try {
      assertThat(projects.findById(id.longValue()).orElseThrow().getTitleNl())
          .isEqualTo("Nederlands project");
      mvc.perform(get("/api/projects/" + id).header("Accept-Language", "nl"))
          .andExpect(jsonPath("$.title").value("Nederlands project"));
      mvc.perform(delete("/api/admin/projects/" + id).session(session).header("X-CSRF-TOKEN", csrf))
          .andExpect(status().isNoContent());
      assertThat(projects.existsById(id.longValue())).isFalse();
    } finally {
      projects.deleteById(id.longValue());
    }
  }

  @Autowired private ProjectRepository projects;

  @Autowired private ContactMessageRepository messages;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private ApplicationContext context;

  @TestConfiguration(proxyBeanMethods = false)
  static class DatabaseConfiguration {
    @Bean
    @ServiceConnection(name = "redis")
    org.testcontainers.containers.GenericContainer<?> redis() {
      return new org.testcontainers.containers.GenericContainer<>("redis:8.2-alpine")
          .withExposedPorts(6379);
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:18");
    }
  }

  @Test
  void contextLoads() {
    assertThat(context.getBeansOfType(DevelopmentProjectSeeder.class)).isEmpty();
  }

  @Test
  void storesContactMessageInMigratedDatabase() {
    ContactMessage saved =
        messages.saveAndFlush(
            new ContactMessage(
                new ContactRequest(
                    "Visitor", "visitor@example.com", "Hello!\nA second line.", "", "test")));
    assertThat(saved.getId()).isPositive();
    assertThat(
            jdbc.queryForMap(
                "SELECT name, email, message, created_at FROM contact_messages WHERE id = ?",
                saved.getId()))
        .containsEntry("name", "Visitor")
        .containsEntry("email", "visitor@example.com")
        .containsEntry("message", "Hello!\nA second line.")
        .doesNotContainValue(null);
  }

  @Test
  void seedsOnceAndReadsBackDatabaseEdits() {
    DevelopmentProjectSeeder seeder = new DevelopmentProjectSeeder(projects);
    seeder.run();
    ProjectEntity sample = projects.findAll().getFirst();
    assertThat(sample.getId()).isPositive();
    assertThat(sample.getTechnologies())
        .containsExactly("Java", "Spring Boot", "Vue", "PostgreSQL");
    assertThat(sample.getChallenge()).isNull();
    assertThat(sample.getApproach()).isNull();
    assertThat(sample.getOutcome()).isNull();

    jdbc.update("UPDATE projects SET title = ? WHERE id = ?", "My edited title", sample.getId());
    jdbc.update(
        "UPDATE projects SET challenge = ?, approach = ?, outcome = ? WHERE id = ?",
        "Learn Spring",
        "Build incrementally.\nVerify each step.",
        "A working API",
        sample.getId());
    seeder.run();
    assertThat(projects.count()).isEqualTo(1);
    assertThat(projects.findById(sample.getId()).orElseThrow().getTitle())
        .isEqualTo("My edited title");
    ProjectEntity edited = projects.findById(sample.getId()).orElseThrow();
    assertThat(edited.getChallenge()).isEqualTo("Learn Spring");
    assertThat(edited.getApproach()).isEqualTo("Build incrementally.\nVerify each step.");
    assertThat(edited.getOutcome()).isEqualTo("A working API");

    ProjectEntity emptyTechnologies =
        projects.save(new ProjectEntity("Another project", "Description", List.of()));
    assertThat(projects.findById(emptyTechnologies.getId()).orElseThrow().getTechnologies())
        .isEmpty();
  }
}
