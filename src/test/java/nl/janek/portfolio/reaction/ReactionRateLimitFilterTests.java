package nl.janek.portfolio.reaction;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ReactionRateLimitFilterTests {
  @Test
  void limitsChangesPerAddressWithinTheWindow() {
    var filter = new ReactionRateLimitFilter(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    for (int i = 0; i < ReactionRateLimitFilter.LIMIT; i++)
      assertThat(filter.retryAfter("203.0.113.1")).isZero();
    assertThat(filter.retryAfter("203.0.113.1")).isEqualTo(600);
    assertThat(filter.retryAfter("203.0.113.2")).isZero();
  }

  @Test
  void onlyFiltersReactionChanges() {
    var filter = new ReactionRateLimitFilter();
    var read = new MockHttpServletRequest("GET", "/api/reactions/JOURNAL/1");
    read.setServletPath("/api/reactions/JOURNAL/1");
    var change = new MockHttpServletRequest("PUT", "/api/reactions/JOURNAL/1/HEART");
    change.setServletPath("/api/reactions/JOURNAL/1/HEART");
    assertThat(filter.shouldNotFilter(read)).isTrue();
    assertThat(filter.shouldNotFilter(change)).isFalse();
  }
}
