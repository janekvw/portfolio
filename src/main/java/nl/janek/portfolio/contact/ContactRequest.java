package nl.janek.portfolio.contact;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ContactRequest(
        @NotBlank(message = "{contact.name.required}")
        @Size(max = 100, message = "{contact.name.size}") String name,
        @NotBlank(message = "{contact.email.required}")
        @Email(message = "{contact.email.invalid}")
        @Size(max = 254, message = "{contact.email.size}") String email,
        @NotBlank(message = "{contact.message.required}")
        @Size(max = 5000, message = "{contact.message.size}") String message,
        @Size(max = 200, message = "{contact.website.size}") String website,
        @NotBlank(message = "{contact.captcha.required}")
        @Size(max = 2048, message = "{contact.captcha.size}") String captchaToken) {

    public ContactRequest {
        name = name == null ? null : name.strip();
        email = email == null ? null : email.strip();
        message = message == null ? null : message.strip();
    }
}
