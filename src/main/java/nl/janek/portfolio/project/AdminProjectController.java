package nl.janek.portfolio.project;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/projects")
public class AdminProjectController {
    private final ProjectRepository projects;

    public AdminProjectController(ProjectRepository projects) { this.projects = projects; }

    @GetMapping
    public List<ProjectEntity> index() { return projects.findAll(Sort.by("id")); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectEntity create(@Valid @RequestBody ProjectEditRequest request) {
        var project = new ProjectEntity(request.title(), request.description(), request.technologies());
        project.update(request);
        return projects.saveAndFlush(project);
    }

    @PutMapping("/{id}")
    public ProjectEntity update(@PathVariable long id, @Valid @RequestBody ProjectEditRequest request) {
        var project = find(id);
        project.update(request);
        return projects.saveAndFlush(project);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) { projects.delete(find(id)); }

    private ProjectEntity find(long id) {
        return projects.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, Object> invalidFields(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return Map.of("errors", errors);
    }
}
