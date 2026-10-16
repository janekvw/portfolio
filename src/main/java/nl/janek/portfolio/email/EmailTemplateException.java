package nl.janek.portfolio.email;

import java.util.Map;

public class EmailTemplateException extends RuntimeException {
  private final Map<String, String> errors;

  public EmailTemplateException(Map<String, String> errors) {
    super("Please check the email template.");
    this.errors = Map.copyOf(errors);
  }

  public Map<String, String> errors() {
    return errors;
  }
}
