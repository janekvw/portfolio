package nl.janek.portfolio.jobs;

import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@ConditionalOnProperty(name = "jobs.delivery", havingValue = "storage-queue")
public class QueueNotifications {
  private final JobMessages messages;

  public QueueNotifications(JobMessages messages) {
    this.messages = messages;
  }

  public void afterCommit(JobSignal signal) {
    if (!TransactionSynchronizationManager.isSynchronizationActive())
      throw new IllegalStateException("Job notification requires the application transaction");
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            try {
              messages.send(signal);
            } catch (RuntimeException unavailable) {
              // The saved SQL outbox is authoritative. Never turn a committed form into an HTTP
              // error.
              LoggerFactory.getLogger(QueueNotifications.class)
                  .warn(
                      "Queue notification unavailable for job {}; reconciliation will retry",
                      signal.id());
            }
          }
        });
  }
}
