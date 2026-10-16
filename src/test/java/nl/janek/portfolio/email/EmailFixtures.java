package nl.janek.portfolio.email;

import jakarta.mail.Multipart;
import jakarta.mail.Part;
import java.util.List;

public final class EmailFixtures {
  private EmailFixtures() {}

  public static EmailSettings defaults() {
    return new EmailSettings(
        0L,
        "JANEK",
        "#acd1de",
        List.of(
            template(
                "owner",
                "en",
                "New website contact message from {{name}}",
                "A new hello.",
                "From: {{name}}\nEmail: {{email}}\n\n{{message}}"),
            template(
                "owner",
                "nl",
                "Nieuw bericht van {{name}}",
                "Een nieuw bericht.",
                "Van: {{name}}\nE-mail: {{email}}\n\n{{message}}"),
            template(
                "receipt",
                "en",
                "Thanks for your message, {{name}}",
                "Thanks for saying hello.",
                "Hello {{name}},\n\nYour message has arrived. Reference: {{reference}}."),
            template(
                "receipt",
                "nl",
                "Bedankt voor je bericht, {{name}}",
                "Bedankt voor je bericht.",
                "Hallo {{name}},\n\nJe bericht is aangekomen. Referentie: {{reference}}.")));
  }

  public static EmailSettings.Template template(
      String kind, String language, String subject, String heading, String body) {
    return new EmailSettings.Template(
        kind,
        language,
        subject,
        "Your message has arrived.",
        heading,
        body,
        "A message from {{site_name}}.");
  }

  public static String body(Part part, String mimeType) throws Exception {
    if (part instanceof jakarta.mail.internet.MimeMessage message) message.saveChanges();
    if (part.isMimeType(mimeType)) return (String) part.getContent();
    if (part.getContent() instanceof Multipart multipart) {
      for (int i = 0; i < multipart.getCount(); i++) {
        String result = body(multipart.getBodyPart(i), mimeType);
        if (result != null) return result;
      }
    }
    return null;
  }
}
