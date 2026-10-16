package nl.janek.portfolio.contact;

import nl.janek.portfolio.jobs.JobHandler;
import nl.janek.portfolio.jobs.JobType;
import org.springframework.stereotype.Component;

@Component
public class ContactEmailJob implements JobHandler {
  private final ContactMessageRepository messages;
  private final ContactNotification notification;

  public ContactEmailJob(ContactMessageRepository messages, ContactNotification notification) {
    this.messages = messages;
    this.notification = notification;
  }

  @Override
  public JobType type() {
    return JobType.CONTACT_EMAIL;
  }

  @Override
  public void execute(String target) {
    var message = messages.findForDelivery(Long.parseLong(target)).orElse(null);
    if (message == null || message.getNotifiedAt() != null) return;
    notification.send(message);
    message.markNotified();
    messages.saveAndFlush(message);
  }
}
