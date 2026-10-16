package nl.janek.portfolio.media;

import java.util.Locale;
import java.util.UUID;

public record ImageResponse(
    UUID id,
    String alt,
    int width,
    int height,
    String url,
    String mediumUrl,
    int mediumWidth,
    String thumbnailUrl,
    int thumbnailWidth) {
  public static ImageResponse from(MediaImage image, Locale locale) {
    if (image == null || !image.isReady()) return null;
    String alt =
        "nl".equals(locale.getLanguage()) && image.getAltNl() != null
            ? image.getAltNl()
            : image.getAlt();
    return new ImageResponse(
        image.getId(),
        alt,
        image.getWidth(),
        image.getHeight(),
        image.getUrl(),
        image.getMediumUrl(),
        image.getMediumWidth(),
        image.getThumbnailUrl(),
        image.getThumbnailWidth());
  }
}
