package nl.janek.portfolio.chat;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;

class ChatRateLimitFilterTests {
  @Test
  void decodedServletPathCannotBypassLimitsWithAnEncodedUrl() throws Exception {
    for (int i = 0; i < 4; i++) {
      var request = request("encoded-ip");
      request.setRequestURI("/api/%63hat");
      request.setServletPath("/api/chat");
      var response = new MockHttpServletResponse();
      filter.doFilter(request, response, (req, res) -> {});
      assertThat(response.getStatus()).isEqualTo(i < 3 ? 200 : 429);
    }
  }

  private final AtomicLong now = new AtomicLong(1_000_000);
  private final ChatRateLimitFilter filter =
      new ChatRateLimitFilter(
          new Clock() {
            @Override
            public ZoneId getZone() {
              return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
              return this;
            }

            @Override
            public Instant instant() {
              return Instant.ofEpochMilli(now.get());
            }
          });

  private MockHttpServletRequest request(String ip) {
    var request = new MockHttpServletRequest("POST", "/api/chat");
    request.setRemoteAddr(ip);
    request.setContent("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    return request;
  }

  private int send(String ip) throws Exception {
    var response = new MockHttpServletResponse();
    filter.doFilter(request(ip), response, (req, res) -> {});
    return response.getStatus();
  }

  @Test
  void quotasSurviveNewTabsAndBurstWindowExpiry() throws Exception {
    for (int i = 0; i < 16; i++) {
      if (i % 3 == 0) now.addAndGet(10_000);
      assertThat(send("same-ip")).isEqualTo(200);
    }
    now.addAndGet(10_000);
    assertThat(send("same-ip")).isEqualTo(429);
    now.addAndGet(600_000);
    assertThat(send("same-ip")).isEqualTo(200);
  }

  @Test
  void rotatingAddressesStillHitsTheGlobalBudget() throws Exception {
    for (int i = 0; i < 60; i++) assertThat(send("ip-" + i)).isEqualTo(200);
    assertThat(send("another-ip")).isEqualTo(429);
    now.addAndGet(60_000);
    assertThat(send("another-ip")).isEqualTo(200);
  }

  @Test
  void thirtyTabsCannotQueueWorkBehindAnActiveRequest() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    try (var executor = Executors.newSingleThreadExecutor()) {
      var first =
          executor.submit(
              () -> {
                filter.doFilter(
                    request("same-ip"),
                    new MockHttpServletResponse(),
                    (req, res) -> {
                      entered.countDown();
                      try {
                        release.await(3, TimeUnit.SECONDS);
                      } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                      }
                    });
                return null;
              });
      try {
        assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
        for (int i = 0; i < 29; i++) assertThat(send("same-ip")).isEqualTo(429);
      } finally {
        release.countDown();
      }
      first.get(3, TimeUnit.SECONDS);
    }
    assertThat(send("same-ip")).isEqualTo(200);
  }

  @Test
  void chunkedBodyCannotBypassTheByteLimit() throws Exception {
    var request =
        new MockHttpServletRequest("POST", "/api/chat") {
          @Override
          public long getContentLengthLong() {
            return -1;
          }
        };
    request.setContent(new byte[8193]);
    var response = new MockHttpServletResponse();
    filter.doFilter(
        request,
        response,
        (req, res) -> {
          throw new AssertionError("Oversized request reached controller");
        });
    assertThat(response.getStatus()).isEqualTo(413);
  }
}
