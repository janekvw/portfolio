package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import nl.janek.portfolio.analytics.ReadStatistics.ContentType;
import nl.janek.portfolio.journal.JournalEditRequest;
import nl.janek.portfolio.journal.JournalEntry;
import nl.janek.portfolio.journal.JournalWorkflow;
import nl.janek.portfolio.reaction.ContentReactions;
import nl.janek.portfolio.reaction.ContentReactions.Reaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class ReactionsIntegrationTests {
  @Autowired ContentReactions reactions;
  @Autowired JournalWorkflow workflow;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;

  @BeforeEach
  void clear() {
    jdbc.update("DELETE FROM content_reactions");
    jdbc.update("DELETE FROM journal_entries");
  }

  @Test
  void concurrentReactionsNeitherDoubleCountNorLoseUpdates() throws Exception {
    long id = published().getId();
    UUID visitor = UUID.randomUUID();
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      var results = new ArrayList<Future<?>>();
      // One visitor clicking the same reaction 30 times at once stores one row.
      for (int i = 0; i < 30; i++)
        results.add(
            workers.submit(
                () -> reactions.set(ContentType.JOURNAL, id, Reaction.HEART, visitor, true)));
      // Twenty different visitors at once are all counted: no increment is lost.
      for (int i = 0; i < 20; i++)
        results.add(
            workers.submit(
                () ->
                    reactions.set(
                        ContentType.JOURNAL, id, Reaction.STAR, UUID.randomUUID(), true)));
      for (var result : results) result.get(10, TimeUnit.SECONDS);
    }
    var summary = reactions.summary(ContentType.JOURNAL, id, visitor);
    assertThat(summary.counts())
        .containsEntry(Reaction.HEART, 1L)
        .containsEntry(Reaction.STAR, 20L)
        .containsEntry(Reaction.IDEA, 0L)
        .containsEntry(Reaction.PAW, 0L);
    assertThat(summary.mine()).containsExactly(Reaction.HEART);
  }

  @Test
  void settingIsIdempotentAndOnlyTheVisitorDigestIsStored() {
    long id = published().getId();
    UUID visitor = UUID.randomUUID();
    reactions.set(ContentType.JOURNAL, id, Reaction.PAW, visitor, true);
    reactions.set(ContentType.JOURNAL, id, Reaction.PAW, visitor, true);
    assertThat(reactions.summary(ContentType.JOURNAL, id, null).counts())
        .containsEntry(Reaction.PAW, 1L);
    assertThat(reactions.summary(ContentType.JOURNAL, id, null).mine()).isEmpty();
    assertThat(jdbc.queryForObject("SELECT visitor FROM content_reactions", String.class))
        .hasSize(64)
        .doesNotContain(visitor.toString());
    reactions.set(ContentType.JOURNAL, id, Reaction.PAW, visitor, false);
    reactions.set(ContentType.JOURNAL, id, Reaction.PAW, visitor, false);
    assertThat(reactions.summary(ContentType.JOURNAL, id, visitor).counts())
        .containsEntry(Reaction.PAW, 0L);
  }

  @Test
  void endpointsProtectDraftsAndRejectCrossSiteAndUnknownReactions() throws Exception {
    var draft = workflow.save(null, story(false, null), "owner");
    String visitor = UUID.randomUUID().toString();
    String body = "{\"visitor\":\"" + visitor + "\",\"active\":true}";
    mvc.perform(get("/api/reactions/JOURNAL/" + draft.getId())).andExpect(status().isNotFound());
    mvc.perform(
            put("/api/reactions/JOURNAL/" + draft.getId() + "/HEART")
                .contentType("application/json")
                .content(body))
        .andExpect(status().isNotFound());

    var live = workflow.save(draft.getId(), story(true, draft.getVersion()), "owner");
    String path = "/api/reactions/JOURNAL/" + live.getId();
    mvc.perform(
            put(path + "/HEART")
                .contentType("application/json")
                .content(body)
                .header("Sec-Fetch-Site", "cross-site"))
        .andExpect(status().isForbidden());
    mvc.perform(put(path + "/LAUGH").contentType("application/json").content(body))
        .andExpect(status().isBadRequest());
    mvc.perform(put(path + "/HEART").contentType("application/json").content("{\"active\":true}"))
        .andExpect(status().isBadRequest());
    mvc.perform(put(path + "/HEART").contentType("application/json").content(body))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.counts.HEART").value(1))
        .andExpect(jsonPath("$.mine[0]").value("HEART"));
    mvc.perform(get(path))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.counts.HEART").value(1))
        .andExpect(jsonPath("$.mine.length()").value(0));
    mvc.perform(get(path).header("Reaction-Visitor", visitor))
        .andExpect(jsonPath("$.mine[0]").value("HEART"));
  }

  private JournalEntry published() {
    return workflow.save(null, story(true, null), "owner");
  }

  private JournalEditRequest story(boolean published, Long version) {
    return new JournalEditRequest(
        "reaction-story",
        "A story to react to",
        "Introduction",
        "Body",
        null,
        null,
        null,
        null,
        published,
        version,
        null);
  }
}
