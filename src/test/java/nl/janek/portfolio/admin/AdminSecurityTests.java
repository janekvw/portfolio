package nl.janek.portfolio.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
    value = AdminSessionController.class,
    properties = {"admin.username=owner", "admin.password=test-password-only"})
@Import(AdminSecurity.class)
class AdminSecurityTests {
  @Autowired MockMvc mvc;

  @Test
  void rejectsAnonymousAdminAccess() throws Exception {
    mvc.perform(get("/api/admin/session")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/admin/projects")).andExpect(status().isUnauthorized());
  }

  @Test
  void requiresCsrfAndRejectsIncorrectCredentials() throws Exception {
    mvc.perform(
            post("/api/admin/login")
                .param("username", "owner")
                .param("password", "test-password-only"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/admin/login")
                .with(csrf())
                .param("username", "owner")
                .param("password", "wrong"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void logsInRotatesSessionAndLogsOut() throws Exception {
    var initial =
        (MockHttpSession)
            mvc.perform(get("/api/admin/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn()
                .getRequest()
                .getSession();
    String initialId = initial.getId();
    var loggedIn =
        (MockHttpSession)
            mvc.perform(
                    post("/api/admin/login")
                        .session(initial)
                        // Like a browser's cookie. Without it, login keeps the same id.
                        .with(
                            request -> {
                              request.setRequestedSessionId(initialId);
                              return request;
                            })
                        .with(csrf())
                        .param("username", "owner")
                        .param("password", "test-password-only"))
                .andExpect(status().isNoContent())
                .andReturn()
                .getRequest()
                .getSession();
    assertThat(loggedIn.getId()).isNotEqualTo(initialId);
    mvc.perform(get("/api/admin/session").session(loggedIn))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("owner"));
    mvc.perform(post("/api/admin/logout").session(loggedIn)).andExpect(status().isForbidden());
    mvc.perform(post("/api/admin/logout").session(loggedIn).with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/admin/session")).andExpect(status().isUnauthorized());
  }
}
