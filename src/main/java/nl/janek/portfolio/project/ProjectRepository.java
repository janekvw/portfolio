package nl.janek.portfolio.project;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectRepository extends JpaRepository<ProjectEntity, Long> {
  @Override
  @EntityGraph(attributePaths = "images")
  List<ProjectEntity> findAll(Sort sort);

  @Override
  @EntityGraph(attributePaths = "images")
  Optional<ProjectEntity> findById(Long id);
}
