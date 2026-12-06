package nl.janek.portfolio.search;

import java.util.Locale;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class SiteSearchController {
  private final SiteSearch search;

  public SiteSearchController(SiteSearch search) {
    this.search = search;
  }

  // The same length limit as the journal search; the language follows Accept-Language.
  @GetMapping("/api/search")
  public ResponseEntity<SiteSearch.Results> search(
      @RequestParam(defaultValue = "") String q, Locale locale) {
    if (q.isBlank() || q.length() > 120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(search.find(q.strip(), locale));
  }
}
