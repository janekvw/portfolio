package nl.janek.portfolio.journal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.UUID;

@Embeddable
public class JournalText {
  @Column(nullable = false, length = 160)
  private String slug;

  @Column(nullable = false)
  private String title;

  @Column(nullable = false, columnDefinition = "text")
  private String summary;

  @Column(nullable = false, columnDefinition = "text")
  private String body;

  private String titleNl;

  @Column(columnDefinition = "text")
  private String summaryNl;

  @Column(columnDefinition = "text")
  private String bodyNl;

  protected JournalText() {}

  JournalText(JournalEditRequest request) {
    slug = request.slug();
    title = request.title();
    summary = request.summary();
    body = request.body();
    titleNl = request.titleNl();
    summaryNl = request.summaryNl();
    bodyNl = request.bodyNl();
  }

  JournalEditRequest request(UUID coverId) {
    return new JournalEditRequest(
        slug, title, summary, body, titleNl, summaryNl, bodyNl, coverId, false);
  }
}
