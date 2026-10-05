package nl.janek.portfolio.journal;

import jakarta.validation.constraints.*;
import java.util.UUID;

public record JournalEditRequest(
    @NotBlank @Size(max = 160) @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*") String slug,
    @NotBlank @Size(max = 255) String title,
    @NotBlank @Size(max = 2000) String summary,
    @NotBlank @Size(max = 100000) String body,
    @Size(max = 255) String titleNl,
    @Size(max = 2000) String summaryNl,
    @Size(max = 100000) String bodyNl,
    UUID coverId,
    boolean published) {}
