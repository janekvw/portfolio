package nl.janek.portfolio.jobs;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nl.janek.portfolio.admin.AdminSecurity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminJobController.class)
@Import(AdminSecurity.class)
class AdminJobControllerTests {
  @Autowired MockMvc mvc;
  @MockitoBean JobQueue queue;
  @MockitoBean BackgroundJobs jobs;

  @Test
  void anonymousVisitorsCannotInspectOrRetryJobs() throws Exception {
    mvc.perform(get("/api/admin/jobs/dashboard")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/admin/jobs")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/admin/jobs/1/retry").with(csrf())).andExpect(status().isUnauthorized());
    verifyNoInteractions(queue, jobs);
  }

  @Test
  @WithMockUser(roles = "USER")
  void onlyTheOwnerCanInspectJobs() throws Exception {
    mvc.perform(get("/api/admin/jobs/dashboard")).andExpect(status().isForbidden());
    mvc.perform(get("/api/admin/jobs")).andExpect(status().isForbidden());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void retriesRequireCsrfAndOnlyAdminMetadataIsReturned() throws Exception {
    mvc.perform(post("/api/admin/jobs/1/retry")).andExpect(status().isForbidden());
    var job =
        new BackgroundJob(
            1,
            JobType.IMAGE_VARIANTS,
            "image-id",
            "FAILED",
            5,
            5,
            Instant.EPOCH,
            null,
            UUID.randomUUID(),
            "IOException",
            Instant.EPOCH,
            Instant.EPOCH);
    when(queue.page(0)).thenReturn(new JobQueue.JobPage(List.of(job), 0, 1, Map.of("FAILED", 1L)));
    mvc.perform(get("/api/admin/jobs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].type").value("IMAGE_VARIANTS"))
        .andExpect(jsonPath("$.items[0].lockToken").doesNotExist());
    when(jobs.retry(1)).thenReturn(job);
    mvc.perform(post("/api/admin/jobs/1/retry").with(csrf())).andExpect(status().isOk());
    verify(jobs).retry(1);
  }
}
