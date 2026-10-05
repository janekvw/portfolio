package nl.janek.portfolio.contact;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class ContactNotificationTests {
  @Test
  void sendsPlainTextToFixedInboxWithVisitorAsReplyTo() {
    var mail = mock(JavaMailSender.class);
    var notification = new ContactNotification(mail, "website@example.test", "inbox@example.test");
    var message =
        new ContactMessage(
            new ContactRequest("Visitor", "visitor@example.com", "Hello", "", "test"));
    notification.send(message);
    var captured = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(mail).send(captured.capture());
    assertThat(captured.getValue().getTo()).containsExactly("inbox@example.test");
    assertThat(captured.getValue().getFrom()).isEqualTo("website@example.test");
    assertThat(captured.getValue().getReplyTo()).isEqualTo("visitor@example.com");
    assertThat(captured.getValue().getText()).contains("Visitor", "Hello");
  }

  @Test
  void mailFailureDoesNotFailAnAlreadySavedSubmission() {
    var mail = mock(JavaMailSender.class);
    doThrow(new MailSendException("SMTP offline")).when(mail).send(any(SimpleMailMessage.class));
    var notification = new ContactNotification(mail, "website@example.test", "inbox@example.test");
    assertThatCode(
            () ->
                notification.send(
                    new ContactMessage(
                        new ContactRequest("Visitor", "visitor@example.com", "Hello", "", "test"))))
        .doesNotThrowAnyException();
  }
}
