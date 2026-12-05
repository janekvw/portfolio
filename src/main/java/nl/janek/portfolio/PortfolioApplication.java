package nl.janek.portfolio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class PortfolioApplication {

  public static void main(String[] args) {
    var context = SpringApplication.run(PortfolioApplication.class, args);
    if (context.getEnvironment().matchesProfiles("queue-worker", "queue-reconcile", "queue-init"))
      context.close();
  }
}
