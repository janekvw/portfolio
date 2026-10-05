package nl.janek.portfolio.journal;

import jakarta.validation.Valid;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import nl.janek.portfolio.media.MediaImage;
import nl.janek.portfolio.media.MediaImageRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/journal")
public class AdminJournalController {
  private final JournalRepository entries;
  private final MediaImageRepository images;

  public AdminJournalController(JournalRepository entries, MediaImageRepository images) {
    this.entries = entries;
    this.images = images;
  }

  @GetMapping
  public EntryPage index(@RequestParam(defaultValue = "0") int page) {
    if (page < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    var result =
        entries.findAll(PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "updatedAt", "id")));
    return new EntryPage(
        result.getContent().stream()
            .map(
                entry ->
                    new EntrySummary(
                        entry.getId(),
                        entry.getTitle(),
                        entry.getSlug(),
                        entry.isPublished(),
                        entry.getUpdatedAt()))
            .toList(),
        page,
        result.getTotalPages());
  }

  @GetMapping("/{id}")
  public JournalEntry show(@PathVariable long id) {
    return find(id);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public JournalEntry create(@Valid @RequestBody JournalEditRequest request) {
    var entry = new JournalEntry();
    entry.update(request, cover(request));
    return entries.saveAndFlush(entry);
  }

  @PutMapping("/{id}")
  public JournalEntry update(
      @PathVariable long id, @Valid @RequestBody JournalEditRequest request) {
    var entry = find(id);
    entry.update(request, cover(request));
    return entries.saveAndFlush(entry);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable long id) {
    entries.delete(find(id));
  }

  private JournalEntry find(long id) {
    return entries
        .findById(id)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  private MediaImage cover(JournalEditRequest request) {
    if (request.coverId() == null) return null;
    return images
        .findById(request.coverId())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image not found"));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, Object> invalidFields(MethodArgumentNotValidException exception) {
    Map<String, String> errors = new LinkedHashMap<>();
    exception
        .getBindingResult()
        .getFieldErrors()
        .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
    return Map.of("errors", errors);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> duplicateSlug() {
    return Map.of("message", "Choose a unique journal URL.");
  }

  public record EntryPage(List<EntrySummary> items, int page, int totalPages) {}

  public record EntrySummary(
      long id, String title, String slug, boolean published, Instant updatedAt) {}
}
