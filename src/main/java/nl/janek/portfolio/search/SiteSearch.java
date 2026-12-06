package nl.janek.portfolio.search;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.ToIntFunction;
import nl.janek.portfolio.chat.ChatKnowledge.Page;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * One search across pages, projects and published journal entries.
 *
 * <p>Journal entries use their stored full-text index, which grows with the journal. The handful of
 * projects are matched with a text vector built during the query: an index would cost more to
 * maintain than it saves. Pages come from the chat's page descriptions. When nothing matches, each
 * query word is compared with known words by trigram similarity (pg_trgm) to suggest a correction.
 */
@Service
public class SiteSearch {
  static final int LIMIT = 5;
  private static final int SUMMARY_LENGTH = 160;
  private static final double SUGGESTION_SIMILARITY = 0.3;
  private final JdbcClient jdbc;

  public SiteSearch(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Results find(String query, Locale locale) {
    boolean dutch = "nl".equals(locale.getLanguage());
    String language = dutch ? "nl" : "en";
    String config = dutch ? "dutch" : "english";
    var pages = pages(query, language);
    var projects = projects(query, dutch, config);
    var journal = journal(query, dutch, config);
    String suggestion =
        pages.isEmpty() && projects.isEmpty() && journal.isEmpty()
            ? suggestion(query, dutch, language)
            : null;
    return new Results(query, suggestion, pages, projects, journal);
  }

  private List<Hit> pages(String query, String language) {
    // Short words such as "en" would match inside almost every description.
    var words = words(query).stream().filter(word -> word.length() >= 3).toList();
    // A page's own keywords rank above a word that merely appears in its description.
    ToIntFunction<Page> score =
        page -> {
          if (page.mentionedIn(query)) return 2;
          String text =
              (page.label(language) + " " + page.description(language)).toLowerCase(Locale.ROOT);
          return words.stream().anyMatch(text::contains) ? 1 : 0;
        };
    return Arrays.stream(Page.values())
        .filter(page -> score.applyAsInt(page) > 0)
        .sorted(Comparator.comparingInt(score).reversed())
        .limit(LIMIT)
        .map(page -> new Hit(page.label(language), page.description(language), page.path()))
        .toList();
  }

  private List<Hit> projects(String query, boolean dutch, String config) {
    // Column expressions come only from this code; the query text is always a parameter.
    String title = localized("p.title", "p.title_nl", dutch);
    String description = localized("p.description", "p.description_nl", dutch);
    String story =
        "concat_ws(' ', %s, %s, %s)"
            .formatted(
                localized("p.challenge", "p.challenge_nl", dutch),
                localized("p.approach", "p.approach_nl", dutch),
                localized("p.outcome", "p.outcome_nl", dutch));
    return jdbc.sql(
            """
        SELECT p.id, %1$s AS title, %2$s AS summary
        FROM projects p, LATERAL (SELECT
            setweight(to_tsvector(CAST(:config AS regconfig), %1$s), 'A') ||
            setweight(to_tsvector(CAST(:config AS regconfig),
                array_to_string(p.technologies, ' ')), 'A') ||
            setweight(to_tsvector(CAST(:config AS regconfig), %2$s), 'B') ||
            setweight(to_tsvector(CAST(:config AS regconfig), %3$s), 'C') AS vector) document
        WHERE document.vector @@ plainto_tsquery(CAST(:config AS regconfig), :text)
        ORDER BY ts_rank(document.vector, plainto_tsquery(CAST(:config AS regconfig), :text)) DESC,
            p.id DESC
        LIMIT :limit
        """
                .formatted(title, description, story))
        .param("config", config)
        .param("text", query)
        .param("limit", LIMIT)
        .query(
            (rs, n) ->
                new Hit(
                    rs.getString("title"),
                    shorten(rs.getString("summary")),
                    "/projects/" + rs.getLong("id")))
        .list();
  }

  private List<Hit> journal(String query, boolean dutch, String config) {
    String vector = dutch ? "d.search_nl" : "d.search_en";
    String title = dutch ? "d.title_nl" : "d.title";
    String summary = dutch ? "d.summary_nl" : "d.summary";
    return jdbc.sql(
            """
        SELECT e.slug, %2$s AS title, %3$s AS summary
        FROM journal_search_documents d JOIN journal_entries e ON e.id=d.entry_id
        WHERE e.published=TRUE AND e.published_revision_id=d.revision_id
        AND %1$s @@ plainto_tsquery(CAST(:config AS regconfig), :text)
        ORDER BY ts_rank(%1$s, plainto_tsquery(CAST(:config AS regconfig), :text)) DESC,
            e.published_at DESC, e.id DESC
        LIMIT :limit
        """
                .formatted(vector, title, summary))
        .param("config", config)
        .param("text", query)
        .param("limit", LIMIT)
        .query(
            (rs, n) ->
                new Hit(
                    rs.getString("title"),
                    shorten(rs.getString("summary")),
                    "/journal/" + rs.getString("slug")))
        .list();
  }

  /**
   * Replaces each query word that the site does not contain with the most similar known word. The
   * known words are collected while asking, from titles, summaries, technologies and page labels;
   * at this site's size that is cheaper than keeping a separate word list up to date.
   */
  private String suggestion(String query, boolean dutch, String language) {
    String pageText =
        Arrays.stream(Page.values())
            .map(page -> page.label(language) + " " + page.description(language))
            .reduce("", (left, right) -> left + " " + right);
    String vocabulary =
        """
        SELECT DISTINCT lower(word) AS word FROM (
            SELECT regexp_split_to_table(%s || ' ' || %s, '[^[:alnum:]]+')
            FROM journal_search_documents d JOIN journal_entries e ON e.id=d.entry_id
            WHERE e.published=TRUE AND e.published_revision_id=d.revision_id
            UNION ALL
            SELECT regexp_split_to_table(%s || ' ' || %s || ' '
                || array_to_string(p.technologies, ' '), '[^[:alnum:]]+')
            FROM projects p
            UNION ALL
            SELECT regexp_split_to_table(:pages, '[^[:alnum:]]+')
        ) words(word) WHERE length(word) >= 3
        """
            .formatted(
                dutch ? "d.title_nl" : "d.title",
                dutch ? "d.summary_nl" : "d.summary",
                localized("p.title", "p.title_nl", dutch),
                localized("p.description", "p.description_nl", dutch));
    var corrected = new ArrayList<String>();
    boolean changed = false;
    for (String word : words(query)) {
      String replacement = word;
      if (word.length() >= 3) {
        var match =
            jdbc.sql(
                    "WITH vocabulary AS ("
                        + vocabulary
                        + """
                ) SELECT word FROM vocabulary
                WHERE similarity(word, :word) >= :threshold
                ORDER BY word = :word DESC, similarity(word, :word) DESC, word LIMIT 1
                """)
                .param("pages", pageText)
                .param("word", word)
                .param("threshold", SUGGESTION_SIMILARITY)
                .query(String.class)
                .optional();
        if (match.isPresent()) replacement = match.get();
      }
      changed |= !replacement.equals(word);
      corrected.add(replacement);
    }
    return changed ? String.join(" ", corrected) : null;
  }

  private static String localized(String english, String dutch, boolean useDutch) {
    return useDutch
        ? "coalesce(nullif(%s, ''), %s)".formatted(dutch, english)
        : "coalesce(%s, '')".formatted(english);
  }

  private static List<String> words(String query) {
    return Arrays.stream(query.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
        .filter(word -> !word.isBlank())
        .limit(6)
        .toList();
  }

  private static String shorten(String text) {
    if (text == null || text.length() <= SUMMARY_LENGTH) return text;
    int end = text.lastIndexOf(' ', SUMMARY_LENGTH);
    return text.substring(0, end > 0 ? end : SUMMARY_LENGTH).strip() + "…";
  }

  public record Hit(String title, String summary, String path) {}

  public record Results(
      String query, String suggestion, List<Hit> pages, List<Hit> projects, List<Hit> journal) {}
}
