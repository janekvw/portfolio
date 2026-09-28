package nl.janek.portfolio.project;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@WebMvcTest(ProjectController.class)
class ProjectControllerTests {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ProjectRepository projects;

	@Test
	void returnsProjectsAsJson() throws Exception {
		ProjectEntity project = mock(ProjectEntity.class);
		when(project.getId()).thenReturn(42L);
		when(project.getTitle()).thenReturn("A database project");
		when(project.getDescription()).thenReturn("Loaded from the repository.");
		when(project.getTechnologies()).thenReturn(List.of("Java"));
		when(projects.findAll(Sort.by("id"))).thenReturn(List.of(project));
		mockMvc.perform(get("/api/projects"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$").isArray())
				.andExpect(jsonPath("$[0].id").value(42))
				.andExpect(jsonPath("$[0].title").value("A database project"))
				.andExpect(jsonPath("$[0].description").isNotEmpty())
				.andExpect(jsonPath("$[0].technologies").isArray())
				.andExpect(jsonPath("$[0].technologies[0]").isString());
	}

	@Test
	void returnsAnEmptyArrayWhenThereAreNoProjects() throws Exception {
		when(projects.findAll(Sort.by("id"))).thenReturn(List.of());
		mockMvc.perform(get("/api/projects"))
				.andExpect(status().isOk())
				.andExpect(content().json("[]"));
	}

}
