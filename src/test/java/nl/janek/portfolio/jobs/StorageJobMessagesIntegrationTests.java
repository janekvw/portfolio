package nl.janek.portfolio.jobs;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

class StorageJobMessagesIntegrationTests {
  @Test
  void realAzureClientUsesAzuriteVisibilityAndReceipts() throws Exception {
    String key = Base64.getEncoder().encodeToString(new byte[32]); // Local test credential only.
    try (var azurite =
        new GenericContainer<>("mcr.microsoft.com/azure-storage/azurite:3.35.0")
            .withLabel("portfolio.check", "queue-azurite")
            .withCreateContainerCmdModifier(
                cmd ->
                    cmd.getHostConfig()
                        .withMemory(256L * 1024 * 1024)
                        .withMemorySwap(256L * 1024 * 1024)
                        .withNanoCPUs(1_000_000_000L))
            .withEnv("AZURITE_ACCOUNTS", "portfolio:" + key)
            .withCommand("azurite-queue", "--queueHost", "0.0.0.0", "--skipApiVersionCheck")
            .withExposedPorts(10001)) {
      azurite.start();
      String connection =
          "DefaultEndpointsProtocol=http;AccountName=portfolio;AccountKey="
              + key
              + ";QueueEndpoint=http://"
              + azurite.getHost()
              + ":"
              + azurite.getMappedPort(10001)
              + "/portfolio;";
      var messages = new StorageJobMessages(connection, "test-jobs");
      messages.initialize();
      var signal = new JobSignal(42, UUID.randomUUID());
      messages.send(signal);
      var first = messages.receive().orElseThrow();
      assertThat(JobSignal.decode(first.text())).isEqualTo(signal);
      assertThat(messages.receive()).isEmpty();
      messages.defer(first, Duration.ofSeconds(1));
      Thread.sleep(1200);
      var replay = messages.receive().orElseThrow();
      assertThat(replay.id()).isEqualTo(first.id());
      assertThat(replay.receipt()).isNotEqualTo(first.receipt());
      messages.acknowledge(replay);
      assertThat(messages.receive()).isEmpty();
    }
  }
}
