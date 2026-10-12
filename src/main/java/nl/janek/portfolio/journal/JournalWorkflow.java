package nl.janek.portfolio.journal;

import java.time.Instant;
import nl.janek.portfolio.media.MediaImage;
import nl.janek.portfolio.media.MediaImageRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JournalWorkflow {
  private final JournalRepository entries;
  private final JournalRevisionRepository revisions;
  private final MediaImageRepository images;

  public JournalWorkflow(
      JournalRepository entries, JournalRevisionRepository revisions, MediaImageRepository images) {
    this.entries = entries;
    this.revisions = revisions;
    this.images = images;
  }

  @Transactional
  public JournalEntry save(Long id, JournalEditRequest request, String author) {
    if (request.published() && request.publishAt() != null)
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Choose publishing now or scheduling.");
    if (request.publishAt() != null && !request.publishAt().isAfter(Instant.now()))
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Choose a future publication time.");
    var entry = id == null ? new JournalEntry() : locked(id, request.version());
    entry.update(request, cover(request));
    entries.saveAndFlush(entry);
    var revision = snapshot(entry, author, request.published() ? "published" : "saved");
    if (request.published()) entry.publish(revision, Instant.now());
    else if (request.publishAt() != null) entry.schedule(revision, request.publishAt());
    return entries.saveAndFlush(entry);
  }

  @Transactional
  public JournalEntry restore(long id, long revisionId, Long version, String author) {
    var entry = locked(id, version);
    var revision = revision(id, revisionId);
    entry.update(revision.content(), cover(revision.content()));
    entries.saveAndFlush(entry);
    snapshot(entry, author, "restored");
    return entry;
  }

  @Transactional
  public JournalEntry changeVisibility(long id, Long version, boolean unpublish) {
    var entry = locked(id, version);
    if (unpublish) entry.unpublish();
    else entry.cancelSchedule();
    return entries.saveAndFlush(entry);
  }

  @Transactional
  public void delete(long id, Long version) {
    entries.delete(locked(id, version));
  }

  @Transactional
  public void publishDue(Instant now) {
    for (long id : entries.findDueIds(now, PageRequest.of(0, 20))) {
      var entry = entries.findForUpdate(id).orElse(null);
      if (entry == null || entry.getScheduledAt() == null || entry.getScheduledAt().isAfter(now))
        continue;
      var revision = revision(id, entry.getScheduledRevisionId());
      // A slug conflict leaves the schedule intact for a later retry and lets other entries
      // proceed.
      var collision = entries.findBySlugAndPublishedTrue(revision.content().slug());
      if (collision.isPresent() && !collision.get().getId().equals(id)) continue;
      entry.publish(revision, now);
      entries.saveAndFlush(entry);
    }
  }

  public JournalRevision revision(long id, long revisionId) {
    return revisions
        .findByIdAndEntryId(revisionId, id)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  private JournalEntry locked(long id, Long version) {
    var entry =
        entries
            .findForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (version == null)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The current version is required.");
    if (entry.getVersion() != version)
      throw new ResponseStatusException(HttpStatus.CONFLICT, "stale_revision");
    return entry;
  }

  private JournalRevision snapshot(JournalEntry entry, String author, String kind) {
    return revisions.saveAndFlush(
        new JournalRevision(
            entry.getId(),
            Math.toIntExact(revisions.countByEntryId(entry.getId()) + 1),
            entry.snapshot(),
            author,
            kind));
  }

  private MediaImage cover(JournalEditRequest request) {
    if (request.coverId() == null) return null;
    return images
        .findById(request.coverId())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image not found"));
  }
}
