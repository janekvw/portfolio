package nl.janek.portfolio.media;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface MediaImageRepository extends JpaRepository<MediaImage, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select i from MediaImage i where i.id = :id")
  Optional<MediaImage> findForUpdate(UUID id);
}
