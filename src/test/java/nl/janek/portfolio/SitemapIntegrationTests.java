package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import nl.janek.portfolio.journal.JournalEditRequest;
import nl.janek.portfolio.journal.JournalPublicationJob;
import nl.janek.portfolio.journal.JournalWorkflow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class SitemapIntegrationTests {
  @Autowired JournalWorkflow workflow;
  @Autowired JournalPublicationJob publication;
  @Autowired PlatformTransactionManager transactions;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;

  @BeforeEach
  void stories() {
    clear();
    publish(story("garden-notes", true));
    publish(story("secret-plans", false));
  }

  // Other tests may share this database and expect empty content tables.
  @AfterEach
  void clear() {
    jdbc.update("DELETE FROM journal_entries");
    jdbc.update("DELETE FROM project_images");
    jdbc.update("DELETE FROM projects");
  }

  @Test
  void robotsKeepsTheCmsOutAndPointsToTheSitemap() throws Exception {
    mvc.perform(get("/robots.txt"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("text/plain"))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("Disallow: /admin\n")))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString("Sitemap: http://localhost/sitemap.xml")));
  }

  @Test
  void listsThePagesAndOnlyPublishedJournalEntries() throws Exception {
    var xml = sitemap();
    assertThat(xml)
        .startsWith("<?xml")
        .contains("<loc>http://localhost/</loc>")
        .contains("<loc>http://localhost/arcade/wolf-run</loc>")
        .containsPattern(
            "<loc>http://localhost/journal/garden-notes</loc><lastmod>\\d{4}-\\d{2}-\\d{2}</lastmod>")
        .doesNotContain("secret-plans")
        .doesNotContain("/admin");
  }

  @Test
  void showsCmsChangesAtOnceButReusesTheListOtherwise() throws Exception {
    sitemap();
    // A change that bypasses the CMS sends no event, so the kept list is still served.
    jdbc.update(
        "INSERT INTO projects(title, description, technologies) VALUES ('Hidden', 'x', '{}')");
    long bypassed = jdbc.queryForObject("SELECT max(id) FROM projects", Long.class);
    assertThat(sitemap()).doesNotContain("/projects/" + bypassed + "<");

    // Saving through the CMS empties the list, so the next request reads the database again.
    var created =
        mvc.perform(
                post("/api/admin/projects")
                    .with(user("owner").roles("ADMIN"))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """
                        {"title":"Weather station","description":"Sensor readings","technologies":["Kotlin"]}
                        """))
            .andExpect(status().isCreated())
            .andReturn();
    Number id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    assertThat(sitemap())
        .contains("<loc>http://localhost/projects/" + id + "</loc>")
        .contains("<loc>http://localhost/projects/" + bypassed + "</loc>");

    mvc.perform(delete("/api/admin/projects/" + id).with(user("owner").roles("ADMIN")).with(csrf()))
        .andExpect(status().isNoContent());
    assertThat(sitemap()).doesNotContain("/projects/" + id + "<");

    // Publishing a journal entry counts as well.
    publish(story("new-season", true));
    assertThat(sitemap()).contains("<loc>http://localhost/journal/new-season</loc>");
  }

  @Test
  void followsTheAddressTheVisitorUsed() throws Exception {
    mvc.perform(get("/sitemap.xml").header("Host", "example.com"))
        .andExpect(
            content().string(org.hamcrest.Matchers.containsString("http://example.com/about")));
  }

  private String sitemap() throws Exception {
    return mvc.perform(get("/sitemap.xml"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith("application/xml"))
        .andExpect(header().string("Cache-Control", "no-cache"))
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  // The worker is off here, so run the publication job directly, as the worker would.
  private void publish(JournalEditRequest request) {
    var entry = workflow.save(null, request, "owner");
    new TransactionTemplate(transactions)
        .executeWithoutResult(status -> publication.execute(entry.getId().toString()));
  }

  private JournalEditRequest story(String slug, boolean published) {
    return new JournalEditRequest(
        slug,
        "Notes about " + slug,
        "A short introduction",
        "Body text",
        "Notities over " + slug,
        "Een korte inleiding",
        "Tekst",
        null,
        published,
        null,
        null);
  }
}
