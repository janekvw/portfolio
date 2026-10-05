package nl.janek.portfolio.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Optional;
import nl.janek.portfolio.admin.AdminSecurity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminProjectController.class)
@Import(AdminSecurity.class)
class AdminProjectControllerTests {
  @Autowired MockMvc mvc;
  @MockitoBean ProjectRepository projects;
  @MockitoBean nl.janek.portfolio.media.MediaImageRepository images;
  private static final String CONTENT =
      """
            {"title":" English title ","description":"English description","technologies":["Vue"],
             "titleNl":"Nederlandse titel","descriptionNl":"Nederlandse beschrijving","challengeNl":"Uitdaging"}
            """;

  @Test
  void cannotModifyProjectsWithoutAuthentication() throws Exception {
    mvc.perform(
            post("/api/admin/projects")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(CONTENT))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(projects);
  }

  @Test
  @WithMockUser(roles = "USER")
  void rejectsAccountsWithoutAdminRole() throws Exception {
    mvc.perform(get("/api/admin/projects")).andExpect(status().isForbidden());
    verifyNoInteractions(projects);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void requiresCsrfForWrites() throws Exception {
    mvc.perform(
            post("/api/admin/projects").contentType(MediaType.APPLICATION_JSON).content(CONTENT))
        .andExpect(status().isForbidden());
    verifyNoInteractions(projects);
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void createsAndUpdatesBilingualProjects() throws Exception {
    when(projects.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
    mvc.perform(
            post("/api/admin/projects")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(CONTENT))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.title").value("English title"))
        .andExpect(jsonPath("$.titleNl").value("Nederlandse titel"));
    var existing = new ProjectEntity("Old", "Old description", List.of());
    when(projects.findById(42L)).thenReturn(Optional.of(existing));
    mvc.perform(
            put("/api/admin/projects/42")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(CONTENT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.challengeNl").value("Uitdaging"));
    assertThat(existing.getTechnologies()).containsExactly("Vue");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void validatesContentAndDeletesExistingProject() throws Exception {
    mvc.perform(
            post("/api/admin/projects")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\" \",\"description\":\"\",\"technologies\":[]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors.title").exists());
    verifyNoInteractions(projects);
    var existing = new ProjectEntity("Delete", "Description", List.of());
    when(projects.findById(42L)).thenReturn(Optional.of(existing));
    mvc.perform(delete("/api/admin/projects/42").with(csrf())).andExpect(status().isNoContent());
    verify(projects).delete(existing);
    mvc.perform(delete("/api/admin/projects/99").with(csrf())).andExpect(status().isNotFound());
  }
}
