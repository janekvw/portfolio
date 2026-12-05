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
  private static final Pattern MESSAGE_TOKEN = Pattern.compile("\\{\\{\\s*message\\s*}}");
  private static final Set<String> COMMON =
      Set.of("name", "email", "reference", "date", "site_name");
  private final String layout;
  private final String previewLogo;

  public EmailRenderer() throws IOException {
    layout = new ClassPathResource("mail/contact.html").getContentAsString(StandardCharsets.UTF_8);
    previewLogo =
        "data:image/png;base64,"
            + Base64.getEncoder()
                .encodeToString(new ClassPathResource("mail/wordmark.png").getContentAsByteArray());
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
    return render(settings, kind, message, previewLogo);
  }

  public Rendered renderForDelivery(EmailSettings settings, String kind, ContactMessage message) {
    return render(settings, kind, message, "cid:janek-wordmark");
  }

  private Rendered render(
      EmailSettings settings, String kind, ContactMessage message, String logo) {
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
    String messageLabel =
        message.getLanguage().equals("nl")
            ? (kind.equals("receipt") ? "Jouw bericht" : "Bericht van de bezoeker")
            : (kind.equals("receipt") ? "Your message" : "Message from the visitor");
    String quote =
        "<div style=\"padding:8px 0 24px\"><table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"table-layout:fixed\"><tr><td class=\"message-panel\" style=\"padding:20px 22px;line-height:1.75;background-color:#e5edee;border-left:3px solid "
            + settings.accentColor()
            + ";border-radius:0 8px 8px 0;color:#22333d\">"
            + "<h2 class=\"message-label\" style=\"margin:0 0 12px;font-size:13px;line-height:1.5;font-weight:700;color:#376781\">"
            + messageLabel
            + "</h2>"
            + paragraphs(message.getMessage())
            + "</td></tr></table></div>";
    boolean hasMessage = MESSAGE_TOKEN.matcher(template.body()).find();
    String bodyHtml =
        Arrays.stream(MESSAGE_TOKEN.split(template.body(), -1))
            .map(part -> part.isBlank() ? "" : paragraphs(substitute(part, values)))
            .collect(java.util.stream.Collectors.joining(quote));
    if (!hasMessage) {
      bodyHtml += quote;
      body += "\n\n" + messageLabel + "\n\n" + message.getMessage();
    }
    String footer = substitute(template.footer(), values);
    var chrome =
        Map.ofEntries(
            Map.entry("logo", logo),
            Map.entry(
                "metadata",
                kind.equals("owner")
                    ? escape(values.get("reference"))
                        + " &nbsp;&middot;&nbsp; "
                        + escape(values.get("date"))
                    : escape(values.get("date"))),
            Map.entry("lang", message.getLanguage()),
            Map.entry("brand", escape(settings.brandName())),
            Map.entry("accent", settings.accentColor()),
            Map.entry("preheader", escape(substitute(template.preheader(), values))),
            Map.entry("heading", escapeWithBreaks(heading)),
            Map.entry("body", bodyHtml),
            Map.entry("footer", paragraphs(footer)));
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
                "<div style=\"padding-bottom:20px\">"
                    + escapeWithBreaks(p).replace("\n", "<br>")
                    + "</div>")
        .collect(java.util.stream.Collectors.joining());
  }

  private String escapeWithBreaks(String value) {
    // Native break opportunities work even in clients that discard wrapping CSS.
    // Keep the plain-text alternative untouched, including long URLs.
    return escape(value.replaceAll("(\\S{30})(?=\\S)", "$1\u200B"));
  }

  public record Rendered(String subject, String text, String html) {}
}
