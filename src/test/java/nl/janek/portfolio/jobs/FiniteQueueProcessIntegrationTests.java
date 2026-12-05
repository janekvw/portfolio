package nl.janek.portfolio.jobs;

import static org.assertj.core.api.Assertions.*;

import java.io.File;
import java.net.URI;
import java.net.URLClassLoader;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.jar.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** Runs the real main method in child JVMs: a closed context alone does not prove process exit. */
class FiniteQueueProcessIntegrationTests {
  @Test
  void finiteCommandsExitOnEmptySuccessReplayAndBrokerFailure() throws Exception {
    String key = Base64.getEncoder().encodeToString(new byte[32]);
    try (var database =
            new PostgreSQLContainer("postgres:18")
                .withLabel("portfolio.check", "finite-postgres")
                .withCreateContainerCmdModifier(
                    cmd ->
                        cmd.getHostConfig()
                            .withMemory(384L * 1024 * 1024)
                            .withMemorySwap(384L * 1024 * 1024)
                            .withNanoCPUs(1_000_000_000L));
        var azurite =
            new GenericContainer<>("mcr.microsoft.com/azure-storage/azurite:3.35.0")
                .withLabel("portfolio.check", "finite-azurite")
                .withEnv("AZURITE_ACCOUNTS", "portfolio:" + key)
                .withCommand("azurite-queue", "--queueHost", "0.0.0.0", "--skipApiVersionCheck")
                .withCreateContainerCmdModifier(
                    cmd ->
                        cmd.getHostConfig()
                            .withMemory(256L * 1024 * 1024)
                            .withMemorySwap(256L * 1024 * 1024)
                            .withNanoCPUs(500_000_000L))
                .withExposedPorts(10001);
        var mailpit =
            new GenericContainer<>("axllent/mailpit:v1.27")
                .withLabel("portfolio.check", "finite-mailpit")
                .withCommand("--smtp-disable-rdns")
                .withCreateContainerCmdModifier(
                    cmd ->
                        cmd.getHostConfig()
                            .withMemory(128L * 1024 * 1024)
                            .withMemorySwap(128L * 1024 * 1024)
                            .withNanoCPUs(500_000_000L))
                .withExposedPorts(1025, 8025)) {
      database.start();
      azurite.start();
      mailpit.start();
      String connection =
          "DefaultEndpointsProtocol=http;AccountName=portfolio;AccountKey="
              + key
              + ";QueueEndpoint=http://"
              + azurite.getHost()
              + ":"
              + azurite.getMappedPort(10001)
              + "/portfolio;";
      var environment =
          Map.of(
              "DB_URL",
              database.getJdbcUrl(),
              "DB_USERNAME",
              database.getUsername(),
              "DB_PASSWORD",
              database.getPassword(),
              "JOBS_QUEUE_CONNECTION_STRING",
              connection,
              "JOBS_QUEUE_NAME",
              "process-test",
              "MAIL_HOST",
              mailpit.getHost(),
              "MAIL_PORT",
              mailpit.getMappedPort(1025).toString());
      Path directory = Files.createTempDirectory(Path.of("target"), "finite-queue-");
      Path launcher = launcher(directory);

      run(launcher, directory, "queue-init", "initialize", environment, true);
      run(launcher, directory, "queue-worker", "empty", environment, true);

      var jdbc =
          new JdbcTemplate(
              new DriverManagerDataSource(
                  database.getJdbcUrl(), database.getUsername(), database.getPassword()));
      long contact =
          jdbc.queryForObject(
              """
          INSERT INTO contact_messages(name,email,message,created_at,language)
          VALUES ('Process test','visitor@example.test','Local process check',CURRENT_TIMESTAMP,'en')
          RETURNING id
          """,
              Long.class);
      var signal =
          jdbc.queryForObject(
              """
          INSERT INTO background_jobs(type,target,delivery_mode)
          VALUES ('CONTACT_EMAIL',?,'storage-queue') RETURNING id,jobrunr_id
          """,
              (rs, n) -> new JobSignal(rs.getLong("id"), rs.getObject("jobrunr_id", UUID.class)),
              Long.toString(contact));
      run(launcher, directory, "queue-reconcile", "reconcile", environment, true);
      run(launcher, directory, "queue-worker", "delivery", environment, true);
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM background_jobs WHERE id=?", String.class, signal.id()))
          .isEqualTo("SUCCEEDED");
      assertThat(
              jdbc.queryForObject(
                  "SELECT notified_at IS NOT NULL FROM contact_messages WHERE id=?",
                  Boolean.class,
                  contact))
          .isTrue();
      var messages = new StorageJobMessages(connection, "process-test");
      assertThat(messages.receive()).isEmpty();
      messages.send(signal);
      run(launcher, directory, "queue-worker", "replay", environment, true);
      assertThat(messages.receive()).isEmpty();
      try (var http = HttpClient.newHttpClient()) {
        var response =
            http.send(
                HttpRequest.newBuilder(
                        URI.create(
                            "http://"
                                + mailpit.getHost()
                                + ":"
                                + mailpit.getMappedPort(8025)
                                + "/api/v1/messages"))
                    .timeout(Duration.ofSeconds(5))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonMapper.builder().build().readTree(response.body()).path("total").asInt())
            .isEqualTo(1);
      }
      azurite.stop();
      run(launcher, directory, "queue-worker", "broker-failure", environment, false);
    }
  }

