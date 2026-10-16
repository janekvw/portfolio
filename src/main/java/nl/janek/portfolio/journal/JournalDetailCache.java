package nl.janek.portfolio.journal;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
public class JournalDetailCache {
  private final Cache<String, JournalController.JournalDetail> details =
      Caffeine.newBuilder().maximumSize(200).expireAfterWrite(Duration.ofMinutes(10)).build();

  public JournalController.JournalDetail get(
      long revisionId, String language, Supplier<JournalController.JournalDetail> loader) {
    return details.get(revisionId + ":" + language, ignored -> loader.get());
  }

  public void invalidate() {
    details.invalidateAll();
  }
}
