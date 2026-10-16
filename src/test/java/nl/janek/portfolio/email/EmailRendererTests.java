package nl.janek.portfolio.email;

import static org.assertj.core.api.Assertions.*;

import java.util.ArrayList;
import nl.janek.portfolio.contact.*;
import org.junit.jupiter.api.Test;

class EmailRendererTests {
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
        .doesNotContain("<img src");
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
