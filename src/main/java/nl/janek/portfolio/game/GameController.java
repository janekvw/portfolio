package nl.janek.portfolio.game;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import nl.janek.portfolio.game.Highscores.Run;
import nl.janek.portfolio.game.Highscores.Score;
import nl.janek.portfolio.ratelimit.RedisRateLimit;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/game")
public class GameController {
  static final int RUNS_PER_ADDRESS = 60;
  static final int SCORES_PER_ADDRESS = 20;
  private static final Duration WINDOW = Duration.ofMinutes(1);
  private final Highscores highscores;
  private final RedisRateLimit limits;

  public GameController(Highscores highscores, RedisRateLimit limits) {
    this.highscores = highscores;
    this.limits = limits;
  }

  @GetMapping("/scores")
  public ResponseEntity<List<Score>> scores() {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(highscores.best());
  }

  /** Starts a run: the browser builds its course from the seed. */
  @PostMapping("/runs")
  @ResponseStatus(HttpStatus.CREATED)
  public Run start(
      @RequestHeader(value = "Sec-Fetch-Site", required = false) String site,
      HttpServletRequest request) {
    check(site, request, "portfolio:game:limit:runs:", RUNS_PER_ADDRESS);
    return highscores.start();
  }

  /** The browser sends what the player did; the answer is the score the server computed. */
  @PostMapping(path = "/scores", consumes = "application/json")
  @ResponseStatus(HttpStatus.CREATED)
  public Saved finish(
      @Valid @RequestBody FinishedRun body,
      @RequestHeader(value = "Sec-Fetch-Site", required = false) String site,
      HttpServletRequest request) {
    check(site, request, "portfolio:game:limit:scores:", SCORES_PER_ADDRESS);
    var outcome = highscores.finish(body.run(), body.name(), body.toggles());
    if (outcome.problem() != null)
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
    return new Saved(outcome.score(), outcome.rank(), highscores.best());
  }

  private void check(String site, HttpServletRequest request, String prefix, int limit) {
    if ("cross-site".equals(site)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    if (limits.retryAfter(prefix, request.getRemoteAddr(), limit, WINDOW) > 0)
      throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
  }

  public record FinishedRun(
      @NotNull UUID run,
      @NotNull @Pattern(regexp = "[\\p{L}\\p{N}][\\p{L}\\p{N} ._-]{0,11}") String name,
      @NotNull @Size(max = 20_000) List<@NotNull Integer> toggles) {
    public FinishedRun {
      name = name == null ? null : name.strip();
    }
  }

  public record Saved(int score, int rank, List<Score> scores) {}
}
