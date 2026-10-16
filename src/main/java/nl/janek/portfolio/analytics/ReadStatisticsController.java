package nl.janek.portfolio.analytics;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import nl.janek.portfolio.analytics.ReadStatistics.ContentType;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ReadStatisticsController {
  private final ReadStatistics statistics;

  public ReadStatisticsController(ReadStatistics statistics) {
    this.statistics = statistics;
  }

  @GetMapping("/api/reads/{type}/{id}")
  public ResponseEntity<Count> total(@PathVariable ContentType type, @PathVariable long id) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(new Count(statistics.total(type, id)));
  }

  @PostMapping(value = "/api/reads/{type}/{id}", consumes = "application/json")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public void record(
      @PathVariable ContentType type,
      @PathVariable long id,
      @Valid @RequestBody ReadRequest body,
      @RequestHeader(value = "Sec-Fetch-Site", required = false) String site,
      Authentication authentication) {
    if ("cross-site".equals(site)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    if (authentication != null
        && authentication.getAuthorities().stream()
            .anyMatch(role -> role.getAuthority().equals("ROLE_ADMIN"))) return;
    try {
      statistics.record(type, id, body.session());
    } catch (RedisConnectionFailureException unavailable) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }
  }

  @GetMapping("/api/admin/statistics")
  public ResponseEntity<ReadStatistics.Report> report(
      @RequestParam(defaultValue = "7") int days, @RequestParam(defaultValue = "0") int page) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(statistics.report(days, page));
  }

  public record ReadRequest(@NotNull UUID session) {}

  public record Count(long total) {}
}
