package nl.janek.portfolio.journal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.security.Principal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/journal")
public class AdminJournalController {
  private final JournalRepository entries;
  private final JournalWorkflow workflow;
  private final JournalRevisionRepository revisions;

  public AdminJournalController(
      JournalRepository entries, JournalWorkflow workflow, JournalRevisionRepository revisions) {
    this.entries = entries;
    this.workflow = workflow;
    this.revisions = revisions;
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
                        entry.getUpdatedAt(),
                        entry.getVersion(),
                        entry.getScheduledAt(),
                        entry.getPublishedRevisionId()))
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
  public JournalEntry create(@Valid @RequestBody JournalEditRequest request, Principal principal) {
    return workflow.save(null, request, principal.getName());
  }

  @PutMapping("/{id}")
  public JournalEntry update(
      @PathVariable long id, @Valid @RequestBody JournalEditRequest request, Principal principal) {
    return workflow.save(id, request, principal.getName());
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable long id, @RequestParam Long version) {
    workflow.delete(id, version);
  }

  @PostMapping("/{id}/unpublish")
  public JournalEntry unpublish(@PathVariable long id, @Valid @RequestBody VersionRequest request) {
    return workflow.changeVisibility(id, request.version(), true);
  }

  @PostMapping("/{id}/cancel-schedule")
  public JournalEntry cancelSchedule(
      @PathVariable long id, @Valid @RequestBody VersionRequest request) {
    return workflow.changeVisibility(id, request.version(), false);
  }

  @GetMapping("/{id}/revisions")
  public RevisionPage history(@PathVariable long id, @RequestParam(defaultValue = "0") int page) {
    find(id);
    if (page < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    var result =
        revisions.findByEntryId(
            id, PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "number")));
    return new RevisionPage(
        result.getContent().stream()
            .map(
                revision ->
                    new RevisionSummary(
                        revision.getId(),
                        revision.getNumber(),
                        revision.getAuthor(),
                        revision.getKind(),
                        revision.getCreatedAt()))
            .toList(),
        page,
        result.getTotalPages());
  }

  @GetMapping("/{id}/revisions/{revisionId}")
  public RevisionDetail revision(@PathVariable long id, @PathVariable long revisionId) {
    var revision = workflow.revision(id, revisionId);
    return new RevisionDetail(revision.getId(), revision.getNumber(), revision.content());
  }

  @PostMapping("/{id}/restore/{revisionId}")
  public JournalEntry restore(
      @PathVariable long id,
      @PathVariable long revisionId,
      @Valid @RequestBody VersionRequest request,
      Principal principal) {
    return workflow.restore(id, revisionId, request.version(), principal.getName());
  }

  private JournalEntry find(long id) {
    return entries
        .findById(id)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  public record VersionRequest(@NotNull Long version) {}

  public record RevisionSummary(
      long id, int number, String author, String kind, Instant createdAt) {}

  public record RevisionPage(List<RevisionSummary> items, int page, int totalPages) {}

  public record RevisionDetail(long id, int number, JournalEditRequest content) {}

  @ExceptionHandler(ResponseStatusException.class)
  public org.springframework.http.ResponseEntity<Map<String, String>> statusError(
      ResponseStatusException exception) {
    return org.springframework.http.ResponseEntity.status(exception.getStatusCode())
        .body(
            Map.of(
                "code", exception.getReason() == null ? "request_failed" : exception.getReason()));
  }

  @ExceptionHandler(OptimisticLockingFailureException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> stale() {
    return Map.of("code", "stale_revision");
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
    return Map.of("code", "duplicate_slug");
  }

  public record EntryPage(List<EntrySummary> items, int page, int totalPages) {}

  public record EntrySummary(
      long id,
      String title,
      String slug,
      boolean published,
      Instant updatedAt,
      long version,
      Instant scheduledAt,
      Long publishedRevisionId) {}
}
