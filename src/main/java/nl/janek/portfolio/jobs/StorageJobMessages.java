package nl.janek.portfolio.jobs;

import com.azure.core.util.Context;
import com.azure.storage.common.policy.RequestRetryOptions;
import com.azure.storage.common.policy.RetryPolicyType;
import com.azure.storage.queue.QueueClient;
import com.azure.storage.queue.QueueClientBuilder;
import java.time.Duration;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "jobs.delivery", havingValue = "storage-queue")
public class StorageJobMessages implements JobMessages {
  private final QueueClient client;
  private static final Duration TIMEOUT = Duration.ofSeconds(2);

  public StorageJobMessages(
      @Value("${jobs.queue.connection-string}") String connection,
      @Value("${jobs.queue.name:portfolio-jobs}") String name) {
    client =
        new QueueClientBuilder()
            .connectionString(connection)
            .queueName(name)
            .retryOptions(new RequestRetryOptions(RetryPolicyType.FIXED, 1, 2, 100L, 100L, null))
            .buildClient();
  }

  public void initialize() {
    client.createIfNotExists();
  }

  @Override
  public void send(JobSignal signal) {
    client.sendMessageWithResponse(
        signal.encode(), Duration.ZERO, Duration.ofSeconds(-1), TIMEOUT, Context.NONE);
  }

  @Override
  public Optional<Message> receive() {
    return client.receiveMessages(1, Duration.ofMinutes(5), TIMEOUT, Context.NONE).stream()
        .findFirst()
        .map(m -> new Message(m.getMessageId(), m.getPopReceipt(), m.getBody().toString()));
  }

  @Override
  public void acknowledge(Message message) {
    client.deleteMessageWithResponse(message.id(), message.receipt(), TIMEOUT, Context.NONE);
  }

  @Override
  public void defer(Message message, Duration delay) {
    long seconds = Math.max(1, Math.min(604800, delay.toSeconds()));
    client.updateMessageWithResponse(
        message.id(),
        message.receipt(),
        message.text(),
        Duration.ofSeconds(seconds),
        TIMEOUT,
        Context.NONE);
  }
}
