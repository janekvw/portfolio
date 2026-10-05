package nl.janek.portfolio.project;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProjectController.class)
@org.springframework.context.annotation.Import(nl.janek.portfolio.admin.AdminSecurity.class)
class ProjectControllerTests {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private ProjectRepository projects;

  @Test
  void selectsDutchContentAndFallsBackToEnglish() throws Exception {
    ProjectEntity project = mock(ProjectEntity.class);
    when(project.getId()).thenReturn(42L);
    when(project.getTitle()).thenReturn("English title");
    when(project.getTitleNl()).thenReturn("Nederlandse titel");
    when(project.getDescription()).thenReturn("English fallback");
    when(project.getTechnologies()).thenReturn(List.of("Vue"));
    when(projects.findById(42L)).thenReturn(Optional.of(project));
    mockMvc
        .perform(get("/api/projects/42").header("Accept-Language", "nl"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Nederlandse titel"))
        .andExpect(jsonPath("$.description").value("English fallback"));
    mockMvc
        .perform(get("/api/projects/42").header("Accept-Language", "en"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("English title"));
  }

  @Test
  void returnsProjectsAsJson() throws Exception {
    ProjectEntity project = mock(ProjectEntity.class);
    when(project.getId()).thenReturn(42L);
    when(project.getTitle()).thenReturn("A database project");
    when(project.getDescription()).thenReturn("Loaded from the repository.");
    when(project.getTechnologies()).thenReturn(List.of("Java"));
    when(projects.findAll(Sort.by("id"))).thenReturn(List.of(project));
    mockMvc
        .perform(get("/api/projects"))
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
    mockMvc
        .perform(get("/api/projects"))
        .andExpect(status().isOk())
        .andExpect(content().json("[]"));
  }

  @Test
  void returnsTheRequestedProject() throws Exception {
    ProjectEntity project = mock(ProjectEntity.class);
    when(project.getId()).thenReturn(42L);
    when(project.getTitle()).thenReturn("My website");
    when(project.getDescription()).thenReturn("A personal website.");
    when(project.getTechnologies()).thenReturn(List.of("Java", "Vue"));
    when(project.getChallenge()).thenReturn("Learn the full development lifecycle.");
    when(project.getApproach()).thenReturn("Build in small steps.\nTest each layer.");
    when(project.getOutcome()).thenReturn("A database-backed website.");
    when(projects.findById(42L)).thenReturn(Optional.of(project));

    mockMvc
        .perform(get("/api/projects/42"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(
            content()
                .json(
                    """
						{"id":42,"title":"My website","description":"A personal website.",
						 "technologies":["Java","Vue"]}
						"""))
        .andExpect(jsonPath("$.challenge").value("Learn the full development lifecycle."))
        .andExpect(jsonPath("$.approach").value("Build in small steps.\nTest each layer."))
        .andExpect(jsonPath("$.outcome").value("A database-backed website."));
  }

  @Test
  void returnsNotFoundForAnUnknownProject() throws Exception {
    when(projects.findById(99L)).thenReturn(Optional.empty());

    mockMvc.perform(get("/api/projects/99")).andExpect(status().isNotFound());
  }

  @Test
  void rejectsAnIdThatIsNotANumber() throws Exception {
    mockMvc.perform(get("/api/projects/not-a-number")).andExpect(status().isBadRequest());
    verifyNoInteractions(projects);
  }
}
