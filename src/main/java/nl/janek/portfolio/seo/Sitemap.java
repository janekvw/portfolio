package nl.janek.portfolio.seo;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The addresses search engines may visit: the fixed pages, every project and every published
 * journal entry. The list is kept in memory and thrown away as soon as public content changes.
 */
@Component
public class Sitemap {
  /** The public pages of the Vue router that are always there. */
  static final List<String> PAGES =
      List.of(
          "/",
          "/about",
          "/projects",
          "/journal",
          "/guestbook",
          "/arcade",
          "/arcade/wolf-run",
          "/arcade/melody-maker",
          "/canvas",
          "/contact");

  /** One address; lastModified is only known for journal entries. */
  public record Entry(String path, Instant lastModified) {}

  private final JdbcClient jdbc;
  // One list for the whole site. The hour is a safety net; changes normally clear it at once.
  private final Cache<String, List<Entry>> cache =
      Caffeine.newBuilder().maximumSize(1).expireAfterWrite(Duration.ofHours(1)).build();

  public Sitemap(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<Entry> entries() {
    return cache.get("all", ignored -> load());
  }

  /**
   * Runs after the change committed, so a rolled-back edit never empties the cache for nothing.
   * Changes made outside a transaction count at once.
   */
  @TransactionalEventListener(fallbackExecution = true)
  public void changed(PublicContentChanged event) {
    cache.invalidateAll();
  }

  private List<Entry> load() {
    var entries = new ArrayList<Entry>();
    PAGES.forEach(path -> entries.add(new Entry(path, null)));
    jdbc.sql("SELECT id FROM projects ORDER BY id")
        .query(Long.class)
        .list()
        .forEach(id -> entries.add(new Entry("/projects/" + id, null)));
    entries.addAll(
        jdbc.sql(
                """
                SELECT live_slug, published_at FROM journal_entries
                WHERE published AND live_slug IS NOT NULL
                ORDER BY published_at DESC
                """)
            .query(
                (row, number) ->
                    new Entry(
                        "/journal/" + row.getString("live_slug"),
                        row.getTimestamp("published_at") == null
                            ? null
                            : row.getTimestamp("published_at").toInstant()))
            .list());
    return List.copyOf(entries);
  }
}
