package nl.janek.portfolio.journal;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import nl.janek.portfolio.media.ImageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/journal")
public class JournalController {
  private final JournalRepository entries;

  public JournalController(JournalRepository entries) {
    this.entries = entries;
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
    return new JournalPage(
        result.getContent().stream().map(entry -> summary(entry, locale)).toList(),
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
    return new JournalDetail(
        entry.getId(),
        entry.getSlug(),
        translated(entry.getTitle(), entry.getTitleNl(), locale),
        translated(entry.getSummary(), entry.getSummaryNl(), locale),
        translated(entry.getBody(), entry.getBodyNl(), locale),
        entry.getPublishedAt(),
        entry.getUpdatedAt(),
        ImageResponse.from(entry.getCover(), locale));
  }

  private JournalSummary summary(JournalEntry entry, Locale locale) {
    return new JournalSummary(
        entry.getId(),
        entry.getSlug(),
        translated(entry.getTitle(), entry.getTitleNl(), locale),
        translated(entry.getSummary(), entry.getSummaryNl(), locale),
        entry.getPublishedAt(),
        ImageResponse.from(entry.getCover(), locale));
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
