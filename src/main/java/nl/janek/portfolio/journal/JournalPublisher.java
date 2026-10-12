package nl.janek.portfolio.journal;

import java.time.Instant;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class JournalPublisher {
  private final JournalWorkflow workflow;

  public JournalPublisher(JournalWorkflow workflow) {
    this.workflow = workflow;
  }

  @Scheduled(
      fixedDelayString = "${journal.publisher.interval-ms:30000}",
      initialDelayString = "${journal.publisher.interval-ms:30000}")
  public void publishDue() {
    workflow.publishDue(Instant.now());
  }
}
