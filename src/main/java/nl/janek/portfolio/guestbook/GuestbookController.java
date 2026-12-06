package nl.janek.portfolio.guestbook;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import nl.janek.portfolio.contact.ContactCaptcha;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/guestbook")
public class GuestbookController {
  private final Guestbook guestbook;
  private final ContactCaptcha captcha;
  private final GuestbookLiveUpdates live;

  public GuestbookController(
      Guestbook guestbook, ContactCaptcha captcha, GuestbookLiveUpdates live) {
    this.guestbook = guestbook;
    this.captcha = captcha;
    this.live = live;
  }

  @GetMapping
  public ResponseEntity<EntryPage> index(@RequestParam(defaultValue = "0") int page) {
    if (page < 0 || page > 10000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    var result = guestbook.published(page);
    var items =
        result.getContent().stream()
            .map(
                entry -> new PublicEntry(entry.getName(), entry.getMessage(), entry.getCreatedAt()))
            .toList();
    // New entries appear after their check, so the list is not cached.
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(new EntryPage(items, page, result.getTotalPages()));
  }

  /**
   * Keeps a connection open and sends a "changed" event when the public list changes. The servlet
   * thread is released right away; Spring writes the events later from another thread.
   */
  @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public ResponseEntity<SseEmitter> stream() {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        // Asks a buffering reverse proxy such as Nginx to pass events through immediately.
        .header("X-Accel-Buffering", "no")
        .body(live.open());
  }

  /**
   * Accepts an entry for checking. 202 Accepted says the work is not finished yet: the entry
   * appears once the background check passes, usually within seconds.
   */
  @PostMapping
  @ResponseStatus(HttpStatus.ACCEPTED)
  public Map<String, String> submit(@Valid @RequestBody EntryRequest request) {
    // A filled-in hidden field means a bot; it gets the normal answer but nothing is stored.
    if (request.website() == null || request.website().isBlank()) {
      if (!captcha.verify(request.captchaToken()))
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "captcha");
      guestbook.submit(request.name(), request.message());
    }
    return Map.of("status", "PENDING");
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

  @ExceptionHandler(HttpMessageNotReadableException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, Object> unreadable() {
    return Map.of("errors", Map.of());
  }

  public record EntryRequest(
      @NotBlank(message = "{guestbook.name.required}")
          @Size(max = 60, message = "{guestbook.name.size}")
          String name,
      @NotBlank(message = "{guestbook.message.required}")
          @Size(min = 2, max = 500, message = "{guestbook.message.size}")
          String message,
      @Size(max = 200) String website,
      @NotBlank(message = "{contact.captcha.required}")
          @Size(max = 2048, message = "{contact.captcha.size}")
          String captchaToken) {
    public EntryRequest {
      name = name == null ? null : name.strip();
      message = message == null ? null : message.strip();
    }
  }

  public record PublicEntry(String name, String message, Instant createdAt) {}

  public record EntryPage(List<PublicEntry> items, int page, int totalPages) {}
}
