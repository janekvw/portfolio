package nl.janek.portfolio.canvas;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The canvas all visitors draw on together, one pixel at a time.
 *
 * <p>Pixels are events: placing one only ever adds a row, also when the cell already has a color.
 * The picture is derived from that log (the newest row per cell) instead of being stored next to
 * it, so the two can never disagree and the whole drawing can be replayed.
 */
@Service
public class PixelCanvas {
  public static final int SIZE = 64;
  public static final int COLORS = 16;
  static final Duration COOLDOWN = Duration.ofMinutes(1);
  // A replay covers the latest pixels; older ones are already in the picture it starts with.
  static final int REPLAY_LIMIT = 10_000;
  private static final char EMPTY = '.';
  private final JdbcClient jdbc;
  private final StringRedisTemplate redis;
  private final CanvasLive live;

  public PixelCanvas(JdbcClient jdbc, StringRedisTemplate redis, CanvasLive live) {
    this.jdbc = jdbc;
    this.redis = redis;
    this.live = live;
  }

  /** The picture, row by row: one character per cell, a hexadecimal color or a dot when empty. */
  public String cells() {
    return cells(Long.MAX_VALUE);
  }

  private String cells(long beforeId) {
    char[] cells = new char[SIZE * SIZE];
    Arrays.fill(cells, EMPTY);
    jdbc.sql(
            """
            SELECT DISTINCT ON (y, x) x, y, color FROM canvas_visible_pixels
            WHERE id < :before ORDER BY y, x, id DESC
            """)
        .param("before", beforeId)
        .query(
            rs -> {
              cells[rs.getInt("y") * SIZE + rs.getInt("x")] =
                  Character.forDigit(rs.getInt("color"), COLORS);
            });
    return new String(cells);
  }

  /** How the picture was drawn: where the replay starts and then every pixel in order. */
  public History history() {
    var steps =
        jdbc.sql(
                """
                SELECT * FROM (
                  SELECT * FROM canvas_visible_pixels ORDER BY id DESC LIMIT :limit
                ) latest ORDER BY id
                """)
            .param("limit", REPLAY_LIMIT)
            .query(Pixel.class)
            .list();
    return new History(cells(steps.isEmpty() ? 0 : steps.getFirst().id()), steps);
  }

  /** Seconds until this visitor may place a pixel again, or 0. */
  public long waitSeconds(UUID visitor) {
    Long left = redis.getExpire(cooldownKey(digest(visitor)), TimeUnit.MILLISECONDS);
    // Redis answers with a negative number when there is no such key.
    return left == null || left <= 0 ? 0 : (left + 999) / 1000;
  }

  /**
   * Places a pixel unless the visitor still has to wait.
   *
   * <p>"Set if absent" claims the turn and starts the wait in one atomic step. Checking first and
   * setting afterwards would let two simultaneous requests both see "no wait" and both draw.
   */
  public Placement place(UUID visitor, int x, int y, int color) {
    String digest = digest(visitor);
    String key = cooldownKey(digest);
    if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, "1", COOLDOWN)))
      return new Placement(null, Math.max(1, waitSeconds(visitor)));
    long id;
    try {
      id =
          jdbc.sql(
                  """
              INSERT INTO canvas_pixels(x, y, color, visitor) VALUES(:x, :y, :color, :visitor)
              RETURNING id
              """)
              .param("x", x)
              .param("y", y)
              .param("color", color)
              .param("visitor", digest)
              .query(Long.class)
              .single();
    } catch (RuntimeException error) {
      // Nothing was drawn, so the visitor keeps their turn.
      redis.delete(key);
      throw error;
    }
    live.announce(id, x, y, color);
    return new Placement(id, COOLDOWN.toSeconds());
  }

  private static String cooldownKey(String digest) {
    return "portfolio:canvas:wait:" + digest;
  }

  private static String digest(UUID visitor) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(visitor.toString().getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  public record Pixel(long id, int x, int y, int color, Instant placedAt) {}

  public record History(String start, List<Pixel> steps) {}

  /** The stored pixel's id, or null when the visitor had to wait; and the wait from now on. */
  public record Placement(Long id, long waitSeconds) {}
}
