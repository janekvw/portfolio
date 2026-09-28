package nl.janek.portfolio.project;

import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "projects")
public class ProjectEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String title;

	@Column(nullable = false, columnDefinition = "text")
	private String description;

	@Column(nullable = false, columnDefinition = "text[]")
	private String[] technologies;

	// JPA needs a no-argument constructor to load entities from database rows.
	protected ProjectEntity() {
	}

	public ProjectEntity(String title, String description, List<String> technologies) {
		this.title = title;
		this.description = description;
		this.technologies = technologies.toArray(String[]::new);
	}

	public Long getId() {
		return id;
	}

	public String getTitle() {
		return title;
	}

	public String getDescription() {
		return description;
	}

	public List<String> getTechnologies() {
		return List.of(technologies);
	}
}
