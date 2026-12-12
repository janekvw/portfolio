package nl.janek.portfolio.game;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Hands out runs and keeps their scores.
 *
 * <p>The server picks the course (the seed) and remembers when it did. A finished run is played
 * again from the recorded jumps, so a player can only get a score by a run that really reaches it,
 * on a course they could not choose, in at least the time it takes.
 *
 * <p>A name is not an account. Players with the same name get a number, so "Luna" and "Luna #2" are
 * two people; a random identifier in the browser, stored as a digest, tells them apart.
 */
@Service
public class Highscores {
  static final int SHOWN = 10;

  /** Long enough for the longest run and for typing a name after it. */
  private static final Duration RUN_LIFETIME = Duration.ofHours(1);

  /** Clocks and connections are not exact, so a run may seem slightly too fast. */
  private static final long TOLERANCE_MILLIS = 2000;

  private static final String RUN_KEY = "portfolio:game:run:";
  private final SecureRandom random = new SecureRandom();
  private final JdbcClient jdbc;
  private final StringRedisTemplate redis;
  private final TransactionTemplate transaction;

  public Highscores(JdbcClient jdbc, StringRedisTemplate redis, TransactionTemplate transaction) {
    this.jdbc = jdbc;
    this.redis = redis;
    this.transaction = transaction;
  }

  public Run start() {
    var run = new Run(UUID.randomUUID(), random.nextInt());
    redis
        .opsForValue()
        .set(RUN_KEY + run.id(), run.seed() + ":" + Instant.now().toEpochMilli(), RUN_LIFETIME);
    return run;
  }

  /** Stores the score of a run the server started and that can have ended by now. */
  public Outcome finish(UUID id, UUID player, String name, String country, List<Integer> toggles) {
    String started = redis.opsForValue().get(RUN_KEY + id);
    if (started == null)
      // A repeated request, for example after a lost answer, gets the answer it missed.
      return stored(id).orElse(Outcome.refused(Problem.UNKNOWN_RUN));
    String[] parts = started.split(":");
    var result = WolfRun.replay(Integer.parseInt(parts[0]), toggles);
    long elapsed = Instant.now().toEpochMilli() - Long.parseLong(parts[1]);
    if (result.ticks() * 1000L / WolfRun.TICKS_PER_SECOND > elapsed + TOLERANCE_MILLIS)
      return Outcome.refused(Problem.TOO_FAST);
    transaction.executeWithoutResult(
        status -> store(id, digest(player), name, country, result.score()));
    // Only after storing: when the insert fails, the player can try again.
    redis.delete(RUN_KEY + id);
    return stored(id).orElseThrow();
  }

  private void store(UUID run, String player, String name, String country, int score) {
    // Two new players with one name wait for each other here, so they get different numbers.
    // The lock ends with the transaction.
    jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(lower(:name), 0))")
        .param("name", name)
        .query((rs, row) -> true)
        .single();
    // Scores from before players were told apart belong to the first one who uses the name.
    jdbc.sql(
            """
            UPDATE game_scores SET player = :player
            WHERE lower(name) = lower(:name) AND player IS NULL
            """)
        .param("player", player)
        .param("name", name)
        .update();
    jdbc.sql(
            """
            INSERT INTO game_scores(run, player, name, number, country, score)
            SELECT :run, :player, :name,
              coalesce(min(number) FILTER (WHERE player = :player), max(number) + 1, 1),
              :country, :score
            FROM game_scores WHERE lower(name) = lower(:name)
            ON CONFLICT (run) DO NOTHING
            """)
        .param("run", run)
        .param("player", player)
        .param("name", name)
        .param("country", country, Types.CHAR)
        .param("score", score)
        .update();
  }

  private Optional<Outcome> stored(UUID run) {
    return jdbc.sql("SELECT name, number, score FROM game_scores WHERE run = :run")
        .param("run", run)
        .query(
            (rs, row) -> {
              String name = rs.getString("name");
              int number = rs.getInt("number");
              int score = rs.getInt("score");
              return new Outcome(name, number, score, rank(name, number, score), null);
            })
        .optional();
  }

  /** The best run of each player. */
  public List<Score> best() {
    return jdbc.sql(
            """
            SELECT name, number, country, score FROM (
              SELECT DISTINCT ON (lower(name), number) id, name, number, country, score
              FROM game_scores ORDER BY lower(name), number, score DESC, id
            ) best ORDER BY score DESC, id LIMIT :limit
            """)
        .param("limit", SHOWN)
        .query(Score.class)
        .list();
  }

  private int rank(String name, int number, int score) {
    return jdbc.sql(
            """
            SELECT 1 + count(DISTINCT (lower(name), number)) FROM game_scores
            WHERE score > :score AND (lower(name), number) <> (lower(:name), :number)
            """)
        .param("score", score)
        .param("name", name)
        .param("number", number)
        .query(Integer.class)
        .single();
  }

  /** The highest stored runs for the owner, also several of one name. */
  public List<StoredScore> forAdmin() {
    return jdbc.sql(
            """
            SELECT id, name, number, score, created_at FROM game_scores
            ORDER BY score DESC, id LIMIT 100
            """)
        .query(StoredScore.class)
        .list();
  }

  public boolean delete(long id) {
    return jdbc.sql("DELETE FROM game_scores WHERE id = :id").param("id", id).update() > 0;
  }

  private static String digest(UUID player) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(player.toString().getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  public record Run(UUID id, int seed) {}

  public record Score(String name, int number, String country, int score) {}

  public record StoredScore(long id, String name, int number, int score, Instant createdAt) {}

  enum Problem {
    UNKNOWN_RUN,
    TOO_FAST
  }

  /** A stored score with its place, or the reason it was refused. */
  record Outcome(String name, int number, int score, int rank, Problem problem) {
    static Outcome refused(Problem problem) {
      return new Outcome(null, 0, 0, 0, problem);
    }
  }
}
