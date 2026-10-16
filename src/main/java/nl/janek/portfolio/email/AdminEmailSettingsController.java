package nl.janek.portfolio.email;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import nl.janek.portfolio.contact.ContactMessage;
import nl.janek.portfolio.contact.ContactRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/settings/email")
public class AdminEmailSettingsController {
  private final EmailSettingsService settings;
  private final EmailRenderer renderer;

  public AdminEmailSettingsController(EmailSettingsService settings, EmailRenderer renderer) {
    this.settings = settings;
    this.renderer = renderer;
  }

  @GetMapping
  public EmailSettings get() {
    return settings.get();
  }

  @PutMapping
  public EmailSettings save(@Valid @RequestBody EmailSettings request) {
    return settings.save(request);
  }

  @PostMapping("/preview")
  public EmailRenderer.Rendered preview(@Valid @RequestBody Preview request) {
    var sample =
        new ContactMessage(
            new ContactRequest(
                request.name(),
                "alex@example.test",
                "Hello! I would love to talk about a project.\nCould we get in touch?",
                "",
                "preview"),
            Locale.forLanguageTag(request.language()));
    return renderer.render(request.settings(), request.kind(), sample);
  }

  public record Preview(
      @NotNull @Valid EmailSettings settings,
      @NotBlank @Pattern(regexp = "owner|receipt") String kind,
      @NotBlank @Pattern(regexp = "en|nl") String language,
      @NotBlank @Size(max = 100) String name) {}

  @ExceptionHandler(EmailTemplateException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, Object> invalidTemplate(EmailTemplateException failure) {
    return Map.of("errors", failure.errors());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, Object> invalidFields(MethodArgumentNotValidException failure) {
    var errors = new LinkedHashMap<String, String>();
    failure
        .getBindingResult()
        .getFieldErrors()
        .forEach(e -> errors.putIfAbsent(e.getField(), e.getDefaultMessage()));
    return Map.of("errors", errors);
  }
}
