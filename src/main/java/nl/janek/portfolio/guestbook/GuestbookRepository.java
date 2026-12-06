package nl.janek.portfolio.guestbook;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import nl.janek.portfolio.guestbook.GuestbookEntry.Status;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface GuestbookRepository extends JpaRepository<GuestbookEntry, Long> {
  Page<GuestbookEntry> findByStatus(Status status, Pageable pageable);

  // The spam check locks the row, so a retried job cannot check the same entry twice at once.
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select entry from GuestbookEntry entry where entry.id = :id")
  Optional<GuestbookEntry> findForCheck(long id);

  // Only earlier entries count, so the first of two identical messages is not flagged.
  @Query(
      """
      select count(entry) > 0 from GuestbookEntry entry
      where entry.id < :id and lower(entry.message) = lower(:message) and entry.createdAt > :since
      """)
  boolean repeated(long id, String message, Instant since);
}
