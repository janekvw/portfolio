package nl.janek.portfolio.contact;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

class ContactSmtpTests {
  @Test
  void deliversNotificationToAnIsolatedMailpitInbox() {
    try (var inbox =
        new GenericContainer<>("axllent/mailpit:v1.27")
            .withExposedPorts(1025, 8025)
            .waitingFor(Wait.forHttp("/readyz").forPort(8025))) {
      inbox.start();
      var mail = new JavaMailSenderImpl();
      mail.setHost(inbox.getHost());
      mail.setPort(inbox.getMappedPort(1025));
      var notification =
          new ContactNotification(mail, "website@example.test", "inbox@example.test");
      notification.send(
          new ContactMessage(
              new ContactRequest(
                  "SMTP test", "visitor@example.com", "Local delivery test", "", "test")));
      String result =
          RestClient.create()
              .get()
              .uri(
                  "http://"
                      + inbox.getHost()
                      + ":"
                      + inbox.getMappedPort(8025)
                      + "/api/v1/messages")
              .retrieve()
              .body(String.class);
      assertThat(result).contains("New website contact message", "inbox@example.test");
    }
  }
}
