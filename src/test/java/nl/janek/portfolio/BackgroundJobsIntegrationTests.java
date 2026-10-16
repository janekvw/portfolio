package nl.janek.portfolio;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import nl.janek.portfolio.contact.*;
import nl.janek.portfolio.jobs.*;
import nl.janek.portfolio.journal.*;
import nl.janek.portfolio.media.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "jobs.worker.enabled=false",
      "analytics.flush.enabled=false",
      "journal.publisher.interval-ms=3600000"
    })
@AutoConfigureMockMvc
@Import(PortfolioApplicationTests.DatabaseConfiguration.class)
class BackgroundJobsIntegrationTests {
  @TempDir static Path directory;

  @DynamicPropertySource
  static void storage(DynamicPropertyRegistry registry) {
    registry.add("media.storage.directory", () -> directory.toString());
  }

  @Autowired BackgroundJobs runner;
  @Autowired nl.janek.portfolio.analytics.ReadStatistics statistics;
  @Autowired org.springframework.data.redis.core.StringRedisTemplate redis;
  @Autowired JobQueue queue;
  @Autowired ContactInbox inbox;
  @Autowired ContactMessageRepository messages;
  @Autowired ImageStorage storage;
  @Autowired MediaImageRepository images;
  @Autowired JournalWorkflow workflow;
  @Autowired JournalRepository entries;
  @Autowired JournalSearch search;
  @Autowired JournalDetailCache cache;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformTransactionManager transactions;
  @Autowired List<JobHandler> handlers;
  @Autowired MockMvc mvc;
  @MockitoBean JavaMailSender mail;

  @BeforeEach
  void clear() {
    redis.delete(redis.keys("*"));
    jdbc.update("DELETE FROM content_read_daily");
    jdbc.update("DELETE FROM content_read_batches");
    jdbc.update("DELETE FROM background_jobs");
    jdbc.update("DELETE FROM journal_entries");
    jdbc.update("DELETE FROM project_images");
    jdbc.update("DELETE FROM media_images");
    jdbc.update("DELETE FROM contact_messages");
    reset(mail);
    cache.invalidate();
  }

  private ContactRequest contact(String name) {
    return new ContactRequest(
        name, "visitor@example.test", "A private contact message", "", "test");
  }

