package nl.janek.portfolio.email;

import static org.assertj.core.api.Assertions.*;

import java.util.ArrayList;
import nl.janek.portfolio.contact.*;
import org.junit.jupiter.api.Test;

class EmailRendererTests {
  @Test
  void longUnbrokenContentHasNativeWrapOpportunitiesWithoutChangingTheTextAlternative()
      throws Exception {
    String longText = "x".repeat(150);
    var rendered =
        new EmailRenderer()
            .render(
                EmailFixtures.defaults(),
                "receipt",
                new ContactMessage(
                    new ContactRequest("Alex", "alex@example.test", longText, "", "test")));
    assertThat(rendered.html())
        .contains("x".repeat(30) + "\u200B" + "x".repeat(30))
        .doesNotContain("overflow-wrap:", "word-break:", longText);
    assertThat(rendered.text()).contains(longText).doesNotContain("\u200B");
  }

  @Test
  void bothEmailsIncludeAnEscapedLocalizedMessagePanelAndPlainTextCopy() throws Exception {
    var renderer = new EmailRenderer();
    String submitted =
        "UNIQUE-MESSAGE {{name}} <script>alert(1)</script>\r\nSecond line\n\nNew paragraph";
    for (String language : new String[] {"en", "nl"}) {
      for (String kind : new String[] {"owner", "receipt"}) {
        var message =
            new ContactMessage(
                new ContactRequest("Alex", "alex@example.test", submitted, "", "test"),
                java.util.Locale.forLanguageTag(language));
        var rendered = renderer.renderForDelivery(EmailFixtures.defaults(), kind, message);
        String label =
            language.equals("nl")
                ? (kind.equals("receipt") ? "Jouw bericht" : "Bericht van de bezoeker")
                : (kind.equals("receipt") ? "Your message" : "Message from the visitor");
        assertThat(rendered.html())
            .contains(
                label,
                "class=\"message-panel\"",
                "{{name}} &lt;script&gt;alert(1)&lt;/script&gt;<br>Second line",
                "New paragraph")
            .doesNotContain("<script>");
        assertThat(rendered.html().split("UNIQUE-MESSAGE", -1)).hasSize(2);
        assertThat(rendered.text()).contains(submitted);
        assertThat(rendered.text().split("UNIQUE-MESSAGE", -1)).hasSize(2);
      }
    }
  }

  @Test
  void ownerTemplatesWithoutMessagePlaceholderStillIncludeTheMessage() throws Exception {
    var original = EmailFixtures.defaults();
    var templates = new ArrayList<>(original.templates());
    templates.set(
        0, EmailFixtures.template("owner", "en", "Hello", "Hello", "A new conversation."));
    var settings =
        new EmailSettings(
            original.version(), original.brandName(), original.accentColor(), templates);
    var rendered =
        new EmailRenderer()
            .render(
                settings,
                "owner",
                new ContactMessage(
                    new ContactRequest(
                        "Alex", "alex@example.test", "Original message", "", "test")));
    assertThat(rendered.html()).contains("Message from the visitor", "Original message");
    assertThat(rendered.text()).contains("Original message");
  }

  @Test
  void brandedReceiptPreviewAndDeliveryShareDesignWithoutAutomaticReference() throws Exception {
    var renderer = new EmailRenderer();
    var message =
        new ContactMessage(new ContactRequest("Alex", "alex@example.test", "Hello", "", "test"));
    for (String language : new String[] {"en", "nl"}) {
      message =
          new ContactMessage(
              new ContactRequest("Alex", "alex@example.test", "Hello", "", "test"),
              java.util.Locale.forLanguageTag(language));
      var preview = renderer.render(EmailFixtures.defaults(), "receipt", message);
      var delivery = renderer.renderForDelivery(EmailFixtures.defaults(), "receipt", message);
      assertThat(preview.html())
          .contains(
              "data:image/png;base64,",
              "data:font/woff2;base64,",
              "font-family:'Pixelify Sans'",
              "#16122e",
              "alt=\"JANEK\"")
          .doesNotContain("CONTACT-", "[[");
      assertThat(preview.text()).doesNotContain("CONTACT-", "reference", "Referentie");
      assertThat(delivery.html())
          .contains("src=\"cid:janek-wordmark\"", "src=\"cid:janek-wolf\"")
          .doesNotContain("data:image");
      assertThat(delivery.text()).isEqualTo(preview.text());
    }
    assertThat(renderer.renderForDelivery(EmailFixtures.defaults(), "owner", message).html())
        .contains("CONTACT-");
  }

  @Test
  void substitutionsAreEscapedAndSinglePassAndSubjectsCannotInjectHeaders() throws Exception {
    var rendered =
        new EmailRenderer()
            .render(
                EmailFixtures.defaults(),
                "owner",
                new ContactMessage(
                    new ContactRequest(
                        "Alex\r\nBcc: bad@example.test",
                        "alex@example.test",
                        "{{name}} <img src=x onerror=alert(1)>\nnext line",
                        "",
                        "test")));
    assertThat(rendered.html())
        .contains("{{name}} &lt;img", "<br>next line")
        .doesNotContain("<img src=x onerror=alert(1)>");
    assertThat(rendered.subject()).doesNotContain("\r", "\n");
    assertThat(rendered.text()).contains("{{name}} <img");
  }

  @Test
  void rejectsUnknownExpressionsMalformedTokensAndMessageInReceipt() throws Exception {
    var renderer = new EmailRenderer();
    for (String value : new String[] {"{{unknown}}", "{{name", "{{user.name}}", "{{message}}"}) {
      var original = EmailFixtures.defaults();
      var templates = new ArrayList<>(original.templates());
      templates.set(2, EmailFixtures.template("receipt", "en", "Thanks", "Hello", value));
      assertThatThrownBy(
              () -> renderer.validate(new EmailSettings(0L, "JANEK", "#acd1de", templates)))
          .isInstanceOf(EmailTemplateException.class);
    }
  }
}
