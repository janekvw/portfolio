package nl.janek.portfolio.contact;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;

@Entity
@Table(name = "contact_messages")
public class ContactMessage {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 100)
  private String name;

  @Column(nullable = false, length = 254)
  private String email;

  @Column(nullable = false, columnDefinition = "text")
  private String message;

  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  private Instant notifiedAt;
  private Instant receiptSentAt;

  @Column(nullable = false, length = 2)
  private String language;

  protected ContactMessage() {}

  public ContactMessage(ContactRequest request) {
    this(request, Locale.ENGLISH);
  }

  public ContactMessage(ContactRequest request, Locale locale) {
    name = request.name();
    email = request.email();
    message = request.message();
    createdAt = Instant.now();
    language = "nl".equals(locale.getLanguage()) ? "nl" : "en";
  }

  public Long getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getEmail() {
    return email;
  }

  public String getMessage() {
    return message;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getNotifiedAt() {
    return notifiedAt;
  }

  void markNotified() {
    notifiedAt = Instant.now();
  }

  public String getLanguage() {
    return language;
  }

  public Instant getReceiptSentAt() {
    return receiptSentAt;
  }

  void markReceiptSent() {
    receiptSentAt = Instant.now();
  }
}
