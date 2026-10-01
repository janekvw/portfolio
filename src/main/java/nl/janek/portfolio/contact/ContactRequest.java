package nl.janek.portfolio.contact;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ContactRequest(
        @NotBlank(message = "Please enter your name.")
        @Size(max = 100, message = "Use at most 100 characters for your name.") String name,
        @NotBlank(message = "Please enter your email address.")
        @Email(message = "Please enter a valid email address.")
        @Size(max = 254, message = "Use at most 254 characters for your email address.") String email,
        @NotBlank(message = "Please enter a message.")
        @Size(max = 5000, message = "Use at most 5000 characters for your message.") String message,
        @Size(max = 200) String website,
        @NotBlank(message = "Please complete the verification.")
        @Size(max = 2048) String captchaToken) {

    public ContactRequest {
        name = name == null ? null : name.strip();
        email = email == null ? null : email.strip();
        message = message == null ? null : message.strip();
    }
}
