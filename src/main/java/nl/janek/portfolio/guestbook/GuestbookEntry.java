package nl.janek.portfolio.guestbook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "guestbook_entries")
public class GuestbookEntry {
  public enum Status {
    PENDING,
    PUBLISHED,
    SPAM,
    HIDDEN
  }

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 60)
  private String name;

  @Column(nullable = false, length = 500)
  private String message;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 10)
  private Status status = Status.PENDING;

  @Column(length = 20)
  private String checkReason;

  @Column(nullable = false, updatable = false)
  private Instant createdAt = Instant.now();

  private Instant checkedAt;
  private Instant moderatedAt;

  // Hibernate adds "AND version = ?" to each update and increments it, so a change
  // based on an outdated copy fails instead of silently overwriting newer work.
  @Version private long version;

  protected GuestbookEntry() {}

  public GuestbookEntry(String name, String message) {
    this.name = name;
    this.message = message;
  }

  /** The background check's verdict; only a pending entry can receive one. */
  void checked(String spamReason) {
    if (status != Status.PENDING) return;
    status = spamReason == null ? Status.PUBLISHED : Status.SPAM;
    checkReason = spamReason;
    checkedAt = Instant.now();
  }

  /** The owner's decision after the check. A pending entry waits for its check first. */
  void moderate(Status target) {
    if (status == Status.PENDING || target == Status.PENDING)
      throw new IllegalStateException("A pending entry cannot be moderated yet.");
    status = target;
    moderatedAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getMessage() {
    return message;
  }

  public Status getStatus() {
    return status;
  }

  public String getCheckReason() {
    return checkReason;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getModeratedAt() {
    return moderatedAt;
  }

  public long getVersion() {
    return version;
  }
}
