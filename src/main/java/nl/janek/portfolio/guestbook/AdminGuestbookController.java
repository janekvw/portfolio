package nl.janek.portfolio.guestbook;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import nl.janek.portfolio.guestbook.GuestbookEntry.Status;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Moderation for the owner; /api/admin/** requires the admin role (see AdminSecurity). */
@RestController
@RequestMapping("/api/admin/guestbook")
public class AdminGuestbookController {
  private final Guestbook guestbook;

  public AdminGuestbookController(Guestbook guestbook) {
    this.guestbook = guestbook;
  }

  @GetMapping
  public ResponseEntity<AdminPage> index(
      @RequestParam(required = false) Status status, @RequestParam(defaultValue = "0") int page) {
    if (page < 0 || page > 10000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    var result = guestbook.forAdmin(status, page);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            new AdminPage(
                result.getContent().stream().map(AdminEntry::from).toList(),
                page,
                result.getTotalPages()));
  }

  @PutMapping("/{id}")
  public AdminEntry moderate(@PathVariable long id, @Valid @RequestBody Moderation request) {
    if (request.status() == Status.PENDING)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    return AdminEntry.from(guestbook.moderate(id, request.status(), request.version()));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable long id, @RequestParam long version) {
    guestbook.delete(id, version);
  }

  @ExceptionHandler(ResponseStatusException.class)
  public ResponseEntity<Map<String, String>> failed(ResponseStatusException exception) {
    return ResponseEntity.status(exception.getStatusCode())
        .body(
            Map.of(
                "code", exception.getReason() == null ? "request_failed" : exception.getReason()));
  }

  // @Version caught a change between our version check and the update.
  @ExceptionHandler(OptimisticLockingFailureException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> stale() {
    return Map.of("code", "stale_entry");
  }

  public record Moderation(@NotNull Status status, long version) {}

  public record AdminEntry(
      long id,
      String name,
      String message,
      Status status,
      String checkReason,
      Instant createdAt,
      Instant moderatedAt,
      long version) {
    static AdminEntry from(GuestbookEntry entry) {
      return new AdminEntry(
          entry.getId(),
          entry.getName(),
          entry.getMessage(),
          entry.getStatus(),
          entry.getCheckReason(),
          entry.getCreatedAt(),
          entry.getModeratedAt(),
          entry.getVersion());
    }
  }

  public record AdminPage(List<AdminEntry> items, int page, int totalPages) {}
}
