package nl.janek.portfolio.journal;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalRepository extends JpaRepository<JournalEntry, Long> {
  @Override
  @EntityGraph(attributePaths = "cover")
  Page<JournalEntry> findAll(Pageable pageable);

  @EntityGraph(attributePaths = "cover")
  Page<JournalEntry> findByPublishedTrue(Pageable pageable);

  @EntityGraph(attributePaths = "cover")
  Optional<JournalEntry> findBySlugAndPublishedTrue(String slug);
}
