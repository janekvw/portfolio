package nl.janek.portfolio.jobs;

import java.time.Duration;
import java.util.Optional;

/** Transport operations are separate from SQL execution/lease state. */
public interface JobMessages {
  record Message(String id, String receipt, String text) {}

  void send(JobSignal signal);

  Optional<Message> receive();

  void acknowledge(Message message);

  void defer(Message message, Duration delay);
}
