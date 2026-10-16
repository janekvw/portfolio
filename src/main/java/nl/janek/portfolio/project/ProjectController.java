package nl.janek.portfolio.project;

import java.util.List;
import java.util.Locale;
import nl.janek.portfolio.media.ImageResponse;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ProjectController {

  private final ProjectRepository projects;

  public ProjectController(ProjectRepository projects) {
    this.projects = projects;
  }

  @GetMapping("/api/projects")
  public List<Project> index(Locale locale) {
    return projects.findAll(Sort.by("id")).stream()
        .map(project -> toResponse(project, locale))
        .toList();
  }

  @GetMapping("/api/projects/{id}")
  public Project show(@PathVariable("id") long id, Locale locale) {
    ProjectEntity project =
        projects
            .findById(id)
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found"));
    return toResponse(project, locale);
  }

  private Project toResponse(ProjectEntity project, Locale locale) {
    boolean dutch = "nl".equals(locale.getLanguage());
    return new Project(
        project.getId(),
        translated(dutch, project.getTitleNl(), project.getTitle()),
        translated(dutch, project.getDescriptionNl(), project.getDescription()),
        project.getTechnologies(),
        translated(dutch, project.getChallengeNl(), project.getChallenge()),
        translated(dutch, project.getApproachNl(), project.getApproach()),
        translated(dutch, project.getOutcomeNl(), project.getOutcome()),
        project.getImages().stream()
            .filter(nl.janek.portfolio.media.MediaImage::isReady)
            .map(image -> ImageResponse.from(image, locale))
            .toList());
  }

  private String translated(boolean dutch, String translation, String fallback) {
    return dutch && translation != null && !translation.isBlank() ? translation : fallback;
  }
}
