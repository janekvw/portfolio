package nl.janek.portfolio.contact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class ContactNotification {
    private static final Logger log = LoggerFactory.getLogger(ContactNotification.class);
    private final JavaMailSender mail;
    private final String from;
    private final String to;

    public ContactNotification(JavaMailSender mail,
            @Value("${contact.mail.from}") String from, @Value("${contact.mail.to}") String to) {
        this.mail = mail;
        this.from = from;
        this.to = to;
    }

    public void send(ContactMessage saved) {
        SimpleMailMessage notification = new SimpleMailMessage();
        notification.setFrom(from);
        notification.setTo(to);
        notification.setReplyTo(saved.getEmail());
        notification.setSubject("New website contact message");
        notification.setText("From: " + saved.getName() + "\nEmail: " + saved.getEmail()
                + "\n\n" + saved.getMessage());
        try {
            mail.send(notification);
        } catch (MailException exception) {
            // The database remains the inbox. Do not encourage duplicate submissions.
            log.warn("Email notification failed for saved contact message {}", saved.getId());
        }
    }
}
