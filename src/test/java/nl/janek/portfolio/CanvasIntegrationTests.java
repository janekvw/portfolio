package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
  @Autowired JdbcTemplate jdbc;
  @Autowired StringRedisTemplate redis;
  @Autowired MockMvc mvc;

  @BeforeEach
  void clear() {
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
