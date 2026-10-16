package nl.janek.portfolio.jobs;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class JobRunrConfigurationTests {
  @Test
  void enabledDashboardRequiresCredentials() {
    var configuration = new JobRunrConfiguration();
    assertThatThrownBy(() -> configuration.dashboardWebServerConfiguration(8000, "owner", ""))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> configuration.dashboardWebServerConfiguration(8000, "", "password"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
