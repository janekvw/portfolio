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

@SpringBootTest(properties = {"admin.username=owner", "admin.password=test-password-only"})
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class PortfolioApplicationTests {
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
            .andExpect(status().isCreated())
            .andReturn();
    String imageId = JsonPath.read(upload.getResponse().getContentAsString(), "$.id");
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
                  .content(draft.replace("\"published\":false", "\"published\":true"))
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
              put("/api/admin/journal/" + id)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(draft)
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
