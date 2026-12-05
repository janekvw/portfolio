package nl.janek.portfolio.jobs;

import java.util.Arrays;
import java.util.Set;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Reject contradictory roles before any worker or web server is instantiated. */
@Configuration
@ConditionalOnProperty(name = "jobs.delivery", havingValue = "storage-queue")
public class QueueModeConfiguration {
  @Bean
  static BeanFactoryPostProcessor validateQueueRole(Environment environment) {
    return factory -> {
      for (String property :
          new String[] {
            "jobs.worker.enabled",
            "jobs.scheduling.enabled",
            "jobrunr.background-job-server.enabled",
            "jobrunr.dashboard.enabled"
          }) {
        if (environment.getProperty(property, Boolean.class, false))
          throw new IllegalStateException("Storage Queue mode requires " + property + "=false");
      }
      var finite = Set.of("queue-worker", "queue-reconcile", "queue-init");
      long count = Arrays.stream(environment.getActiveProfiles()).filter(finite::contains).count();
      if (count > 1) throw new IllegalStateException("Choose one finite queue role per process");
      if (count == 1
          && (!environment.getProperty("spring.main.web-application-type", "").equals("none")
              || environment.getProperty("spring.main.keep-alive", Boolean.class, false)))
        throw new IllegalStateException(
            "Finite queue roles require non-web, non-keep-alive startup");
    };
  }
}
