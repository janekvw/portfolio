package nl.janek.portfolio.jobs;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("queue-init")
public class QueueInitialization implements ApplicationRunner {
  private final StorageJobMessages messages;

  public QueueInitialization(StorageJobMessages messages) {
    this.messages = messages;
  }

  @Override
  public void run(ApplicationArguments args) {
    messages.initialize();
  }
}
