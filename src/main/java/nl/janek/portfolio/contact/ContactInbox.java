package nl.janek.portfolio.contact;

import java.util.Locale;
import nl.janek.portfolio.jobs.JobQueue;
import nl.janek.portfolio.jobs.JobType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContactInbox {
  private final ContactMessageRepository messages;
  private final JobQueue jobs;

  public ContactInbox(ContactMessageRepository messages, JobQueue jobs) {
    this.messages = messages;
    this.jobs = jobs;
  }

  @Transactional
  public void receive(ContactRequest request) {
    receive(request, Locale.ENGLISH);
  }

  @Transactional
  public void receive(ContactRequest request, Locale locale) {
    var message = messages.saveAndFlush(new ContactMessage(request, locale));
    jobs.enqueue(JobType.CONTACT_EMAIL, message.getId().toString());
    jobs.enqueue(JobType.CONTACT_RECEIPT, message.getId().toString());
  }
}
