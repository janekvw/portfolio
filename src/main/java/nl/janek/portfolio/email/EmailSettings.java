package nl.janek.portfolio.email;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record EmailSettings(
    @NotNull @PositiveOrZero Long version,
    @NotBlank @Size(max = 80) String brandName,
    @NotBlank @Pattern(regexp = "#[0-9a-fA-F]{6}") String accentColor,
    @NotNull @Size(min = 4, max = 4) List<@NotNull @Valid Template> templates) {
  public record Template(
      @NotBlank @Pattern(regexp = "owner|receipt") String kind,
      @NotBlank @Pattern(regexp = "en|nl") String language,
      @NotBlank @Size(max = 200) String subject,
      @NotBlank @Size(max = 250) String preheader,
      @NotBlank @Size(max = 200) String heading,
      @NotBlank @Size(max = 12000) String body,
      @NotBlank @Size(max = 1000) String footer) {}
}
