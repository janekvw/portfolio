package nl.janek.portfolio.jobs;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The web-only process must not register any periodic application tasks. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
    name = "jobs.scheduling.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class BackgroundScheduling {}
