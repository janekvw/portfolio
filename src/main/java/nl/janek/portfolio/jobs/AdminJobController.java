package nl.janek.portfolio.jobs;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/jobs")
public class AdminJobController {
  private final JobQueue queue;
  private final BackgroundJobs jobs;

  @Value("${jobrunr.dashboard.enabled:false}")
  private boolean dashboardEnabled;

  @Value("${jobs.dashboard.public-url:http://localhost:8000}")
  private String dashboardUrl;

  @GetMapping("/dashboard")
  public Dashboard dashboard() {
    return new Dashboard(dashboardEnabled, dashboardUrl);
  }

  public record Dashboard(boolean enabled, String url) {}

  public AdminJobController(JobQueue queue, BackgroundJobs jobs) {
    this.queue = queue;
    this.jobs = jobs;
  }

  @GetMapping
  public JobQueue.JobPage index(@RequestParam(defaultValue = "0") int page) {
    return queue.page(page);
  }

  @PostMapping("/{id}/retry")
  public BackgroundJob retry(@PathVariable long id) {
    return jobs.retry(id);
  }
}
