package nl.janek.portfolio.email;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import nl.janek.portfolio.contact.ContactMessage;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** Text-only templates with named substitutions; never executes template expressions or HTML. */
@Component
public class EmailRenderer {
  private static final Pattern TOKEN = Pattern.compile("\\{\\{\\s*([a-z_]+)\\s*}}");
  private static final Set<String> COMMON =
      Set.of("name", "email", "reference", "date", "site_name");
  private final String layout;

  public EmailRenderer() throws IOException {
    layout = new ClassPathResource("mail/contact.html").getContentAsString(StandardCharsets.UTF_8);
  }

  public void validate(EmailSettings settings) {
    var errors = new LinkedHashMap<String, String>();
    var keys = new HashSet<String>();
    for (int i = 0; i < settings.templates().size(); i++) {
      var template = settings.templates().get(i);
      String prefix = "templates[" + i + "]";
      if (!keys.add(template.kind() + ":" + template.language()))
        errors.put(prefix + ".kind", "Each email type and language must occur exactly once.");
      var fields =
          Map.of(
              "subject",
              template.subject(),
              "preheader",
              template.preheader(),
              "heading",
              template.heading(),
              "body",
              template.body(),
              "footer",
              template.footer());
      for (var field : fields.entrySet()) {
        var matcher = TOKEN.matcher(field.getValue());
        while (matcher.find()) {
          String token = matcher.group(1);
          if (!COMMON.contains(token)
              && !(token.equals("message")
                  && template.kind().equals("owner")
                  && field.getKey().equals("body")))
            errors.put(prefix + "." + field.getKey(), "Unsupported placeholder: {{" + token + "}}");
        }
        String remainder = matcher.replaceAll("");
        if (remainder.contains("{{") || remainder.contains("}}"))
          errors.put(prefix + "." + field.getKey(), "Use placeholders like {{name}}.");
      }
      if (template.subject().matches("(?s).*[\\r\\n].*"))
        errors.put(prefix + ".subject", "The subject must be a single line.");
    }
    if (settings.brandName().matches("(?s).*[\\r\\n].*"))
      errors.put("brandName", "The sender name must be a single line.");
    if (!keys.equals(Set.of("owner:en", "owner:nl", "receipt:en", "receipt:nl")))
      errors.put("templates", "Provide both email types in English and Dutch.");
    if (!errors.isEmpty()) throw new EmailTemplateException(errors);
  }

  public Rendered render(EmailSettings settings, String kind, ContactMessage message) {
    validate(settings);
    var template =
        settings.templates().stream()
            .filter(t -> t.kind().equals(kind) && t.language().equals(message.getLanguage()))
            .findFirst()
            .orElseThrow();
    var locale = Locale.forLanguageTag(message.getLanguage());
    var values =
        Map.of(
            "name",
            message.getName(),
            "email",
            message.getEmail(),
            "message",
            message.getMessage(),
            "reference",
            "CONTACT-" + (message.getId() == null ? "1042" : message.getId()),
            "date",
            DateTimeFormatter.ofPattern("d MMMM yyyy", locale)
                .withZone(ZoneOffset.UTC)
                .format(message.getCreatedAt()),
            "site_name",
            settings.brandName());
    String subject = substitute(template.subject(), values).replaceAll("[\\p{Cntrl}]", " ");
    if (subject.length() > 500) subject = subject.substring(0, 500);
    String heading = substitute(template.heading(), values);
    String body = substitute(template.body(), values);
    String footer = substitute(template.footer(), values);
    var chrome =
        Map.of(
            "lang",
            message.getLanguage(),
            "brand",
            escape(settings.brandName()),
            "accent",
            settings.accentColor(),
            "preheader",
            escape(substitute(template.preheader(), values)),
            "heading",
            escape(heading),
            "body",
            paragraphs(body),
            "footer",
            paragraphs(footer),
            "reference",
            escape(values.get("reference")),
            "date",
            escape(values.get("date")));
    var slots = Pattern.compile("\\[\\[([a-z]+)]]").matcher(layout);
    String html = slots.replaceAll(match -> Matcher.quoteReplacement(chrome.get(match.group(1))));
    return new Rendered(subject, heading + "\n\n" + body + "\n\n" + footer, html);
  }

  private String substitute(String text, Map<String, String> values) {
    return TOKEN
        .matcher(text)
        .replaceAll(match -> Matcher.quoteReplacement(values.get(match.group(1))));
  }

  private String escape(String value) {
    return HtmlUtils.htmlEscape(value, StandardCharsets.UTF_8.name());
  }

  private String paragraphs(String value) {
    return Arrays.stream(value.replace("\r\n", "\n").replace('\r', '\n').split("\n\\s*\n"))
        .map(
            p ->
                "<p style=\"margin:0 0 20px;line-height:1.75;overflow-wrap:anywhere;word-break:break-word\">"
                    + escape(p).replace("\n", "<br>")
                    + "</p>")
        .collect(java.util.stream.Collectors.joining());
  }

  public record Rendered(String subject, String text, String html) {}
}
