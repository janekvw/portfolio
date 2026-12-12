package nl.janek.portfolio.ratelimit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Counts requests per address in a fixed window, shared by every web process. Adding a second
 * server therefore does not double the limit, as it would with a count in memory.
 */
@Component
public class RedisRateLimit {
  /**
   * Counts and, for the first request of a window, sets the expiry. Redis runs a script as one
   * step, so no other command lands in between: a separate INCR and EXPIRE could leave a key
   * without an expiry when the process stops between them, which would block that address for good.
   */
  private static final RedisScript<Long> COUNT =
      new DefaultRedisScript<>(
          """
          local count = redis.call('INCR', KEYS[1])
          if count == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
          return count
          """,
          Long.class);

  private final StringRedisTemplate redis;

  public RedisRateLimit(StringRedisTemplate redis) {
    this.redis = redis;
  }

  /** Counts one request. Returns the seconds to wait, or 0 when it is within the limit. */
  public long retryAfter(String prefix, String address, int limit, Duration window) {
    // Hashed so raw addresses do not sit in Redis; the key is gone after one window anyway.
    String key = prefix + digest(address);
    Long count = redis.execute(COUNT, List.of(key), Long.toString(window.toMillis()));
    if (count == null || count <= limit) return 0;
    Long left = redis.getExpire(key, TimeUnit.MILLISECONDS);
    return Math.max(1, ((left == null ? window.toMillis() : left) + 999) / 1000);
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
