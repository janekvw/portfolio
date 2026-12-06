package nl.janek.portfolio.contact;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.Locale;
import java.util.Properties;
import nl.janek.portfolio.email.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

class ContactNotificationTests {
  @Test
  void sendsStyledMultipartEmailsToSeparateRecipientsWithCorrectReplyAddresses() throws Exception {
    var mail = mock(JavaMailSender.class);
    when(mail.createMimeMessage())
        .thenAnswer(call -> new MimeMessage(Session.getInstance(new Properties())));
    var settings = mock(EmailSettingsService.class);
    when(settings.get()).thenReturn(EmailFixtures.defaults());
    var notification =
        new ContactNotification(
            mail, settings, new EmailRenderer(), "website@example.test", "inbox@example.test");
    var message =
        new ContactMessage(
            new ContactRequest(
                "Sanne <img>",
                "visitor@example.com",
                "<script>alert(1)</script>\nHello",
                "",
                "test"),
            Locale.forLanguageTag("nl"));
    notification.send(message);
    notification.sendReceipt(message);
    var captured = ArgumentCaptor.forClass(MimeMessage.class);
    verify(mail, times(2)).send(captured.capture());
    var owner = captured.getAllValues().get(0);
    var receipt = captured.getAllValues().get(1);
    assertThat(owner.getAllRecipients()[0].toString()).isEqualTo("inbox@example.test");
    assertThat(owner.getReplyTo()[0].toString()).isEqualTo("visitor@example.com");
    assertThat(receipt.getAllRecipients()[0].toString()).isEqualTo("visitor@example.com");
    assertThat(receipt.getReplyTo()[0].toString()).isEqualTo("inbox@example.test");
    assertThat(receipt.getFrom()[0].toString()).contains("website@example.test", "JANEK");
    assertThat(receipt.getSubject()).contains("Bedankt", "Sanne");
    assertThat(EmailFixtures.body(owner, "text/html"))
        .contains("&lt;script&gt;", "&lt;img&gt;", "<table")
        .doesNotContain("<script>", "<img>");
    assertThat(EmailFixtures.body(owner, "text/plain")).contains("<script>", "Hello");
    assertThat(EmailFixtures.body(receipt, "text/html"))
        .contains("Hallo Sanne", "Jouw bericht", "&lt;script&gt;alert(1)&lt;/script&gt;<br>Hello")
        .doesNotContain("<script>");
    assertThat(EmailFixtures.body(receipt, "text/plain"))
        .contains("Hallo Sanne")
        .doesNotContain("CONTACT-");
    var related =
        (jakarta.mail.Multipart)
            ((jakarta.mail.Multipart) receipt.getContent()).getBodyPart(0).getContent();
    var logo = related.getBodyPart(1);
    assertThat(logo.getHeader("Content-ID")).containsExactly("<janek-wordmark>");
    assertThat(logo.isMimeType("image/png")).isTrue();
    assertThat(logo.getInputStream().readAllBytes())
        .isEqualTo(
            new org.springframework.core.io.ClassPathResource("mail/wordmark.png")
                .getContentAsByteArray());
    var wolf = related.getBodyPart(2);
    assertThat(wolf.getHeader("Content-ID")).containsExactly("<janek-wolf>");
    assertThat(wolf.isMimeType("image/png")).isTrue();
  }

  @Test
  void mailFailuresStillPropagateToTheWorker() throws Exception {
    var mail = mock(JavaMailSender.class);
    when(mail.createMimeMessage())
        .thenReturn(new MimeMessage(Session.getInstance(new Properties())));
    doThrow(new MailSendException("SMTP offline")).when(mail).send(any(MimeMessage.class));
    var settings = mock(EmailSettingsService.class);
    when(settings.get()).thenReturn(EmailFixtures.defaults());
    var notification =
        new ContactNotification(
            mail, settings, new EmailRenderer(), "website@example.test", "inbox@example.test");
    assertThatThrownBy(
            () ->
                notification.sendReceipt(
                    new ContactMessage(
                        new ContactRequest("Visitor", "visitor@example.com", "Hello", "", "test"))))
        .isInstanceOf(MailSendException.class);
  }
}
