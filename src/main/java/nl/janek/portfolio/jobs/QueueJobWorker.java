package nl.janek.portfolio.jobs;

import java.time.Duration;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "jobs.delivery", havingValue = "storage-queue")
public class QueueJobWorker {
  private final JobMessages messages;
  private final QueueJobExecutor executor;

  public QueueJobWorker(JobMessages messages, QueueJobExecutor executor) {
    this.messages = messages;
    this.executor = executor;
  }

  public void runOnce() {
    var received = messages.receive();
    if (received.isEmpty()) return;
    var message = received.get();
    JobSignal signal;
    try {
      signal = JobSignal.decode(message.text());
    } catch (IllegalArgumentException invalid) {
      // Malformed transport data cannot identify a legitimate SQL task. Do not log its content.
      LoggerFactory.getLogger(QueueJobWorker.class).warn("Discarding malformed job notification");
      messages.acknowledge(message);
      return;
    }
    Duration delay = executor.execute(signal);
    if (delay.isZero()) messages.acknowledge(message);
    else messages.defer(message, delay);
  }
}
