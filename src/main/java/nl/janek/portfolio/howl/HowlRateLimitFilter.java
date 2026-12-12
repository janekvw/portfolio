package nl.janek.portfolio.howl;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limits howls per address so one visitor cannot pump up the pack's total.
 *
 * <p>Unlike the in-memory limits of the contact form, chat and reactions, this one lives in Redis:
 * every web process shares the same count, so adding a second server does not double the limit.
 *
 * <p>Registered in {@link HowlConfiguration} rather than as a {@code @Component}:
 * {@code @WebMvcTest} loads every component filter, and those tests have no Redis.
 */
public class HowlRateLimitFilter extends OncePerRequestFilter {
  static final int LIMIT = 20;
  static final Duration WINDOW = Duration.ofMinutes(1);

  /**
   * Counts and, for the first howl of a window, sets the expiry. Redis runs a script as one step,
   * so no other command lands in between: a separate INCR and EXPIRE could leave a key without an
   * expiry when the process stops between them, which would block that address for good.
   */
  private static final RedisScript<Long> COUNT =
      new DefaultRedisScript<>(
          """
          local count = redis.call('INCR', KEYS[1])
          if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
          return count
          """,
          Long.class);

  private static final Logger log = LoggerFactory.getLogger(HowlRateLimitFilter.class);
  private final StringRedisTemplate redis;

  public HowlRateLimitFilter(StringRedisTemplate redis) {
    this.redis = redis;
  }

  /** Seconds to wait, or 0 when this howl may count. */
  long retryAfter(String address) {
    // Hashed so raw addresses do not sit in Redis; the key is gone after one window anyway.
    String key = "portfolio:howls:limit:" + digest(address);
    Long count = redis.execute(COUNT, List.of(key), Long.toString(WINDOW.toMillis()));
    if (count == null || count <= LIMIT) return 0;
    Long left = redis.getExpire(key, TimeUnit.MILLISECONDS);
    return Math.max(1, ((left == null ? WINDOW.toMillis() : left) + 999) / 1000);
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !"POST".equals(request.getMethod()) || !"/api/howls".equals(request.getServletPath());
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    long seconds;
    try {
      seconds = retryAfter(request.getRemoteAddr());
    } catch (RuntimeException error) {
      // Without Redis the howl cannot be counted either; let the controller report that.
      log.warn("Could not check the howl limit", error);
      seconds = 0;
    }
    if (seconds > 0) {
      response.setStatus(429);
      response.setHeader("Retry-After", Long.toString(seconds));
      response.setContentType("application/json");
      response.getWriter().write("{\"message\":\"Too many howls. Please try again later.\"}");
      return;
    }
    chain.doFilter(request, response);
  }

  private static String digest(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
