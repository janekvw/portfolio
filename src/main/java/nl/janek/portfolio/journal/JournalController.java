package nl.janek.portfolio.journal;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import nl.janek.portfolio.media.ImageResponse;
import nl.janek.portfolio.media.MediaImage;
import nl.janek.portfolio.media.MediaImageRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/journal")
public class JournalController {
  private final JournalRepository entries;
  private final JournalRevisionRepository revisions;
  private final MediaImageRepository images;

  public JournalController(
      JournalRepository entries, JournalRevisionRepository revisions, MediaImageRepository images) {
    this.entries = entries;
    this.revisions = revisions;
    this.images = images;
  }

  @GetMapping
  public JournalPage index(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "6") int size,
      Locale locale) {
    if (page < 0 || size < 1 || size > 20)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    var result =
        entries.findByPublishedTrue(
            PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "publishedAt", "id")));
    var snapshots =
        revisions
            .findAllById(
                result.getContent().stream()
                    .map(JournalEntry::getPublishedRevisionId)
                    .filter(Objects::nonNull)
                    .toList())
            .stream()
            .collect(Collectors.toMap(JournalRevision::getId, Function.identity()));
    var content =
        result.getContent().stream()
            .collect(
                Collectors.toMap(
                    JournalEntry::getId,
                    entry ->
                        snapshots.containsKey(entry.getPublishedRevisionId())
                            ? snapshots.get(entry.getPublishedRevisionId()).content()
                            : entry.snapshot()));
    var covers =
        images
            .findAllById(
                content.values().stream()
                    .map(JournalEditRequest::coverId)
                    .filter(Objects::nonNull)
                    .toList())
            .stream()
            .collect(Collectors.toMap(MediaImage::getId, Function.identity()));
    return new JournalPage(
        result.getContent().stream()
            .map(entry -> summary(entry, content.get(entry.getId()), covers, locale))
            .toList(),
        page,
        result.getTotalPages(),
        result.getTotalElements());
  }

  @GetMapping("/{slug}")
  public JournalDetail show(@PathVariable String slug, Locale locale) {
    var entry =
        entries
            .findBySlugAndPublishedTrue(slug)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    var revision =
        entry.getPublishedRevisionId() == null
            ? null
            : revisions.findById(entry.getPublishedRevisionId()).orElseThrow();
    var content = revision == null ? entry.snapshot() : revision.content();
    var cover = content.coverId() == null ? null : images.findById(content.coverId()).orElse(null);
    return new JournalDetail(
        entry.getId(),
        content.slug(),
        translated(content.title(), content.titleNl(), locale),
        translated(content.summary(), content.summaryNl(), locale),
        translated(content.body(), content.bodyNl(), locale),
        entry.getPublishedAt(),
        revision == null ? entry.getUpdatedAt() : revision.getCreatedAt(),
        ImageResponse.from(cover, locale));
  }

  private JournalSummary summary(
      JournalEntry entry,
      JournalEditRequest content,
      Map<java.util.UUID, MediaImage> covers,
      Locale locale) {
    return new JournalSummary(
        entry.getId(),
        content.slug(),
        translated(content.title(), content.titleNl(), locale),
        translated(content.summary(), content.summaryNl(), locale),
        entry.getPublishedAt(),
        ImageResponse.from(covers.get(content.coverId()), locale));
  }

  private String translated(String english, String dutch, Locale locale) {
    return "nl".equals(locale.getLanguage()) && dutch != null && !dutch.isBlank() ? dutch : english;
  }

  public record JournalPage(
      List<JournalSummary> items, int page, int totalPages, long totalElements) {}

  public record JournalSummary(
      long id,
      String slug,
      String title,
      String summary,
      Instant publishedAt,
      ImageResponse cover) {}

  public record JournalDetail(
      long id,
      String slug,
      String title,
      String summary,
      String body,
      Instant publishedAt,
      Instant updatedAt,
      ImageResponse cover) {}
}
