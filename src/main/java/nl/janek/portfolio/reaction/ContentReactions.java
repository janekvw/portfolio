package nl.janek.portfolio.reaction;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import nl.janek.portfolio.analytics.ReadStatistics;
import nl.janek.portfolio.analytics.ReadStatistics.ContentType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Pixel-icon reactions on projects and journal entries.
 *
 * <p>Concurrency is handled by the database rather than in Java: adding a reaction is an {@code
 * INSERT ... ON CONFLICT DO NOTHING} on a primary key, and totals are counted from the rows. Two
 * simultaneous clicks from one visitor therefore store one row, and clicks from different visitors
 * never overwrite each other's increment (the "lost update" a read-then-write counter would have).
 */
@Service
public class ContentReactions {
  public enum Reaction {
    HEART,
    STAR,
    IDEA,
    PAW
  }

  private final JdbcClient jdbc;
  private final ReadStatistics statistics;

  public ContentReactions(JdbcClient jdbc, ReadStatistics statistics) {
    this.jdbc = jdbc;
    this.statistics = statistics;
  }

  /** Totals per reaction, plus the reactions of this visitor when one is given. */
  public Summary summary(ContentType type, long id, UUID visitor) {
    statistics.requirePublic(type, id);
    Map<Reaction, Long> counts = new EnumMap<>(Reaction.class);
    for (Reaction reaction : Reaction.values()) counts.put(reaction, 0L);
    jdbc.sql(
            """
        SELECT reaction, count(*) AS total FROM content_reactions
        WHERE content_type=:type AND content_id=:id GROUP BY reaction
        """)
        .param("type", type.name())
        .param("id", id)
        .query(
            (rs, n) -> counts.put(Reaction.valueOf(rs.getString("reaction")), rs.getLong("total")))
        .list();
    Set<Reaction> mine = EnumSet.noneOf(Reaction.class);
    if (visitor != null)
      jdbc.sql(
              """
          SELECT reaction FROM content_reactions
          WHERE content_type=:type AND content_id=:id AND visitor=:visitor
          """)
          .param("type", type.name())
          .param("id", id)
          .param("visitor", digest(visitor))
          .query((rs, n) -> mine.add(Reaction.valueOf(rs.getString("reaction"))))
          .list();
    return new Summary(counts, mine);
  }

  /**
   * Sets whether this visitor has given a reaction. The same request twice has the same effect as
   * once (idempotent), which a toggle would not: a retried toggle would undo itself.
   */
  public Summary set(ContentType type, long id, Reaction reaction, UUID visitor, boolean active) {
    statistics.requirePublic(type, id);
    var statement =
        active
            ? """
          INSERT INTO content_reactions(content_type, content_id, reaction, visitor)
          VALUES(:type, :id, :reaction, :visitor) ON CONFLICT DO NOTHING
          """
            : """
          DELETE FROM content_reactions WHERE content_type=:type AND content_id=:id
          AND reaction=:reaction AND visitor=:visitor
          """;
    jdbc.sql(statement)
        .param("type", type.name())
        .param("id", id)
        .param("reaction", reaction.name())
        .param("visitor", digest(visitor))
        .update();
    return summary(type, id, visitor);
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

  public record Summary(Map<Reaction, Long> counts, Set<Reaction> mine) {}
}
