package nl.janek.portfolio.canvas;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import nl.janek.portfolio.canvas.PixelCanvas.Placement;
import nl.janek.portfolio.ratelimit.RedisRateLimit;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/canvas")
public class CanvasController {
  // Clearing browser storage gives a visitor a new identifier and skips the wait, so an address
  // is bounded too. The limit leaves room for several people behind one connection.
  static final int PER_ADDRESS = 20;
  static final Duration WINDOW = Duration.ofMinutes(1);
  private final PixelCanvas canvas;
  private final CanvasLive live;
  private final RedisRateLimit limits;

  public CanvasController(PixelCanvas canvas, CanvasLive live, RedisRateLimit limits) {
    this.canvas = canvas;
    this.live = live;
    this.limits = limits;
  }

  // The visitor identifier travels in a header, so it stays out of URLs and access logs.
  @GetMapping
  public ResponseEntity<Canvas> canvas(
      @RequestHeader(value = "Canvas-Visitor", required = false) UUID visitor) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            new Canvas(
                PixelCanvas.SIZE,
                canvas.cells(),
                visitor == null ? 0 : canvas.waitSeconds(visitor)));
  }

  /** The drawing as a film. A step is one number, cell * 16 + color, to keep the answer small. */
  @GetMapping("/history")
  public ResponseEntity<Replay> history(HttpServletRequest request) {
    long blocked =
        limits.retryAfter(
            "portfolio:canvas:history:", request.getRemoteAddr(), PER_ADDRESS, WINDOW);
    if (blocked > 0)
      return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
          .header("Retry-After", Long.toString(blocked))
          .build();
    var history = canvas.history();
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            new Replay(
                history.start(),
                history.steps().stream()
                    .map(
                        step ->
                            (step.y() * PixelCanvas.SIZE + step.x()) * PixelCanvas.COLORS
                                + step.color())
                    .toList()));
  }

  /** 201 with the stored pixel's id, or 429 with the seconds left to wait. */
  @PostMapping(path = "/pixels", consumes = "application/json")
  public ResponseEntity<Placement> place(
      @Valid @RequestBody PixelRequest body,
      @RequestHeader(value = "Sec-Fetch-Site", required = false) String site,
      HttpServletRequest request) {
    if ("cross-site".equals(site)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    long blocked =
        limits.retryAfter("portfolio:canvas:limit:", request.getRemoteAddr(), PER_ADDRESS, WINDOW);
    if (blocked > 0) return tooSoon(new Placement(null, blocked));
    var placement = canvas.place(body.visitor(), body.x(), body.y(), body.color());
    if (placement.id() == null) return tooSoon(placement);
    return ResponseEntity.status(HttpStatus.CREATED)
        .cacheControl(CacheControl.noStore())
        .body(placement);
  }

  /** Sends "pixel" for every placed pixel and "redraw" when moderation changed the picture. */
  @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public ResponseEntity<SseEmitter> stream() {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        // Asks a buffering reverse proxy such as Nginx to pass events through immediately.
        .header("X-Accel-Buffering", "no")
        .body(live.open());
  }

  private static ResponseEntity<Placement> tooSoon(Placement placement) {
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header("Retry-After", Long.toString(placement.waitSeconds()))
        .body(placement);
  }

  public record Canvas(int size, String cells, long waitSeconds) {}

  public record Replay(String start, List<Integer> steps) {}

  // Boxed numbers: a missing field is then an error instead of silently becoming 0.
  public record PixelRequest(
      @NotNull UUID visitor,
      @NotNull @Min(0) @Max(PixelCanvas.SIZE - 1) Integer x,
      @NotNull @Min(0) @Max(PixelCanvas.SIZE - 1) Integer y,
      @NotNull @Min(0) @Max(PixelCanvas.COLORS - 1) Integer color) {}
}
