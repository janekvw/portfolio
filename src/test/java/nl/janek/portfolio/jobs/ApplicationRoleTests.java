package nl.janek.portfolio.jobs;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import nl.janek.portfolio.admin.AdminSecurity;
import nl.janek.portfolio.analytics.ReadStatistics;
import nl.janek.portfolio.analytics.ReadStatisticsFlusher;
import nl.janek.portfolio.journal.JournalPublisher;
import nl.janek.portfolio.journal.JournalWorkflow;
import nl.janek.portfolio.media.ImageStorage;
import nl.janek.portfolio.media.MediaImageRepository;
import org.jobrunr.scheduling.JobScheduler;
import org.jobrunr.storage.StorageProvider;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;

class ApplicationRoleTests {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withUserConfiguration(
              BackgroundScheduling.class,
              AdminSecurity.class,
              JobOutboxDispatcher.class,
              JournalPublisher.class,
              ReadStatisticsFlusher.class,
              ImageStorage.class)
          .withBean(JdbcClient.class, () -> mock(JdbcClient.class))
          .withBean(JobScheduler.class, () -> mock(JobScheduler.class))
          .withBean(StorageProvider.class, () -> mock(StorageProvider.class))
          .withBean(JobQueue.class, () -> mock(JobQueue.class))
          .withBean(JournalWorkflow.class, () -> mock(JournalWorkflow.class))
          .withBean(ReadStatistics.class, () -> mock(ReadStatistics.class))
          .withBean(MediaImageRepository.class, () -> mock(MediaImageRepository.class));

  @Test
  void webProfileDisablesEveryPeriodicTaskNotOnlyJobRunr() {
    runner
        .withPropertyValues("spring.profiles.active=web")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context).doesNotHaveBean(JobOutboxDispatcher.class);
              assertThat(context).doesNotHaveBean(ScheduledAnnotationBeanPostProcessor.class);
              assertThat(
                      context.getEnvironment().getProperty("jobrunr.background-job-server.enabled"))
                  .isEqualTo("false");
              assertThat(context.getEnvironment().getProperty("jobrunr.dashboard.enabled"))
                  .isEqualTo("false");
            });
  }

  @Test
  void workerProfileRegistersAllMaintenanceWithoutServletSecurity() {
    runner
        .withPropertyValues("spring.profiles.active=worker")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context).doesNotHaveBean(AdminSecurity.class);
              assertThat(context.getEnvironment().getProperty("spring.main.web-application-type"))
                  .isEqualTo("none");
              assertThat(context.getEnvironment().getProperty("spring.main.keep-alive"))
                  .isEqualTo("true");
              assertThat(
                      context.getEnvironment().getProperty("jobrunr.background-job-server.enabled"))
                  .isEqualTo("true");
              assertThat(
                      context
                          .getBean(ScheduledAnnotationBeanPostProcessor.class)
                          .getScheduledTasks())
                  .hasSize(4);
            });
  }

  @Test
  void finiteQueueProfilesDisableAllContinuousProcessing() {
    for (String profile : new String[] {"queue", "queue-worker", "queue-reconcile", "queue-init"}) {
      runner
          .withPropertyValues("spring.profiles.active=" + profile)
          .run(
              context -> {
                assertThat(context).hasNotFailed();
                assertThat(context).doesNotHaveBean(ScheduledAnnotationBeanPostProcessor.class);
                assertThat(context).doesNotHaveBean(JobOutboxDispatcher.class);
                assertThat(context.getEnvironment().getProperty("jobs.delivery"))
                    .isEqualTo("storage-queue");
                assertThat(
                        context
                            .getEnvironment()
                            .getProperty("jobrunr.background-job-server.enabled"))
                    .isEqualTo("false");
              });
    }
  }

  @Test
  void defaultStartupStillRunsAllFourPeriodicTasks() {
    runner.run(
        context -> {
          assertThat(context).hasNotFailed();
          assertThat(
                  context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks())
              .hasSize(4);
        });
  }
}
