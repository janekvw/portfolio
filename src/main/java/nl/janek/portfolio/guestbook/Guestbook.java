package nl.janek.portfolio.guestbook;

import nl.janek.portfolio.guestbook.GuestbookEntry.Status;
import nl.janek.portfolio.jobs.JobQueue;
import nl.janek.portfolio.jobs.JobType;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Guestbook {
  static final int PAGE_SIZE = 10;
  private static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "createdAt", "id");
  private final GuestbookRepository entries;
  private final JobQueue jobs;
  private final ApplicationEventPublisher events;

  public Guestbook(GuestbookRepository entries, JobQueue jobs, ApplicationEventPublisher events) {
    this.entries = entries;
    this.jobs = jobs;
    this.events = events;
  }

  /**
   * Stores a pending entry and records its spam check in the same transaction: either both are
   * committed or neither is, so a saved entry can never wait forever for a check that was lost.
   */
  @Transactional
  public GuestbookEntry submit(String name, String message) {
    var entry = entries.saveAndFlush(new GuestbookEntry(name, message));
    jobs.enqueue(JobType.GUESTBOOK_CHECK, entry.getId().toString());
    return entry;
  }

  @Transactional(readOnly = true)
  public Page<GuestbookEntry> published(int page) {
    return entries.findByStatus(Status.PUBLISHED, PageRequest.of(page, PAGE_SIZE, NEWEST));
  }

  @Transactional(readOnly = true)
  public Page<GuestbookEntry> forAdmin(Status status, int page) {
    var request = PageRequest.of(page, 20, NEWEST);
    return status == null ? entries.findAll(request) : entries.findByStatus(status, request);
  }

  /**
   * Applies the owner's decision only to the version they were looking at. If the spam check or
   * another admin tab changed the entry since, the request fails with 409 Conflict and the admin
   * reloads it, rather than overwriting a change they have not seen.
   */
  @Transactional
  public GuestbookEntry moderate(long id, Status status, long version) {
    var entry = current(id, version);
    boolean wasPublic = entry.getStatus() == Status.PUBLISHED;
    try {
      entry.moderate(status);
    } catch (IllegalStateException pending) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "pending");
    }
    var saved = entries.saveAndFlush(entry);
    if (wasPublic || status == Status.PUBLISHED) events.publishEvent(new GuestbookChanged(id));
    return saved;
  }

  @Transactional
  public void delete(long id, long version) {
    var entry = current(id, version);
    entries.delete(entry);
    entries.flush();
    if (entry.getStatus() == Status.PUBLISHED) events.publishEvent(new GuestbookChanged(id));
  }

  private GuestbookEntry current(long id, long version) {
    var entry =
        entries.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    // Comparing first gives a clear error; @Version still guards the gap until the update.
    if (entry.getVersion() != version)
      throw new ResponseStatusException(HttpStatus.CONFLICT, "stale_entry");
    return entry;
  }
}
