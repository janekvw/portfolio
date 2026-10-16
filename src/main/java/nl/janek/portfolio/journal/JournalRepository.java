package nl.janek.portfolio.journal;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface JournalRepository extends JpaRepository<JournalEntry, Long> {
  @Override
  @EntityGraph(attributePaths = "cover")
  List<JournalEntry> findAllById(Iterable<Long> ids);

  @Override
  @EntityGraph(attributePaths = "cover")
  Page<JournalEntry> findAll(Pageable pageable);

  @EntityGraph(attributePaths = "cover")
  Page<JournalEntry> findByPublishedTrue(Pageable pageable);

  @EntityGraph(attributePaths = "cover")
  @Query("select e from JournalEntry e where e.liveSlug = :slug and e.published = true")
  Optional<JournalEntry> findBySlugAndPublishedTrue(String slug);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select e from JournalEntry e where e.id = :id")
  Optional<JournalEntry> findForUpdate(long id);

  @Query("select e.id from JournalEntry e where e.scheduledAt <= :now order by e.scheduledAt, e.id")
  List<Long> findDueIds(Instant now, Pageable pageable);
}
