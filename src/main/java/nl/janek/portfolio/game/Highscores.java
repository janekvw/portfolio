package nl.janek.portfolio.game;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Hands out runs and keeps their scores.
 *
 * <p>The server picks the course (the seed) and remembers when it did. A finished run is played
 * again from the recorded jumps, so a player can only get a score by a run that really reaches it,
 * on a course they could not choose, in at least the time it takes.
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

  public Highscores(JdbcClient jdbc, StringRedisTemplate redis) {
    this.jdbc = jdbc;
    this.redis = redis;
  }

  public Run start() {
    var run = new Run(UUID.randomUUID(), random.nextInt());
    redis
        .opsForValue()
        .set(RUN_KEY + run.id(), run.seed() + ":" + Instant.now().toEpochMilli(), RUN_LIFETIME);
    return run;
  }

  /** Stores the score of a run the server started and that can have ended by now. */
  public Outcome finish(UUID id, String name, List<Integer> toggles) {
    String started = redis.opsForValue().get(RUN_KEY + id);
    if (started == null) {
      // A repeated request, for example after a lost answer, gets the answer it missed.
      return jdbc.sql("SELECT score, name FROM game_scores WHERE run = :run")
          .param("run", id)
          .query(
              (rs, row) ->
                  Outcome.saved(rs.getInt("score"), rank(rs.getString("name"), rs.getInt("score"))))
          .optional()
          .orElse(Outcome.refused(Problem.UNKNOWN_RUN));
    }
    String[] parts = started.split(":");
    var result = WolfRun.replay(Integer.parseInt(parts[0]), toggles);
    long elapsed = Instant.now().toEpochMilli() - Long.parseLong(parts[1]);
    if (result.ticks() * 1000L / WolfRun.TICKS_PER_SECOND > elapsed + TOLERANCE_MILLIS)
      return Outcome.refused(Problem.TOO_FAST);
    jdbc.sql(
            """
            INSERT INTO game_scores(run, name, score) VALUES(:run, :name, :score)
            ON CONFLICT (run) DO NOTHING
            """)
        .param("run", id)
        .param("name", name)
        .param("score", result.score())
        .update();
    // Only after storing: when the insert fails, the player can try again.
    redis.delete(RUN_KEY + id);
    return Outcome.saved(result.score(), rank(name, result.score()));
  }

  /** The best run of each name. */
  public List<Score> best() {
    return jdbc.sql(
            """
            SELECT name, score FROM (
              SELECT DISTINCT ON (lower(name)) id, name, score
              FROM game_scores ORDER BY lower(name), score DESC, id
            ) best ORDER BY score DESC, id LIMIT :limit
            """)
        .param("limit", SHOWN)
        .query(Score.class)
        .list();
  }

  private int rank(String name, int score) {
    return jdbc.sql(
            """
            SELECT 1 + count(DISTINCT lower(name)) FROM game_scores
            WHERE score > :score AND lower(name) <> lower(:name)
            """)
        .param("score", score)
        .param("name", name)
        .query(Integer.class)
        .single();
  }

  /** The highest stored runs for the owner, also several of one name. */
  public List<StoredScore> forAdmin() {
    return jdbc.sql(
            """
            SELECT id, name, score, created_at FROM game_scores
            ORDER BY score DESC, id LIMIT 100
            """)
        .query(StoredScore.class)
        .list();
  }

  public boolean delete(long id) {
    return jdbc.sql("DELETE FROM game_scores WHERE id = :id").param("id", id).update() > 0;
  }

  public record Run(UUID id, int seed) {}

  public record Score(String name, int score) {}

  public record StoredScore(long id, String name, int score, Instant createdAt) {}

  enum Problem {
    UNKNOWN_RUN,
    TOO_FAST
  }

  /** A stored score with its place, or the reason it was refused. */
  record Outcome(int score, int rank, Problem problem) {
    static Outcome saved(int score, int rank) {
      return new Outcome(score, rank, null);
    }

    static Outcome refused(Problem problem) {
      return new Outcome(0, 0, problem);
    }
  }
}
