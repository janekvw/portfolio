package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
    properties = {
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class GameIntegrationTests {
  record Recorded(int seed, List<Integer> toggles, int score, int ticks) {}

  @Autowired JdbcTemplate jdbc;
  @Autowired StringRedisTemplate redis;
  @Autowired MockMvc mvc;

  @BeforeEach
  void clear() {
    jdbc.update("DELETE FROM game_scores");
    var keys = redis.keys("portfolio:game:*");
    if (!keys.isEmpty()) redis.delete(keys);
  }

  @Test
  void aStartedRunCanBeFinishedOnce() throws Exception {
    var body =
        mvc.perform(post("/api/game/runs"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.seed").isNumber())
            .andReturn()
            .getResponse()
            .getContentAsString();
    var id = UUID.fromString(JsonMapper.shared().readTree(body).get("id").asString());
    assertThat(redis.opsForValue().get("portfolio:game:run:" + id)).isNotNull();

    // Replace it with a run that started long enough ago.
    var run = recorded()[1];
    started(id, run.seed(), run.ticks());
    finish(id, " Roedel 1 ", run.toggles())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.score").value(run.score()))
        .andExpect(jsonPath("$.rank").value(1))
        .andExpect(jsonPath("$.scores[0].name").value("Roedel 1"));
    // Sending it again answers the same and stores nothing new, whatever it claims now.
    finish(id, "Other", List.of())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.score").value(run.score()));
    assertThat(jdbc.queryForObject("SELECT count(*) FROM game_scores", Long.class)).isEqualTo(1);
  }

  @Test
  void refusesRunsThatCannotBeReal() throws Exception {
    var run = recorded()[2];
    // The server never started this one.
    finish(UUID.randomUUID(), "Wolf", run.toggles()).andExpect(status().isUnprocessableContent());
    // Two minutes of play cannot end one second after the start.
    var hurried = UUID.randomUUID();
    started(hurried, run.seed(), 60);
    finish(hurried, "Wolf", run.toggles()).andExpect(status().isUnprocessableContent());
    // The recorded jumps on another course do not bring their score along.
    var other = UUID.randomUUID();
    started(other, 99, run.ticks());
    finish(other, "Wolf", run.toggles())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.score").value(org.hamcrest.Matchers.lessThan(run.score())));
  }

  @Test
  void refusesOddNamesAndOtherSites() throws Exception {
    var run = recorded()[0];
    var id = UUID.randomUUID();
    started(id, run.seed(), run.ticks());
    for (var name : List.of("", "   ", "ThirteenChars", "<b>wolf</b>", "a\\nb"))
      finish(id, name, run.toggles()).andExpect(status().isBadRequest());
    mvc.perform(post("/api/game/runs").header("Sec-Fetch-Site", "cross-site"))
        .andExpect(status().isForbidden());
    // A refused name does not cost the run.
    finish(id, "Zoë_2.0", run.toggles()).andExpect(status().isCreated());
  }

  @Test
  void theListShowsTheBestRunPerName() throws Exception {
    for (int i = 1; i <= 12; i++) store("Wolf " + i, i * 10);
    store("wolf 12", 500);
    store("WOLF 12", 7);
    mvc.perform(get("/api/game/scores"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(10))
        .andExpect(jsonPath("$[0].name").value("wolf 12"))
        .andExpect(jsonPath("$[0].score").value(500))
        .andExpect(jsonPath("$[1].name").value("Wolf 11"));
    // 35 points: behind names 4 to 12, whose best is higher.
    var run = recorded()[0];
    var id = UUID.randomUUID();
    started(id, run.seed(), run.ticks());
    finish(id, "New", run.toggles()).andExpect(jsonPath("$.rank").value(10));
  }

  @Test
  void onlyTheOwnerRemovesAScore() throws Exception {
    store("Rude", 900);
    long id = jdbc.queryForObject("SELECT id FROM game_scores", Long.class);
    var owner = user("owner").roles("ADMIN");
    mvc.perform(get("/api/admin/scores")).andExpect(status().isUnauthorized());
    mvc.perform(delete("/api/admin/scores/" + id).with(owner)).andExpect(status().isForbidden());
    mvc.perform(get("/api/admin/scores").with(owner))
        .andExpect(jsonPath("$[0].name").value("Rude"));
    mvc.perform(delete("/api/admin/scores/" + id).with(owner).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/game/scores")).andExpect(jsonPath("$.length()").value(0));
  }

  private static Recorded[] recorded() throws Exception {
    var runs =
        JsonMapper.shared()
            .readValue(
                Files.readString(Path.of("frontend/src/wolf-run.fixtures.json")), Recorded[].class);
    return Arrays.copyOf(runs, 3);
  }

  /** As if the server handed out this run `ticks` sixtieths of a second ago. */
  private void started(UUID id, int seed, int ticks) {
    long start = Instant.now().toEpochMilli() - ticks * 1000L / 60;
    redis.opsForValue().set("portfolio:game:run:" + id, seed + ":" + start);
  }

  private void store(String name, int score) {
    jdbc.update(
        "INSERT INTO game_scores(run, name, score) VALUES(?, ?, ?)",
        UUID.randomUUID(),
        name,
        score);
  }

  private ResultActions finish(UUID id, String name, List<Integer> toggles) throws Exception {
    return mvc.perform(
        post("/api/game/scores")
            .contentType("application/json")
            .content(
                "{\"run\":\"%s\",\"name\":\"%s\",\"toggles\":%s}".formatted(id, name, toggles)));
  }
}
