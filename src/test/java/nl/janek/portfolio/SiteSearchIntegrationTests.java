package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Locale;
import nl.janek.portfolio.journal.JournalEditRequest;
import nl.janek.portfolio.journal.JournalPublicationJob;
import nl.janek.portfolio.journal.JournalWorkflow;
import nl.janek.portfolio.search.SiteSearch;
import nl.janek.portfolio.search.SiteSearch.Hit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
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
class SiteSearchIntegrationTests {
  private static final Locale DUTCH = Locale.forLanguageTag("nl");
  @Autowired SiteSearch search;
  @Autowired JournalWorkflow workflow;
  @Autowired JournalPublicationJob publication;
  @Autowired PlatformTransactionManager transactions;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;

  @BeforeEach
  void content() {
    clear();
    jdbc.update(
        """
        INSERT INTO projects(title, description, technologies, title_nl, description_nl)
        VALUES ('Weather station', 'Collects sensor readings.', '{Kotlin,Gradle}',
            'Weerstation', 'Verzamelt metingen van sensoren.'),
            ('Recipe planner', 'Plans meals for the week.', '{Rust}', NULL, NULL)
        """);
    index(story("garden-notes", "Notes from the garden", true));
    index(story("secret-plans", "Secret greenhouse plans", false));
  }

  // The worker is off here, so run its job directly: it writes the search document. Running it
  // for the draft too shows that a draft stays out of the index.
  private void index(JournalEditRequest request) {
    var entry = workflow.save(null, request, "owner");
    new TransactionTemplate(transactions)
        .executeWithoutResult(status -> publication.execute(entry.getId().toString()));
  }

  // Other tests may share this database and expect an empty project table.
  @AfterEach
  void clear() {
    jdbc.update("DELETE FROM journal_entries");
    jdbc.update("DELETE FROM project_images");
    jdbc.update("DELETE FROM projects");
  }

  @Test
  void findsProjectsByTechnologyAndInTheVisitorsLanguage() {
    assertThat(search.find("kotlin", Locale.ENGLISH).projects())
        .extracting(Hit::title)
        .containsExactly("Weather station");
    assertThat(search.find("metingen", DUTCH).projects())
        .singleElement()
        .satisfies(
            hit -> {
              assertThat(hit.title()).isEqualTo("Weerstation");
              assertThat(hit.path()).startsWith("/projects/");
            });
    // Without a Dutch translation, the English text is searched and shown.
    assertThat(search.find("meals", DUTCH).projects())
        .extracting(Hit::title)
        .containsExactly("Recipe planner");
  }

  @Test
  void findsOnlyPublishedJournalEntries() {
    assertThat(search.find("garden", Locale.ENGLISH).journal())
        .extracting(Hit::path)
        .containsExactly("/journal/garden-notes");
    assertThat(search.find("tuin", DUTCH).journal())
        .extracting(Hit::title)
        .containsExactly("Notities uit de tuin");
    assertThat(search.find("greenhouse", Locale.ENGLISH).journal()).isEmpty();
  }

  @Test
  void ranksPagesByTheirKeywordsBeforeDescriptions() {
    assertThat(search.find("over janek", DUTCH).pages())
        .extracting(Hit::path)
        .first()
        .isEqualTo("/about");
    assertThat(search.find("contact", Locale.ENGLISH).pages())
        .extracting(Hit::path)
        .containsExactly("/contact");
  }

  @Test
  void suggestsKnownWordsOnlyWhenNothingMatches() {
    var typo = search.find("kotlinn gradel", Locale.ENGLISH);
    assertThat(typo.projects()).isEmpty();
    assertThat(typo.suggestion()).isEqualTo("kotlin gradle");
    assertThat(search.find("kotlin", Locale.ENGLISH).suggestion()).isNull();
    assertThat(search.find("zzqqxx", Locale.ENGLISH).suggestion()).isNull();
    // Words of unpublished entries are never suggested.
    assertThat(search.find("greenhouze", Locale.ENGLISH).suggestion()).isNull();
  }

  @Test
  void endpointValidatesTheQueryAndFollowsTheLanguage() throws Exception {
    mvc.perform(get("/api/search").param("q", " ")).andExpect(status().isBadRequest());
    mvc.perform(get("/api/search").param("q", "x".repeat(121))).andExpect(status().isBadRequest());
    mvc.perform(get("/api/search").param("q", "weerstation").header("Accept-Language", "nl"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.projects[0].title").value("Weerstation"))
        .andExpect(jsonPath("$.journal.length()").value(0));
  }

  private JournalEditRequest story(String slug, String title, boolean published) {
    return new JournalEditRequest(
        slug,
        title,
        "A short introduction",
        "Body text",
        published ? "Notities uit de tuin" : "Geheime plannen voor de kas",
        "Een korte inleiding",
        "Tekst over de tuin",
        null,
        published,
        null,
        null);
  }
}
