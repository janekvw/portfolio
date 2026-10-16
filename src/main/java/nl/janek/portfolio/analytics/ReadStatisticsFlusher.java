package nl.janek.portfolio.analytics;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    name = "analytics.flush.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class ReadStatisticsFlusher {
  private final ReadStatistics statistics;

  public ReadStatisticsFlusher(ReadStatistics statistics) {
    this.statistics = statistics;
  }

  @Scheduled(
      fixedDelayString = "${analytics.flush.interval-ms:30000}",
      initialDelayString = "${analytics.flush.interval-ms:30000}")
  public void flush() {
    statistics.flush();
  }
}
