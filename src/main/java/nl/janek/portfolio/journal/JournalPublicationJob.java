package nl.janek.portfolio.journal;

import nl.janek.portfolio.jobs.JobHandler;
import nl.janek.portfolio.jobs.JobType;
import nl.janek.portfolio.seo.PublicContentChanged;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class JournalPublicationJob implements JobHandler {
  private final JournalRepository entries;
  private final JournalRevisionRepository revisions;
  private final JournalSearch search;
  private final JournalDetailCache cache;
  private final ApplicationEventPublisher events;

  public JournalPublicationJob(
      JournalRepository entries,
      JournalRevisionRepository revisions,
      JournalSearch search,
      JournalDetailCache cache,
      ApplicationEventPublisher events) {
    this.entries = entries;
    this.revisions = revisions;
    this.search = search;
    this.cache = cache;
    this.events = events;
  }

  @Override
  public JobType type() {
    return JobType.JOURNAL_PUBLICATION;
  }

  @Override
  public void execute(String target) {
    long id = Long.parseLong(target);
    // Read the latest committed live state, never a stale job payload or private draft.
    var entry = entries.findForUpdate(id).orElse(null);
    if (entry == null || !entry.isPublished() || entry.getPublishedRevisionId() == null)
      search.remove(id);
    else {
      var revision = revisions.findById(entry.getPublishedRevisionId()).orElseThrow();
      search.index(id, revision.getId(), revision.content());
    }
    // The sitemap lists published entries; it refreshes once this transaction has committed.
    events.publishEvent(new PublicContentChanged());
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            cache.invalidate();
          }
        });
  }
}
