package nl.janek.portfolio.analytics;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nl.janek.portfolio.journal.JournalRepository;
import nl.janek.portfolio.project.ProjectRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReadStatistics {
  private static final String PREFIX = "{portfolio:reads}:";
  private static final String ACTIVE = PREFIX + "active";
  private static final String PENDING = PREFIX + "pending";
  private static final DefaultRedisScript<Long> RECORD =
      new DefaultRedisScript<>(
          """
      if redis.call('SET', KEYS[1], '1', 'NX', 'EX', 1800) then
        redis.call('HINCRBY', KEYS[2], ARGV[1], 1)
        return 1
      end
      return 0
      """,
          Long.class);
  private static final DefaultRedisScript<Long> SNAPSHOT =
      new DefaultRedisScript<>(
          """
      if redis.call('HLEN', KEYS[1]) == 0 then return 0 end
      redis.call('RENAME', KEYS[1], KEYS[3])
      redis.call('SADD', KEYS[2], ARGV[1])
      return 1
      """,
          Long.class);
  private static final DefaultRedisScript<Long> CLEAN =
      new DefaultRedisScript<>(
          """
      redis.call('DEL', KEYS[1])
      redis.call('SREM', KEYS[2], ARGV[1])
      return 1
      """,
          Long.class);
  private final StringRedisTemplate redis;
  private final JdbcClient jdbc;
  private final ProjectRepository projects;
  private final JournalRepository journal;
  private final TransactionTemplate transaction;

  public ReadStatistics(
      StringRedisTemplate redis,
      JdbcClient jdbc,
      ProjectRepository projects,
      JournalRepository journal,
      PlatformTransactionManager manager) {
    this.redis = redis;
    this.jdbc = jdbc;
    this.projects = projects;
    this.journal = journal;
    this.transaction = new TransactionTemplate(manager);
  }

  public enum ContentType {
    PROJECT,
    JOURNAL
  }

  public void requirePublic(ContentType type, long id) {
    boolean visible =
        id > 0
            && (type == ContentType.PROJECT
                ? projects.existsById(id)
                : journal.findById(id).map(entry -> entry.isPublished()).orElse(false));
    if (!visible) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  }

  public boolean record(ContentType type, long id, UUID session) {
    requirePublic(type, id);
    String field = LocalDate.now(ZoneOffset.UTC) + "|" + type + "|" + id;
    return Long.valueOf(1)
        .equals(
            redis.execute(
                RECORD,
                List.of(PREFIX + "seen:" + type + ":" + id + ":" + digest(session), ACTIVE),
                field));
  }

  private String digest(UUID value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  public long total(ContentType type, long id) {
    requirePublic(type, id);
    return jdbc.sql(
            "SELECT coalesce(sum(reads), 0) FROM content_read_daily WHERE content_type=:type AND content_id=:id")
        .param("type", type.name())
        .param("id", id)
        .query(Long.class)
        .single();
  }

  public void flush() {
    String batch = UUID.randomUUID().toString();
    redis.execute(SNAPSHOT, List.of(ACTIVE, PENDING, PREFIX + "batch:" + batch), batch);
    // Immutable batches remain in Redis until SQL commits. Concurrent flushers and
    // retries after a crash cannot add the same batch twice.
    for (int i = 0; i < 10; i++) {
      String pending = redis.opsForSet().randomMember(PENDING);
      if (pending == null) break;
      persistBatch(UUID.fromString(pending));
    }
  }

  public void persistBatch(UUID batch) {
    String key = PREFIX + "batch:" + batch;
    Map<Object, Object> counts = redis.opsForHash().entries(key);
    if (counts.isEmpty()) {
      redis.execute(CLEAN, List.of(key, PENDING), batch.toString());
      return;
    }
    transaction.executeWithoutResult(
        status -> {
          int inserted =
              jdbc.sql("INSERT INTO content_read_batches(id) VALUES(:id) ON CONFLICT DO NOTHING")
                  .param("id", batch)
                  .update();
          if (inserted == 0) return;
          for (var count : counts.entrySet()) {
            String[] parts = count.getKey().toString().split("\\|");
            jdbc.sql(
                    """
            INSERT INTO content_read_daily(read_day, content_type, content_id, reads)
            VALUES(:day, :type, :id, :reads)
            ON CONFLICT(content_type, content_id, read_day)
            DO UPDATE SET reads=content_read_daily.reads + EXCLUDED.reads
            """)
                .param("day", LocalDate.parse(parts[0]))
                .param("type", ContentType.valueOf(parts[1]).name())
                .param("id", Long.parseLong(parts[2]))
                .param("reads", Long.parseLong(count.getValue().toString()))
                .update();
          }
        });
    redis.execute(CLEAN, List.of(key, PENDING), batch.toString());
  }

  public Report report(int days, int page) {
    if ((days != 7 && days != 30) || page < 0 || page > 10000)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    LocalDate since = LocalDate.now(ZoneOffset.UTC).minusDays(days - 1);
    var rows =
        jdbc.sql(
                """
        SELECT d.content_type, d.content_id,
            coalesce(p.title, e.title, '#' || d.content_id::text) AS title,
            sum(d.reads) AS total,
            coalesce(sum(d.reads) FILTER (WHERE d.read_day >= :since), 0) AS recent
        FROM content_read_daily d
        LEFT JOIN projects p ON d.content_type='PROJECT' AND d.content_id=p.id
        LEFT JOIN journal_entries e ON d.content_type='JOURNAL' AND d.content_id=e.id
        GROUP BY d.content_type, d.content_id, p.title, e.title
        ORDER BY recent DESC, total DESC, d.content_type, d.content_id LIMIT 25 OFFSET :offset
        """)
            .param("since", since)
            .param("offset", (long) page * 25)
            .query(
                (rs, n) ->
                    new Ranking(
                        rs.getString("content_type"),
                        rs.getLong("content_id"),
                        rs.getString("title"),
                        rs.getLong("recent"),
                        rs.getLong("total")))
            .list();
    long items =
        jdbc.sql(
                "SELECT count(*) FROM (SELECT DISTINCT content_type, content_id FROM content_read_daily) counted")
            .query(Long.class)
            .single();
    long total =
        jdbc.sql("SELECT coalesce(sum(reads), 0) FROM content_read_daily")
            .query(Long.class)
            .single();
    long recent =
        jdbc.sql("SELECT coalesce(sum(reads), 0) FROM content_read_daily WHERE read_day >= :since")
            .param("since", since)
            .query(Long.class)
            .single();
    var daily =
        jdbc.sql(
                """
        SELECT day::date AS day, coalesce(sum(d.reads), 0) AS reads
        FROM generate_series(CAST(:since AS date), CAST(:today AS date), INTERVAL '1 day') day
        LEFT JOIN content_read_daily d ON d.read_day=day::date
        GROUP BY day ORDER BY day
        """)
            .param("since", since)
            .param("today", LocalDate.now(ZoneOffset.UTC))
            .query((rs, n) -> new Daily(rs.getDate("day").toLocalDate(), rs.getLong("reads")))
            .list();
    return new Report(rows, daily, total, recent, page, (int) ((items + 24) / 25));
  }

  public record Ranking(String type, long id, String title, long recent, long total) {}

  public record Daily(LocalDate day, long reads) {}

  public record Report(
      List<Ranking> items, List<Daily> daily, long total, long recent, int page, int totalPages) {}
}
