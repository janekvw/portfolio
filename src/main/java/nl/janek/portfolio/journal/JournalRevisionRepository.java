package nl.janek.portfolio.journal;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalRevisionRepository extends JpaRepository<JournalRevision, Long> {
  Page<JournalRevision> findByEntryId(long entryId, Pageable pageable);

  Optional<JournalRevision> findByIdAndEntryId(long id, long entryId);

  long countByEntryId(long entryId);
}
