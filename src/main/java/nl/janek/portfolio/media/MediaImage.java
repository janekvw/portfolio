package nl.janek.portfolio.media;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "media_images")
public class MediaImage {
  @Id private UUID id;

  @Column(nullable = false, length = 300)
  private String alt;

  @Column(length = 300)
  private String altNl;

  @Column(nullable = false)
  private int width;

  @Column(nullable = false)
  private int height;

  @Column(nullable = false)
  private Instant createdAt;

  @Column(nullable = false, length = 20)
  private String processingStatus = "READY";

  protected MediaImage() {}

  public MediaImage(UUID id, String alt, String altNl, int width, int height) {
    this.id = id;
    this.alt = alt.strip();
    this.altNl = altNl == null || altNl.isBlank() ? null : altNl.strip();
    this.width = width;
    this.height = height;
    this.createdAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public String getAlt() {
    return alt;
  }

  public String getAltNl() {
    return altNl;
  }

  public int getWidth() {
    return width;
  }

  public int getHeight() {
    return height;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public String getProcessingStatus() {
    return processingStatus;
  }

  public boolean isReady() {
    return "READY".equals(processingStatus);
  }

  void queued() {
    processingStatus = "QUEUED";
  }

  void ready() {
    processingStatus = "READY";
  }

  void failed() {
    if (!isReady()) processingStatus = "FAILED";
  }

  public String getUrl() {
    return "/api/media/" + id + "/full.jpg";
  }

  public String getMediumUrl() {
    return "/api/media/" + id + "/medium.jpg";
  }

  public String getThumbnailUrl() {
    return "/api/media/" + id + "/thumbnail.jpg";
  }

  public int getThumbnailWidth() {
    return resizedWidth(640);
  }

  public int getMediumWidth() {
    return resizedWidth(1280);
  }

  private int resizedWidth(int bound) {
    return Math.max(
        1, (int) Math.round(width * Math.min(1.0, (double) bound / Math.max(width, height))));
  }
}
