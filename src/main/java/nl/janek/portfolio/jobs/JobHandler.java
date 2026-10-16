package nl.janek.portfolio.jobs;

public interface JobHandler {
  JobType type();

  void execute(String target);

  default void failed(String target) {}

  default void retrying(String target) {}
}
