package nl.janek.portfolio.jobs;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.UUID;

public record BackgroundJob(
    long id,
    JobType type,
    String target,
    String status,
    int attempts,
    int maxAttempts,
    Instant availableAt,
    Instant lockedUntil,
    @JsonIgnore UUID lockToken,
    String lastError,
    Instant createdAt,
    Instant finishedAt) {}
