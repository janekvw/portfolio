package nl.janek.portfolio.jobs;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile({"queue-worker", "queue-reconcile"})
public class FiniteQueueRun implements ApplicationRunner {
  private final ConfigurableApplicationContext context;
  private final QueueJobWorker worker;
  private final QueueReconciler reconciler;

  public FiniteQueueRun(
      ConfigurableApplicationContext context, QueueJobWorker worker, QueueReconciler reconciler) {
    this.context = context;
    this.worker = worker;
    this.reconciler = reconciler;
  }

  @Override
  public void run(ApplicationArguments arguments) {
    if (context.getEnvironment().matchesProfiles("queue-reconcile")) reconciler.runOnce();
    else worker.runOnce();
  }
}
