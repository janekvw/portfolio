package nl.janek.portfolio.project;

import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import nl.janek.portfolio.media.MediaImage;
import nl.janek.portfolio.media.MediaImageRepository;
import nl.janek.portfolio.seo.PublicContentChanged;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/projects")
public class AdminProjectController {
  private final ProjectRepository projects;
  private final MediaImageRepository images;
  private final ApplicationEventPublisher events;

  public AdminProjectController(
      ProjectRepository projects, MediaImageRepository images, ApplicationEventPublisher events) {
    this.projects = projects;
    this.images = images;
    this.events = events;
  }

  @GetMapping
  public List<ProjectEntity> index() {
    return projects.findAll(Sort.by("id"));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public ProjectEntity create(@Valid @RequestBody ProjectEditRequest request) {
    var project = new ProjectEntity(request.title(), request.description(), request.technologies());
    project.update(request);
    project.setImages(resolveImages(request));
    var saved = projects.saveAndFlush(project);
    events.publishEvent(new PublicContentChanged());
    return saved;
  }

  @PutMapping("/{id}")
  public ProjectEntity update(
      @PathVariable long id, @Valid @RequestBody ProjectEditRequest request) {
    var project = find(id);
    project.update(request);
    project.setImages(resolveImages(request));
    var saved = projects.saveAndFlush(project);
    events.publishEvent(new PublicContentChanged());
    return saved;
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable long id) {
    projects.delete(find(id));
    events.publishEvent(new PublicContentChanged());
  }

  private ProjectEntity find(long id) {
    return projects
        .findById(id)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found"));
  }

  private List<MediaImage> resolveImages(ProjectEditRequest request) {
    if (request.imageIds() == null) return List.of();
    if (request.imageIds().stream().distinct().count() != request.imageIds().size())
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select each image once.");
    var selected =
        request.imageIds().stream()
            .map(
                id ->
                    images
                        .findById(id)
                        .orElseThrow(
                            () ->
                                new ResponseStatusException(
                                    HttpStatus.BAD_REQUEST, "Image not found")))
            .toList();
    if (selected.stream().anyMatch(image -> !image.isReady()))
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Wait for image processing to finish.");
    return selected;
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, Object> invalidFields(MethodArgumentNotValidException exception) {
    Map<String, String> errors = new LinkedHashMap<>();
    exception
        .getBindingResult()
        .getFieldErrors()
        .forEach(error -> errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
    return Map.of("errors", errors);
  }
}
