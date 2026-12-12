package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import nl.janek.portfolio.howl.PackHowls;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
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
class HowlIntegrationTests {
  @Autowired PackHowls howls;
  @Autowired StringRedisTemplate redis;
  @Autowired MockMvc mvc;

  @BeforeEach
  void clear() {
    var keys = redis.keys("portfolio:howls:*");
    if (!keys.isEmpty()) redis.delete(keys);
  }

  @Test
  void simultaneousHowlsAreAllCounted() throws Exception {
    var start = new CountDownLatch(1);
    var totals = new HashSet<Long>();
    try (var pool = Executors.newFixedThreadPool(16)) {
      var howling =
          IntStream.range(0, 200)
              .mapToObj(
                  index ->
                      pool.submit(
                          () -> {
                            start.await();
                            return howls.howl(UUID.randomUUID()).total();
                          }))
              .toList();
      start.countDown();
      for (var howl : howling) totals.add(howl.get());
    }
    // No lost updates: every howl got its own number and the total is exact.
    assertThat(totals).hasSize(200);
    assertThat(howls.total()).isEqualTo(200);
  }

  @Test
  void openPagesHearEveryHowlWithItsId() throws Exception {
    mvc.perform(get("/api/howls"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(0));
    var stream =
        mvc.perform(get("/api/howls/stream"))
            .andExpect(request().asyncStarted())
            .andExpect(header().string("Content-Type", "text/event-stream"))
            .andReturn()
            .getResponse();
    var id = UUID.randomUUID();
    mvc.perform(howl(id, "203.0.113.1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id.toString()))
        .andExpect(jsonPath("$.total").value(1));
    awaitContent(stream, "{\"id\":\"%s\",\"total\":1}".formatted(id));
    assertThat(stream.getContentAsString()).contains("event:howl");
  }

  @Test
  void oneAddressCanHowlTwentyTimesAMinute() throws Exception {
    for (int index = 0; index < 20; index++)
      mvc.perform(howl(UUID.randomUUID(), "203.0.113.7")).andExpect(status().isOk());
    mvc.perform(howl(UUID.randomUUID(), "203.0.113.7"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"));
    // The limit is per address, and refused howls are not counted.
    mvc.perform(howl(UUID.randomUUID(), "203.0.113.8")).andExpect(status().isOk());
    assertThat(howls.total()).isEqualTo(21);
    // The window expires, so the key cannot block an address for good.
    assertThat(redis.keys("portfolio:howls:limit:*"))
        .allSatisfy(key -> assertThat(redis.getExpire(key)).isBetween(1L, 60L));
  }

  @Test
  void otherSitesAndBrokenRequestsCannotHowl() throws Exception {
    mvc.perform(howl(UUID.randomUUID(), "203.0.113.9").header("Sec-Fetch-Site", "cross-site"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/howls").contentType("application/json").content("{\"id\":\"not-a-uuid\"}"))
        .andExpect(status().isBadRequest());
    assertThat(howls.total()).isZero();
  }

  private MockHttpServletRequestBuilder howl(UUID id, String address) {
    return post("/api/howls")
        .contentType("application/json")
        .content("{\"id\":\"%s\"}".formatted(id))
        .with(
            request -> {
              // MockMvc leaves this empty; a real server fills it, and the limit checks it.
              request.setServletPath("/api/howls");
              request.setRemoteAddr(address);
              return request;
            });
  }

  private void awaitContent(MockHttpServletResponse stream, String expected) throws Exception {
    var deadline = Instant.now().plus(Duration.ofSeconds(5));
    while (!stream.getContentAsString().contains(expected) && Instant.now().isBefore(deadline))
      Thread.sleep(25);
    assertThat(stream.getContentAsString()).contains(expected);
  }
}
