package nl.janek.portfolio.journal;

import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class JournalSearch {
  private final JdbcClient jdbc;

  public JournalSearch(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Results find(String text, Locale locale, int page, int size) {
    // Column names come only from this whitelist. Search text is always a parameter.
    boolean dutch = "nl".equals(locale.getLanguage());
    String vector = dutch ? "d.search_nl" : "d.search_en";
    String config = dutch ? "dutch" : "english";
    String from =
        """
        FROM journal_search_documents d JOIN journal_entries e ON e.id=d.entry_id
        WHERE e.published=TRUE AND e.published_revision_id=d.revision_id
        AND %s @@ plainto_tsquery(CAST(:config AS regconfig), :text)
        """
            .formatted(vector);
    long total =
        jdbc.sql("SELECT count(*) " + from)
            .param("config", config)
            .param("text", text)
            .query(Long.class)
            .single();
    var ids =
        jdbc.sql(
                "SELECT d.entry_id "
                    + from
                    + """
        ORDER BY ts_rank(%s, plainto_tsquery(CAST(:config AS regconfig), :text)) DESC,
        e.published_at DESC, e.id DESC LIMIT :size OFFSET :offset
        """
                        .formatted(vector))
            .param("config", config)
            .param("text", text)
            .param("size", size)
            .param("offset", (long) page * size)
            .query(Long.class)
            .list();
    return new Results(ids, total);
  }

  void remove(long id) {
    jdbc.sql("DELETE FROM journal_search_documents WHERE entry_id=:id").param("id", id).update();
  }

  void index(long id, long revisionId, JournalEditRequest content) {
    jdbc.sql(
            """
        INSERT INTO journal_search_documents(entry_id, revision_id, title, summary, body,
            title_nl, summary_nl, body_nl)
        VALUES(:id, :revision, :title, :summary, :body, :titleNl, :summaryNl, :bodyNl)
        ON CONFLICT(entry_id) DO UPDATE SET revision_id=EXCLUDED.revision_id,
            title=EXCLUDED.title, summary=EXCLUDED.summary, body=EXCLUDED.body,
            title_nl=EXCLUDED.title_nl, summary_nl=EXCLUDED.summary_nl, body_nl=EXCLUDED.body_nl
        """)
        .param("id", id)
        .param("revision", revisionId)
        .param("title", content.title())
        .param("summary", content.summary())
        .param("body", content.body())
        .param("titleNl", translated(content.title(), content.titleNl()))
        .param("summaryNl", translated(content.summary(), content.summaryNl()))
        .param("bodyNl", translated(content.body(), content.bodyNl()))
        .update();
  }

  private String translated(String english, String dutch) {
    return dutch == null || dutch.isBlank() ? english : dutch;
  }

  public record Results(List<Long> ids, long total) {}
}
