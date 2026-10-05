package nl.janek.portfolio.project;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record ProjectEditRequest(
    @NotBlank @Size(max = 255) String title,
    @NotBlank @Size(max = 10000) String description,
    @NotNull @Size(max = 30) List<@NotBlank @Size(max = 100) String> technologies,
    @Size(max = 20000) String challenge,
    @Size(max = 20000) String approach,
    @Size(max = 20000) String outcome,
    @Size(max = 255) String titleNl,
    @Size(max = 10000) String descriptionNl,
    @Size(max = 20000) String challengeNl,
    @Size(max = 20000) String approachNl,
    @Size(max = 20000) String outcomeNl,
    @Size(max = 8) List<@NotNull UUID> imageIds) {}