  private Path launcher(Path directory) throws Exception {
    var manifest = new Manifest();
    manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
    manifest
        .getMainAttributes()
        .put(Attributes.Name.MAIN_CLASS, "nl.janek.portfolio.PortfolioApplication");
    var paths = new LinkedHashSet<Path>();
    String classpath = System.getProperty("surefire.test.class.path");
    if (classpath != null) {
      Arrays.stream(classpath.split(java.util.regex.Pattern.quote(File.pathSeparator)))
          .map(Path::of)
          .forEach(paths::add);
    } else if (getClass().getClassLoader() instanceof URLClassLoader loader) {
      for (var url : loader.getURLs()) {
        if (url.getProtocol().equals("file")) paths.add(Path.of(url.toURI()));
      }
    } else {
      throw new IllegalStateException("Cannot determine application classpath for process check");
    }
    Path testClasses = Path.of("target", "test-classes").toAbsolutePath().normalize();
    var entries =
        paths.stream()
            .filter(path -> !path.toAbsolutePath().normalize().equals(testClasses))
            .map(path -> path.toUri().toASCIIString())
            .toList();
    manifest.getMainAttributes().put(Attributes.Name.CLASS_PATH, String.join(" ", entries));
    Path launcher = directory.resolve("classpath.jar");
    try (var output = new JarOutputStream(Files.newOutputStream(launcher), manifest)) {
      // A manifest classpath avoids the Windows command-line length limit.
    }
    return launcher;
  }

  private void run(
      Path launcher,
      Path directory,
      String profile,
      String label,
      Map<String, String> environment,
      boolean successful)
      throws Exception {
    Path log = directory.resolve(label + ".log");
    String executable =
        Path.of(
                System.getProperty("java.home"),
                "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java")
            .toString();
    var builder =
        new ProcessBuilder(
            executable,
            "-Xmx192m",
            "-XX:ActiveProcessorCount=2",
            "-Dspring.devtools.restart.enabled=false",
            "-Dspring.devtools.livereload.enabled=false",
            "-jar",
            launcher.toAbsolutePath().toString(),
            "--spring.profiles.active=" + profile,
            "--logging.level.root=WARN",
            "--spring.mail.properties.mail.smtp.auth=false",
            "--spring.mail.properties.mail.smtp.starttls.enable=false");
    builder.environment().putAll(environment);
    var process = builder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
    try {
      boolean exited = process.waitFor(60, TimeUnit.SECONDS);
      assertThat(exited).as("%s exits without being killed; log: %s", label, log).isTrue();
      if (successful) assertThat(process.exitValue()).as(Files.readString(log)).isZero();
      else assertThat(process.exitValue()).as(Files.readString(log)).isNotZero();
    } finally {
      if (process.isAlive()) {
        process.destroyForcibly();
        process.waitFor(10, TimeUnit.SECONDS);
      }
    }
  }
}
