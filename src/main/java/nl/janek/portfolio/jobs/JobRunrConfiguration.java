package nl.janek.portfolio.jobs;

import java.util.List;
import org.jobrunr.dashboard.JobRunrDashboardWebServerConfiguration;
import org.jobrunr.jobs.filters.RetryFilter;
import org.jobrunr.server.BackgroundJobServer;
import org.jobrunr.server.BackgroundJobServerConfiguration;
import org.jobrunr.server.JobActivator;
import org.jobrunr.storage.StorageProvider;
import org.jobrunr.utils.mapper.JsonMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JobRunrConfiguration {
  @Bean
  @ConditionalOnProperty(name = "jobrunr.background-job-server.enabled", havingValue = "true")
  BackgroundJobServer backgroundJobServer(
      StorageProvider storage,
      JsonMapper mapper,
      JobActivator activator,
      BackgroundJobServerConfiguration configuration,
      JobStateListener listener,
      @Value("${jobrunr.jobs.default-number-of-retries:4}") int retries,
      @Value("${jobrunr.jobs.retry-back-off-time-seed:3}") int seed) {
    var server = new BackgroundJobServer(storage, mapper, activator, configuration);
    server.setJobFilters(List.of(new RetryFilter(retries, seed), listener));
    return server;
  }

  @Bean
  @ConditionalOnProperty(name = "jobrunr.dashboard.enabled", havingValue = "true")
  JobRunrDashboardWebServerConfiguration dashboardWebServerConfiguration(
      @Value("${jobrunr.dashboard.port:8000}") int port,
      @Value("${jobrunr.dashboard.username:}") String username,
      @Value("${jobrunr.dashboard.password:}") String password) {
    if (username.isBlank() || password.isBlank())
      throw new IllegalArgumentException("The JobRunr dashboard requires a username and password.");
    return JobRunrDashboardWebServerConfiguration.usingStandardDashboardConfiguration()
        .andPort(port)
        .andBasicAuthentication(username, password)
        .andAllowAnonymousDataUsage(false);
  }
}
