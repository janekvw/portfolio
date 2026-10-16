package nl.janek.portfolio.contact;

import nl.janek.portfolio.jobs.JobHandler;
import nl.janek.portfolio.jobs.JobType;
import org.springframework.stereotype.Component;

@Component
public class ContactReceiptJob implements JobHandler {
  private final ContactMessageRepository messages;
  private final ContactNotification notification;

  public ContactReceiptJob(ContactMessageRepository messages, ContactNotification notification) {
    this.messages = messages;
    this.notification = notification;
  }

  @Override
  public JobType type() {
    return JobType.CONTACT_RECEIPT;
  }

  @Override
  public void execute(String target) {
    var message = messages.findForDelivery(Long.parseLong(target)).orElse(null);
    if (message == null || message.getReceiptSentAt() != null) return;
    notification.sendReceipt(message);
    message.markReceiptSent();
    messages.saveAndFlush(message);
  }
}
