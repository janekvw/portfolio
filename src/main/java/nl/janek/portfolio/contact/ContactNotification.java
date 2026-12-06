package nl.janek.portfolio.contact;

import jakarta.mail.MessagingException;
import nl.janek.portfolio.email.EmailRenderer;
import nl.janek.portfolio.email.EmailSettingsService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class ContactNotification {
  private final JavaMailSender mail;
  private final EmailSettingsService settings;
  private final EmailRenderer renderer;
  private final String from;
  private final String to;

  public ContactNotification(
      JavaMailSender mail,
      EmailSettingsService settings,
      EmailRenderer renderer,
      @Value("${contact.mail.from}") String from,
      @Value("${contact.mail.to}") String to) {
    this.mail = mail;
    this.settings = settings;
    this.renderer = renderer;
    this.from = from;
    this.to = to;
  }

  public void send(ContactMessage saved) {
    send(saved, "owner", to, saved.getEmail());
  }

  public void sendReceipt(ContactMessage saved) {
    send(saved, "receipt", saved.getEmail(), to);
  }

  private void send(ContactMessage saved, String kind, String recipient, String replyTo) {
    var current = settings.get();
    var content = renderer.renderForDelivery(current, kind, saved);
    var message = mail.createMimeMessage();
    try {
      var helper = new MimeMessageHelper(message, true, "UTF-8");
      helper.setValidateAddresses(true);
      helper.setFrom(from, current.brandName());
      helper.setTo(recipient);
      helper.setReplyTo(replyTo);
      helper.setSubject(content.subject());
      helper.setText(content.text(), content.html());
      helper.addInline("janek-wordmark", new ClassPathResource("mail/wordmark.png"), "image/png");
      helper.addInline("janek-wolf", new ClassPathResource("mail/wolf.png"), "image/png");
      helper.setSentDate(new java.util.Date());
      // No SMTP errors are swallowed: each recipient has its own JobRunr job.
      mail.send(message);
    } catch (MessagingException | java.io.UnsupportedEncodingException error) {
      throw new MailPreparationException("Could not prepare the contact email.", error);
    }
  }
}
