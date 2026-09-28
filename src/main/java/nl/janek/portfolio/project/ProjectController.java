package nl.janek.portfolio.project;

import java.util.List;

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
	public List<Project> index() {
		return projects.findAll(Sort.by("id")).stream()
				.map(this::toResponse)
				.toList();
	}

	@GetMapping("/api/projects/{id}")
	public Project show(@PathVariable("id") long id) {
		ProjectEntity project = projects.findById(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found"));
		return toResponse(project);
	}

	private Project toResponse(ProjectEntity project) {
		return new Project(project.getId(), project.getTitle(),
				project.getDescription(), project.getTechnologies(),
				project.getChallenge(), project.getApproach(), project.getOutcome());
	}

}
