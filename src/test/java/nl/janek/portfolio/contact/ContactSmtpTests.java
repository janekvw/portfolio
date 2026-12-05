package nl.janek.portfolio.contact;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import tools.jackson.databind.JsonNode;

class ContactSmtpTests {
  @Test
  void deliversNotificationToAnIsolatedMailpitInbox() throws Exception {
    try (var inbox =
        new GenericContainer<>("axllent/mailpit:v1.27")
            .withCommand("--smtp-disable-rdns")
            .withExposedPorts(1025, 8025)
            .waitingFor(Wait.forHttp("/readyz").forPort(8025))) {
      inbox.start();
      var mail = new JavaMailSenderImpl();
      mail.setHost(inbox.getHost());
      mail.setPort(inbox.getMappedPort(1025));
      mail.getJavaMailProperties().setProperty("mail.smtp.connectiontimeout", "3000");
      mail.getJavaMailProperties().setProperty("mail.smtp.timeout", "3000");
      mail.getJavaMailProperties().setProperty("mail.smtp.writetimeout", "3000");
      var settings = org.mockito.Mockito.mock(nl.janek.portfolio.email.EmailSettingsService.class);
      org.mockito.Mockito.when(settings.get())
          .thenReturn(nl.janek.portfolio.email.EmailFixtures.defaults());
      var notification =
          new ContactNotification(
              mail,
              settings,
              new nl.janek.portfolio.email.EmailRenderer(),
              "website@example.test",
              "inbox@example.test");
      var message =
          new ContactMessage(
              new ContactRequest(
                  "SMTP test", "visitor@example.com", "Local delivery test", "", "test"));
      notification.send(message);
      notification.sendReceipt(message);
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
      assertThat(result)
          .contains(
              "New website contact message",
              "inbox@example.test",
              "Thanks for your message",
              "visitor@example.com");
      var api = RestClient.create("http://" + inbox.getHost() + ":" + inbox.getMappedPort(8025));
      var delivered = api.get().uri("/api/v1/messages").retrieve().body(JsonNode.class);
      assertThat(delivered.path("messages").size()).isEqualTo(2);
      for (var deliveredMessage : delivered.path("messages")) {
        var report =
            api.get()
                .uri("/api/v1/message/" + deliveredMessage.path("ID").asText() + "/html-check")
                .retrieve()
                .body(JsonNode.class);
        assertThat(report.path("Total").path("Supported").asDouble())
            .as(
                "Mailpit HTML compatibility for %s: %s",
                deliveredMessage.path("Subject").asText(), report.path("Total"))
            .isGreaterThanOrEqualTo(95.0);
        for (var warning : report.path("Warnings")) {
          assertThat(warning.path("Slug").asText())
              .isNotIn("css-overflow-wrap", "css-word-break", "css-unit-vh");
        }
      }
    }
  }
}
