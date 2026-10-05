package nl.janek.portfolio.project;

import java.util.List;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
public class DevelopmentProjectSeeder implements CommandLineRunner {

  private final ProjectRepository projects;

  public DevelopmentProjectSeeder(ProjectRepository projects) {
    this.projects = projects;
  }

  @Override
  public void run(String... args) {
    // Seed only an empty table; preserve existing content and edits on restart.
    if (projects.count() == 0) {
      projects.save(
          new ProjectEntity(
              "Personal website",
              "A personal website built with Java, Spring Boot, and Vue.",
              List.of("Java", "Spring Boot", "Vue", "PostgreSQL")));
    }
  }
}
