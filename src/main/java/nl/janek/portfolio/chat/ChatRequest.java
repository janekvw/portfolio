package nl.janek.portfolio.chat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record ChatRequest(
    @NotBlank @Size(max = 600) String message,
    @NotNull @Size(max = 4) List<@NotNull @Valid Turn> history) {
  public record Turn(
      @NotNull @Pattern(regexp = "user|assistant") String role,
      @NotBlank @Size(max = 400) String content) {}
}
