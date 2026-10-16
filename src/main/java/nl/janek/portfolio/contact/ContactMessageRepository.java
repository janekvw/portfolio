package nl.janek.portfolio.contact;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ContactMessageRepository extends JpaRepository<ContactMessage, Long> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select message from ContactMessage message where message.id = :id")
  Optional<ContactMessage> findForDelivery(long id);
}
