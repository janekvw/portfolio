package nl.janek.portfolio.journal;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "journal_revisions")
public class JournalRevision {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private Long entryId;

  @Column(nullable = false)
  private int number;

  @Embedded private JournalText text;
  private UUID coverId;

  @Column(nullable = false)
  private String author;

  @Column(nullable = false, length = 20)
  private String kind;

  @Column(nullable = false)
  private Instant createdAt;

  protected JournalRevision() {}

  JournalRevision(
      long entryId, int number, JournalEditRequest request, String author, String kind) {
    this.entryId = entryId;
    this.number = number;
    text = new JournalText(request);
    coverId = request.coverId();
    this.author = author;
    this.kind = kind;
    createdAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public Long getEntryId() {
    return entryId;
  }

  public int getNumber() {
    return number;
  }

  public String getAuthor() {
    return author;
  }

  public String getKind() {
    return kind;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public JournalEditRequest content() {
    return text.request(coverId);
  }
}
