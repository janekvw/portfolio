package nl.janek.portfolio.howl;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import java.util.UUID;
import nl.janek.portfolio.howl.PackHowls.Howl;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/howls")
public class HowlController {
  private final PackHowls howls;

  public HowlController(PackHowls howls) {
    this.howls = howls;
  }

  @GetMapping
  public ResponseEntity<Map<String, Long>> total() {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(Map.of("total", howls.total()));
  }

  /** One howl; HowlRateLimitFilter has already counted it against the visitor's address. */
  @PostMapping(consumes = "application/json")
  public ResponseEntity<Howl> howl(
      @Valid @RequestBody HowlRequest body,
      @RequestHeader(value = "Sec-Fetch-Site", required = false) String site) {
    if ("cross-site".equals(site)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(howls.howl(body.id()));
  }

  /** Sends a "howl" event with the new total whenever any visitor makes the wolf howl. */
  @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public ResponseEntity<SseEmitter> stream() {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .header("X-Accel-Buffering", "no")
        .body(howls.open());
  }

  public record HowlRequest(@NotNull UUID id) {}
}
