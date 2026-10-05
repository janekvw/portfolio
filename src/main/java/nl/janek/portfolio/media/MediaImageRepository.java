package nl.janek.portfolio.media;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MediaImageRepository extends JpaRepository<MediaImage, UUID> {}
