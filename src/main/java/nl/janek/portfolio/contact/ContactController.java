package nl.janek.portfolio.contact;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.validation.Valid;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ContactController {
    private final ContactMessageRepository messages;
    private final ContactCaptcha captcha;
    private final ContactNotification notification;

    public ContactController(ContactMessageRepository messages, ContactCaptcha captcha, ContactNotification notification) {
        this.messages = messages;
        this.captcha = captcha;
        this.notification = notification;
    }

    @PostMapping("/api/contact")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> store(@Valid @RequestBody ContactRequest request) {
        if (request.website() != null && !request.website().isBlank()) {
            return Map.of("message", "Your message has been received.");
        }
        if (!captcha.verify(request.captchaToken())) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Please complete the verification again.");
        }
        ContactMessage message = new ContactMessage(request);
        messages.saveAndFlush(message);
        notification.send(message);
        return Map.of("message", "Your message has been received.");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, Object> invalidFields(MethodArgumentNotValidException exception) {
        Map<String, String> errors = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(error ->
                errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return Map.of("message", "Please check your details.", "errors", errors);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> unreadableRequest() {
        return Map.of("message", "Please provide a valid contact message.");
    }

    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> storageUnavailable() {
        return Map.of("message", "We could not save your message. Please try again later.");
    }
}
