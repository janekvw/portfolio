package nl.janek.portfolio.guestbook;

import java.time.Duration;
import java.time.Instant;
import nl.janek.portfolio.guestbook.GuestbookEntry.Status;
import nl.janek.portfolio.jobs.JobHandler;
import nl.janek.portfolio.jobs.JobType;
import org.springframework.stereotype.Component;

/**
 * Runs the spam check after the visitor's request has returned. A worker may retry it, so it only
 * acts on an entry that is still pending: running it twice gives the same result as once.
 */
@Component
public class GuestbookCheckJob implements JobHandler {
  private static final Duration REPEAT_WINDOW = Duration.ofDays(7);
  private final GuestbookRepository entries;

  public GuestbookCheckJob(GuestbookRepository entries) {
    this.entries = entries;
  }

  @Override
  public JobType type() {
    return JobType.GUESTBOOK_CHECK;
  }

  @Override
  public void execute(String target) {
    var entry = entries.findForCheck(Long.parseLong(target)).orElse(null);
    if (entry == null || entry.getStatus() != Status.PENDING) return;
    String reason = GuestbookSpamCheck.reason(entry.getName(), entry.getMessage());
    if (reason == null
        && entries.repeated(
            entry.getId(), entry.getMessage(), Instant.now().minus(REPEAT_WINDOW))) {
      reason = "repeated";
    }
    entry.checked(reason);
    entries.saveAndFlush(entry);
  }
}
