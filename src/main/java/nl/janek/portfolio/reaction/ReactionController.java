package nl.janek.portfolio.reaction;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import nl.janek.portfolio.analytics.ReadStatistics.ContentType;
import nl.janek.portfolio.reaction.ContentReactions.Reaction;
import nl.janek.portfolio.reaction.ContentReactions.Summary;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ReactionController {
  private final ContentReactions reactions;

  public ReactionController(ContentReactions reactions) {
    this.reactions = reactions;
  }

  // The visitor identifier travels in a header, so it stays out of URLs and access logs.
  @GetMapping("/api/reactions/{type}/{id}")
  public ResponseEntity<Summary> summary(
      @PathVariable ContentType type,
      @PathVariable long id,
      @RequestHeader(value = "Reaction-Visitor", required = false) UUID visitor) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(reactions.summary(type, id, visitor));
  }

  @PutMapping(value = "/api/reactions/{type}/{id}/{reaction}", consumes = "application/json")
  public ResponseEntity<Summary> set(
      @PathVariable ContentType type,
      @PathVariable long id,
      @PathVariable Reaction reaction,
      @Valid @RequestBody ReactionRequest body,
      @RequestHeader(value = "Sec-Fetch-Site", required = false) String site) {
    if ("cross-site".equals(site)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(reactions.set(type, id, reaction, body.visitor(), body.active()));
  }

  public record ReactionRequest(@NotNull UUID visitor, boolean active) {}
}
