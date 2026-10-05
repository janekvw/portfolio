package nl.janek.portfolio.journal;

import jakarta.persistence.*;
import java.time.Instant;
import nl.janek.portfolio.media.MediaImage;

@Entity
@Table(name = "journal_entries")
public class JournalEntry {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 160)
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

  @ManyToOne
  @JoinColumn(name = "cover_id")
  private MediaImage cover;

  @Column(nullable = false)
  private boolean published;

  private Instant publishedAt;

  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private Instant updatedAt;

  public JournalEntry() {}

  public void update(JournalEditRequest request, MediaImage cover) {
    slug = request.slug().strip();
    title = request.title().strip();
    summary = request.summary().strip();
    body = request.body().strip();
    titleNl = normalize(request.titleNl());
    summaryNl = normalize(request.summaryNl());
    bodyNl = normalize(request.bodyNl());
    this.cover = cover;
    if (request.published() && !published) publishedAt = Instant.now();
    published = request.published();
  }

  private String normalize(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  @PrePersist
  void created() {
    createdAt = Instant.now();
    updatedAt = createdAt;
  }

  @PreUpdate
  void updated() {
    updatedAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public String getSlug() {
    return slug;
  }

  public String getTitle() {
    return title;
  }

  public String getSummary() {
    return summary;
  }

  public String getBody() {
    return body;
  }

  public String getTitleNl() {
    return titleNl;
  }

  public String getSummaryNl() {
    return summaryNl;
  }

  public String getBodyNl() {
    return bodyNl;
  }

  public MediaImage getCover() {
    return cover;
  }

  public boolean isPublished() {
    return published;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