  @Test
  void concurrentReadsAreDeduplicatedAndExpiryAllowsAnotherRead() throws Exception {
    var entry = workflow.save(null, story("Public", true, null, null), "owner");
    var session = UUID.randomUUID();
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      var results = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
      for (int i = 0; i < 30; i++)
        results.add(
            workers.submit(
                () ->
                    statistics.record(
                        nl.janek.portfolio.analytics.ReadStatistics.ContentType.JOURNAL,
                        entry.getId(),
                        session)));
      int counted = 0;
      for (var result : results) if (result.get(5, TimeUnit.SECONDS)) counted++;
      assertThat(counted).isEqualTo(1);
    }
    var dedup = redis.keys("{portfolio:reads}:seen:*");
    assertThat(dedup).hasSize(1);
    assertThat(redis.getExpire(dedup.iterator().next())).isBetween(1700L, 1800L);
    redis.expire(dedup.iterator().next(), java.time.Duration.ofSeconds(-1));
    assertThat(
            statistics.record(
                nl.janek.portfolio.analytics.ReadStatistics.ContentType.JOURNAL,
                entry.getId(),
                session))
        .isTrue();
    statistics.flush();
    assertThat(
            statistics.total(
                nl.janek.portfolio.analytics.ReadStatistics.ContentType.JOURNAL, entry.getId()))
        .isEqualTo(2);
    assertThat(statistics.report(7, 0).recent()).isEqualTo(2);
    assertThat(statistics.report(7, 0).daily()).hasSize(7);
  }

  @Test
  void readBatchesAreIdempotentAndRollbackKeepsThemRetryable() {
    var batch = UUID.randomUUID();
    String key = "{portfolio:reads}:batch:" + batch;
    String field = java.time.LocalDate.now(java.time.ZoneOffset.UTC) + "|PROJECT|1";
    redis.opsForHash().put(key, field, "3");
    redis.opsForHash().put(key, "invalid", "1");
    redis.opsForSet().add("{portfolio:reads}:pending", batch.toString());
    assertThatThrownBy(() -> statistics.persistBatch(batch)).isInstanceOf(RuntimeException.class);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM content_read_batches", Long.class))
        .isZero();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM content_read_daily", Long.class)).isZero();
    assertThat(redis.hasKey(key)).isTrue();
    redis.opsForHash().delete(key, "invalid");
    statistics.persistBatch(batch);
    assertThat(jdbc.queryForObject("SELECT sum(reads) FROM content_read_daily", Long.class))
        .isEqualTo(3);
    // Replay a batch whose SQL commit succeeded but whose Redis cleanup was lost.
    redis.opsForHash().put(key, field, "3");
    redis.opsForSet().add("{portfolio:reads}:pending", batch.toString());
    statistics.persistBatch(batch);
    assertThat(jdbc.queryForObject("SELECT sum(reads) FROM content_read_daily", Long.class))
        .isEqualTo(3);
    assertThat(redis.hasKey(key)).isFalse();
  }

  @Test
  void concurrentReadsAndFlushesDoNotLoseOrDoubleCountBatches() throws Exception {
    var entry = workflow.save(null, story("Public", true, null, null), "owner");
    try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
      var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
      for (int i = 0; i < 40; i++) {
        futures.add(
            workers.submit(
                () ->
                    statistics.record(
                        nl.janek.portfolio.analytics.ReadStatistics.ContentType.JOURNAL,
                        entry.getId(),
                        UUID.randomUUID())));
        if (i % 10 == 0) futures.add(workers.submit(statistics::flush));
      }
      for (var future : futures) future.get(10, TimeUnit.SECONDS);
    }
    statistics.flush();
    assertThat(
            statistics.total(
                nl.janek.portfolio.analytics.ReadStatistics.ContentType.JOURNAL, entry.getId()))
        .isEqualTo(40);
  }

  @Test
  void statisticsEndpointsProtectDraftsAndAdminReportsAndExcludeOwnerVisits() throws Exception {
    var draft = workflow.save(null, story("Private", false, null, null), "owner");
    var type = nl.janek.portfolio.analytics.ReadStatistics.ContentType.JOURNAL;
    assertThatThrownBy(() -> statistics.record(type, draft.getId(), UUID.randomUUID()))
        .hasMessageContaining("404");
    mvc.perform(get("/api/reads/JOURNAL/" + draft.getId())).andExpect(status().isNotFound());
    mvc.perform(get("/api/admin/statistics")).andExpect(status().isUnauthorized());
    mvc.perform(
            get("/api/admin/statistics")
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user("visitor")
                        .roles("USER")))
        .andExpect(status().isForbidden());
    var published =
        workflow.save(draft.getId(), story("Live", true, draft.getVersion(), null), "owner");
    String path = "/api/reads/JOURNAL/" + published.getId();
    String body = "{\"session\":\"" + UUID.randomUUID() + "\"}";
    mvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType("application/json")
                .content(body)
                .header("Sec-Fetch-Site", "cross-site"))
        .andExpect(status().isForbidden());
    mvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType("application/json")
                .content(body)
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user("owner")
                        .roles("ADMIN")))
        .andExpect(status().isAccepted());
    assertThat(redis.hasKey("{portfolio:reads}:active")).isFalse();
    mvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType("application/json")
                .content(body))
        .andExpect(status().isAccepted());
    statistics.flush();
    mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
    mvc.perform(
            get("/api/admin/statistics")
                .param("days", "30")
                .with(
                    org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.user("owner")
                        .roles("ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.recent").value(1))
        .andExpect(jsonPath("$.daily.length()").value(30));
    assertThatThrownBy(() -> statistics.report(365, 0)).hasMessageContaining("400");
  }

  private BackgroundJob job() {
    return queue.find(
        jdbc.queryForObject("SELECT id FROM background_jobs ORDER BY id DESC LIMIT 1", Long.class));
  }

  private void run(BackgroundJobs worker) {
    try {
      worker.execute(job().id());
    } catch (RuntimeException failure) {
      if (job().maxAttempts() == 1) worker.terminalFailure(job().id());
      else throw failure;
    }
  }

  private void due(long id) {
    jdbc.update(
        "UPDATE background_jobs SET available_at=CURRENT_TIMESTAMP-INTERVAL '1 minute' WHERE id=?",
        id);
  }

  private byte[] png() throws Exception {
    var out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(80, 40, BufferedImage.TYPE_INT_RGB), "png", out);
    return out.toByteArray();
  }

  private MediaImage upload() throws Exception {
    return storage.upload(
        new MockMultipartFile("file", "sample.png", "image/png", png()), "Image", "Afbeelding");
  }

  private JournalEditRequest story(String body, boolean published, Long version, Instant at) {
    return new JournalEditRequest(
        "job-story",
        "A public story",
        "Introduction",
        body,
        "Een openbaar verhaal",
        "Inleiding",
        "fietsen " + body,
        null,
        published,
        version,
        at);
  }

  @Test
  void contactAndJobRollbackTogether() {
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              inbox.receive(contact("Rollback"));
              assertThat(messages.count()).isEqualTo(1);
              assertThat(queue.page(0).items()).hasSize(2);
              status.setRollbackOnly();
            });
    assertThat(messages.count()).isZero();
    assertThat(queue.page(0).items()).isEmpty();
    verifyNoInteractions(mail);
  }

  @Test
  void uploadsRemainPrivateUntilTheWorkerFinishesAndRollbackRemovesTheSource() throws Exception {
    var image = upload();
    assertThat(image.getProcessingStatus()).isEqualTo("QUEUED");
    assertThat(Files.exists(directory.resolve(image.getId() + ".source"))).isTrue();
    mvc.perform(get(image.getUrl())).andExpect(status().isNotFound());
    run(runner);
    assertThat(images.findById(image.getId()).orElseThrow().isReady()).isTrue();
    assertThat(Files.exists(directory.resolve(image.getId() + ".source"))).isFalse();
    mvc.perform(get(image.getUrl()))
        .andExpect(status().isOk())
        .andExpect(
            header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));
    var rolledBack = new java.util.concurrent.atomic.AtomicReference<UUID>();
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            status -> {
              try {
                rolledBack.set(upload().getId());
              } catch (Exception error) {
                throw new RuntimeException(error);
              }
              status.setRollbackOnly();
            });
    assertThat(images.findById(rolledBack.get())).isEmpty();
    assertThat(Files.exists(directory.resolve(rolledBack.get() + ".source"))).isFalse();
    assertThat(queue.page(0).items()).hasSize(1);
  }

  @Test
  void imageFailureKeepsTheSourceForRetryAndMarksItReadyOnlyOnSuccess() throws Exception {
    var image = upload();
    Files.writeString(directory.resolve(image.getId() + ".source"), "corrupted bytes");
    jdbc.update("UPDATE background_jobs SET max_attempts=1");
    run(runner);
    assertThat(job().status()).isEqualTo("FAILED");
    assertThat(images.findById(image.getId()).orElseThrow().getProcessingStatus())
        .isEqualTo("FAILED");
    assertThat(Files.exists(directory.resolve(image.getId() + ".source"))).isTrue();
    Files.write(directory.resolve(image.getId() + ".source"), png());
    runner.retry(job().id());
    assertThat(images.findById(image.getId()).orElseThrow().getProcessingStatus())
        .isEqualTo("QUEUED");
    run(runner);
    assertThat(job().status()).isEqualTo("SUCCEEDED");
    assertThat(images.findById(image.getId()).orElseThrow().isReady()).isTrue();
  }

  @Test
  void aRolledBackImageJobKeepsItsSourceAndDoesNotPublishPartialResults() throws Exception {
    var image = upload();
    var failingHandler =
        new JobHandler() {
          @Override
          public JobType type() {
            return JobType.IMAGE_VARIANTS;
          }

          @Override
          public void execute(String target) {
            storage.process(UUID.fromString(target));
            throw new IllegalStateException("Simulated failure after writing variants");
          }
        };
    assertThatThrownBy(() -> run(new BackgroundJobs(queue, List.of(failingHandler), transactions)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(job().status()).isEqualTo("PENDING");
    assertThat(images.findById(image.getId()).orElseThrow().getProcessingStatus())
        .isEqualTo("QUEUED");
    assertThat(Files.exists(directory.resolve(image.getId() + ".source"))).isTrue();
    mvc.perform(get(image.getUrl())).andExpect(status().isNotFound());
    due(job().id());
    run(runner);
    assertThat(job().status()).isEqualTo("SUCCEEDED");
    mvc.perform(get(image.getUrl())).andExpect(status().isOk());
  }

  @Test
  void publishingWaitsForReadyImagesWhileDraftsCanBeSaved() throws Exception {
    var image = upload();
    var pending =
        new JournalEditRequest(
            "pending-cover",
            "Title",
            "Summary",
            "Body",
            null,
            null,
            null,
            image.getId(),
            true,
            null,
            null);
    assertThatThrownBy(() -> workflow.save(null, pending, "owner")).hasMessageContaining("400");
    assertThat(entries.count()).isZero();
    var draft =
        workflow.save(
            null,
            new JournalEditRequest(
                "pending-cover",
                "Title",
                "Summary",
                "Body",
                null,
                null,
                null,
                image.getId(),
                false,
                null,
                null),
            "owner");
    mvc.perform(get("/api/media").param("ids", image.getId().toString()))
        .andExpect(content().json("[]"));
    run(runner);
    var published =
        workflow.save(
            draft.getId(),
            new JournalEditRequest(
                "pending-cover",
                "Title",
                "Summary",
                "Body",
                null,
                null,
                null,
                image.getId(),
                true,
                draft.getVersion(),
                null),
            "owner");
    assertThat(published.isPublished()).isTrue();
  }

  @Test
  void searchUsesLiveRevisionsAndCachedDetailsCannotExposeUnpublishedContent() throws Exception {
    var entry = workflow.save(null, story("publicword", true, null, null), "owner");
    mvc.perform(get("/api/journal/job-story")).andExpect(jsonPath("$.body").value("publicword"));
    assertThat(search.find("publicword", Locale.ENGLISH, 0, 6).ids()).isEmpty();
    run(runner);
    assertThat(search.find("publicword", Locale.ENGLISH, 0, 6).ids())
        .containsExactly(entry.getId());
    assertThat(search.find("fietsen", Locale.forLanguageTag("nl"), 0, 6).ids())
        .containsExactly(entry.getId());
    mvc.perform(get("/api/journal").param("q", "publicword"))
        .andExpect(jsonPath("$.items[0].slug").value("job-story"))
        .andExpect(jsonPath("$.items[0].body").doesNotExist());
    var draft =
        workflow.save(
            entry.getId(), story("draftsecret", false, entry.getVersion(), null), "owner");
    mvc.perform(get("/api/journal/job-story")).andExpect(jsonPath("$.body").value("publicword"));
    assertThat(search.find("draftsecret", Locale.ENGLISH, 0, 6).ids()).isEmpty();
    var live =
        workflow.save(entry.getId(), story("updatedword", true, draft.getVersion(), null), "owner");
    mvc.perform(get("/api/journal/job-story")).andExpect(jsonPath("$.body").value("updatedword"));
    assertThat(search.find("publicword", Locale.ENGLISH, 0, 6).ids()).isEmpty();
    run(runner);
    assertThat(search.find("updatedword", Locale.ENGLISH, 0, 6).ids())
        .containsExactly(entry.getId());
    workflow.changeVisibility(entry.getId(), live.getVersion(), true);
    mvc.perform(get("/api/journal/job-story")).andExpect(status().isNotFound());
    assertThat(search.find("updatedword", Locale.ENGLISH, 0, 6).ids()).isEmpty();
    run(runner);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM journal_search_documents", Long.class))
        .isZero();
  }

  @Test
  void coalescedPublicationJobsIndexTheLatestStateAndSchedulingAlsoQueuesTheWork() {
    var first = workflow.save(null, story("outdatedword", true, null, null), "owner");
    var second =
        workflow.save(first.getId(), story("latestword", true, first.getVersion(), null), "owner");
    assertThat(queue.page(0).items()).hasSize(1);
    run(runner);
    assertThat(search.find("latestword", Locale.ENGLISH, 0, 6).ids())
        .containsExactly(first.getId());
    assertThat(search.find("outdatedword", Locale.ENGLISH, 0, 6).ids()).isEmpty();
    var scheduled =
        workflow.save(
            second.getId(),
            story("scheduledword", false, second.getVersion(), Instant.now().plusSeconds(60)),
            "owner");
    workflow.publishDue(Instant.now().plusSeconds(120));
    assertThat(queue.page(0).items()).hasSize(2);
    run(runner);
    assertThat(search.find("scheduledword", Locale.ENGLISH, 0, 6).ids())
        .containsExactly(scheduled.getId());
    workflow.delete(
        scheduled.getId(), entries.findById(scheduled.getId()).orElseThrow().getVersion());
    run(runner);
    assertThat(search.find("scheduledword", Locale.ENGLISH, 0, 6).ids()).isEmpty();
  }
}
