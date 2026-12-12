package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import nl.janek.portfolio.canvas.CanvasModeration;
import nl.janek.portfolio.canvas.PixelCanvas;
import nl.janek.portfolio.canvas.PixelCanvas.Placement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(
    properties = {
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class CanvasIntegrationTests {
  @Autowired PixelCanvas canvas;
  @Autowired CanvasModeration moderation;
  @Autowired JdbcTemplate jdbc;
  @Autowired StringRedisTemplate redis;
  @Autowired MockMvc mvc;

  @BeforeEach
  void clear() {
    jdbc.update("DELETE FROM canvas_reverts");
    jdbc.update("DELETE FROM canvas_pixels");
    var keys = redis.keys("portfolio:canvas:*");
    if (!keys.isEmpty()) redis.delete(keys);
  }

  @Test
  void theNewestPixelShowsWhileTheLogKeepsEveryOne() throws Exception {
    assertThat(canvas.cells()).isEqualTo(".".repeat(64 * 64));
    canvas.place(UUID.randomUUID(), 3, 2, 4);
    canvas.place(UUID.randomUUID(), 3, 2, 15);
    canvas.place(UUID.randomUUID(), 63, 63, 0);

    var cells = new StringBuilder(".".repeat(64 * 64));
    cells.setCharAt(2 * 64 + 3, 'f');
    cells.setCharAt(64 * 64 - 1, '0');
    mvc.perform(get("/api/canvas"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.size").value(64))
        .andExpect(jsonPath("$.cells").value(cells.toString()))
        .andExpect(jsonPath("$.waitSeconds").value(0));
    assertThat(
            jdbc.queryForList("SELECT color FROM canvas_pixels WHERE x=3 ORDER BY id", Long.class))
        .containsExactly(4L, 15L);
  }

  @Test
  void simultaneousClicksFromOneVisitorPlaceOnePixel() throws Exception {
    var visitor = UUID.randomUUID();
    var results = new ArrayList<Future<Placement>>();
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      for (int i = 0; i < 30; i++) {
        int x = i;
        results.add(workers.submit(() -> canvas.place(visitor, x, 0, 1)));
      }
      int placed = 0;
      for (var result : results) {
        var placement = result.get(10, TimeUnit.SECONDS);
        if (placement.id() != null) placed++;
        assertThat(placement.waitSeconds()).isBetween(1L, 60L);
      }
      assertThat(placed).isEqualTo(1);
    }
    assertThat(stored()).isEqualTo(1);
  }

  @Test
  void differentVisitorsDoNotWaitForEachOther() throws Exception {
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      var results = new ArrayList<Future<Placement>>();
      for (int i = 0; i < 30; i++)
        results.add(workers.submit(() -> canvas.place(UUID.randomUUID(), 5, 5, 2)));
      for (var result : results) assertThat(result.get(10, TimeUnit.SECONDS).id()).isNotNull();
    }
    assertThat(stored()).isEqualTo(30);
  }

  @Test
  void aVisitorWaitsAMinuteAndSeesHowLong() throws Exception {
    var visitor = UUID.randomUUID();
    mvc.perform(pixel(visitor, 1, 1, 3, "203.0.113.1"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").isNumber())
        .andExpect(jsonPath("$.waitSeconds").value(60));
    mvc.perform(pixel(visitor, 2, 1, 3, "203.0.113.1"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"))
        .andExpect(jsonPath("$.id").doesNotExist());
    mvc.perform(get("/api/canvas").header("Canvas-Visitor", visitor))
        .andExpect(jsonPath("$.waitSeconds").isNumber());
    assertThat(canvas.waitSeconds(visitor)).isBetween(1L, 60L);

    // Only the wait is in Redis; once it expires the visitor may draw again.
    redis.delete(redis.keys("portfolio:canvas:wait:*"));
    mvc.perform(pixel(visitor, 2, 1, 3, "203.0.113.1")).andExpect(status().isCreated());
    // Neither the raw identifier nor the address ends up in storage.
    assertThat(jdbc.queryForList("SELECT DISTINCT visitor FROM canvas_pixels", String.class))
        .singleElement()
        .satisfies(value -> assertThat(value).hasSize(64).doesNotContain(visitor.toString()));
    assertThat(redis.keys("portfolio:canvas:*"))
        .noneMatch(key -> key.contains(visitor.toString()) || key.contains("203.0.113.1"));
  }

  @Test
  void aPixelThatCouldNotBeStoredCostsNoTurn() {
    var visitor = UUID.randomUUID();
    assertThatThrownBy(() -> canvas.place(visitor, 0, 0, 99))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(canvas.waitSeconds(visitor)).isZero();
    assertThat(canvas.place(visitor, 0, 0, 9).id()).isNotNull();
  }

  @Test
  void newIdentifiersDoNotEscapeTheLimitPerAddress() throws Exception {
    for (int i = 0; i < 20; i++)
      mvc.perform(pixel(UUID.randomUUID(), i, 0, 1, "203.0.113.7")).andExpect(status().isCreated());
    mvc.perform(pixel(UUID.randomUUID(), 20, 0, 1, "203.0.113.7"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"));
    mvc.perform(pixel(UUID.randomUUID(), 21, 0, 1, "203.0.113.8")).andExpect(status().isCreated());
    assertThat(stored()).isEqualTo(21);
  }

  @Test
  void refusesPixelsOutsideTheCanvasAndOtherSites() throws Exception {
    var visitor = UUID.randomUUID();
    for (int[] wrong : new int[][] {{64, 0, 0}, {0, -1, 0}, {0, 0, 16}})
      mvc.perform(pixel(visitor, wrong[0], wrong[1], wrong[2], "203.0.113.9"))
          .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/canvas/pixels")
                .contentType("application/json")
                .content("{\"visitor\":\"%s\",\"x\":1,\"y\":1}".formatted(visitor)))
        .andExpect(status().isBadRequest());
    mvc.perform(pixel(visitor, 0, 0, 0, "203.0.113.9").header("Sec-Fetch-Site", "cross-site"))
        .andExpect(status().isForbidden());
    assertThat(stored()).isZero();
    assertThat(canvas.waitSeconds(visitor)).isZero();
  }

  @Test
  void openCanvasesSeeANewPixel() throws Exception {
    var stream =
        mvc.perform(get("/api/canvas/stream"))
            .andExpect(request().asyncStarted())
            .andExpect(header().string("Content-Type", "text/event-stream"))
            .andReturn()
            .getResponse();
    var placed = canvas.place(UUID.randomUUID(), 12, 30, 7);
    var expected = "{\"id\":%d,\"x\":12,\"y\":30,\"color\":7}".formatted(placed.id());
    var deadline = Instant.now().plus(Duration.ofSeconds(5));
    while (!stream.getContentAsString().contains(expected) && Instant.now().isBefore(deadline))
      Thread.sleep(25);
    assertThat(stream.getContentAsString()).contains("event:pixel", expected);
  }

  @Test
  void theReplayDrawsEveryPixelInOrder() throws Exception {
    canvas.place(UUID.randomUUID(), 3, 2, 4);
    canvas.place(UUID.randomUUID(), 0, 0, 1);
    canvas.place(UUID.randomUUID(), 3, 2, 15);
    mvc.perform(get("/api/canvas/history"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.start").value(".".repeat(64 * 64)))
        .andExpect(jsonPath("$.steps[0]").value((2 * 64 + 3) * 16 + 4))
        .andExpect(jsonPath("$.steps[1]").value(1))
        .andExpect(jsonPath("$.steps[2]").value((2 * 64 + 3) * 16 + 15))
        .andExpect(jsonPath("$.steps.length()").value(3));
  }

  @Test
  void aLongReplayStartsFromThePictureBeforeIt() {
    jdbc.update(
        """
        INSERT INTO canvas_pixels(x, y, color, visitor)
        SELECT CASE WHEN n = 1 THEN 9 ELSE 0 END, 0, 5, repeat('a', 64)
        FROM generate_series(1, 10001) n ORDER BY n
        """);
    var history = canvas.history();
    assertThat(history.steps()).hasSize(10_000).allMatch(step -> step.x() == 0);
    assertThat(history.start()).isEqualTo(".........5" + ".".repeat(64 * 64 - 10));
  }

  @Test
  void revertingAVisitorUncoversWhatWasUnderneathAndCanBeUndone() {
    var vandal = UUID.randomUUID();
    canvas.place(UUID.randomUUID(), 0, 0, 3);
    long bad = draw(vandal, 0, 0, 5);
    draw(vandal, 1, 0, 5);
    canvas.place(UUID.randomUUID(), 2, 0, 7);
    assertThat(canvas.cells()).startsWith("557.");

    long revert = moderation.revertVisitor(bad).orElseThrow();
    assertThat(canvas.cells()).startsWith("3.7.");
    // The film loses the pixels too, while the log itself keeps them.
    assertThat(canvas.history().steps()).hasSize(2);
    assertThat(stored()).isEqualTo(4);
    assertThat(moderation.cell(0, 0))
        .extracting(pixel -> pixel.color() + " " + pixel.reverted() + " " + pixel.visitorPixels())
        .containsExactly("5 true 2", "3 false 1");
    // A revert covers the past only.
    draw(vandal, 3, 0, 1);
    assertThat(canvas.cells()).startsWith("3.71");

    assertThat(moderation.undo(revert)).isTrue();
    assertThat(moderation.undo(revert)).isFalse();
    assertThat(canvas.cells()).startsWith("5571");
  }

  @Test
  void twoRevertedVisitorsDoNotUncoverEachOther() {
    long first = canvas.place(UUID.randomUUID(), 0, 0, 5).id();
    long second = canvas.place(UUID.randomUUID(), 0, 0, 6).id();
    moderation.revertVisitor(first);
    moderation.revertVisitor(second);
    assertThat(canvas.cells()).startsWith("..");
  }

  @Test
  void theCanvasCanGoBackToAMoment() {
    long kept = canvas.place(UUID.randomUUID(), 0, 0, 3).id();
    long last = canvas.place(UUID.randomUUID(), 0, 0, 5).id();
    assertThat(moderation.restoreTo(last)).isEmpty();
    assertThat(moderation.restoreTo(kept)).isPresent();
    assertThat(canvas.cells()).startsWith("3.");
    canvas.place(UUID.randomUUID(), 1, 0, 8);
    assertThat(canvas.cells()).startsWith("38");
    assertThat(moderation.reverts())
        .singleElement()
        .satisfies(
            revert -> {
              assertThat(revert.visitor()).isNull();
              assertThat(revert.pixels()).isEqualTo(1);
            });
  }

  @Test
  void onlyTheOwnerModeratesAndOpenCanvasesRedraw() throws Exception {
    long id = canvas.place(UUID.randomUUID(), 0, 0, 5).id();
    var body = "{\"pixelId\":%d}".formatted(id);
    var owner = user("owner").roles("ADMIN");
    String reverts = "/api/admin/canvas/reverts";
    mvc.perform(get("/api/admin/canvas/history")).andExpect(status().isUnauthorized());
    mvc.perform(
            post(reverts + "/visitor").with(csrf()).contentType("application/json").content(body))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post(reverts + "/visitor").with(owner).contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    assertThat(canvas.cells()).startsWith("5");

    var stream =
        mvc.perform(get("/api/canvas/stream"))
            .andExpect(request().asyncStarted())
            .andReturn()
            .getResponse();
    mvc.perform(
            post(reverts + "/visitor")
                .with(owner)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").isNumber());
    var deadline = Instant.now().plus(Duration.ofSeconds(5));
    while (!stream.getContentAsString().contains("event:redraw")
        && Instant.now().isBefore(deadline)) Thread.sleep(25);
    assertThat(stream.getContentAsString()).contains("event:redraw");
    assertThat(canvas.cells()).startsWith(".");

    mvc.perform(get("/api/admin/canvas/cells/0/0").with(owner))
        .andExpect(jsonPath("$[0].reverted").value(true))
        .andExpect(jsonPath("$[0].visitor").value(org.hamcrest.Matchers.hasLength(8)));
    mvc.perform(
            post(reverts + "/moment")
                .with(owner)
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isNotFound());
    long revert = moderation.reverts().getFirst().id();
    mvc.perform(delete(reverts + "/" + revert).with(owner).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(delete(reverts + "/" + revert).with(owner).with(csrf()))
        .andExpect(status().isNotFound());
    assertThat(canvas.cells()).startsWith("5");
  }

  /** Places a pixel without waiting for the visitor's turn. */
  private long draw(UUID visitor, int x, int y, int color) {
    var waits = redis.keys("portfolio:canvas:wait:*");
    if (!waits.isEmpty()) redis.delete(waits);
    return canvas.place(visitor, x, y, color).id();
  }

  private long stored() {
    return jdbc.queryForObject("SELECT count(*) FROM canvas_pixels", Long.class);
  }

  private MockHttpServletRequestBuilder pixel(
      UUID visitor, int x, int y, int color, String address) {
    return post("/api/canvas/pixels")
        .contentType("application/json")
        .content(
            "{\"visitor\":\"%s\",\"x\":%d,\"y\":%d,\"color\":%d}".formatted(visitor, x, y, color))
        .with(
            request -> {
              request.setRemoteAddr(address);
              return request;
            });
  }
}
