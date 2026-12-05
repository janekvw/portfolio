package nl.janek.portfolio.chat;

import static org.assertj.core.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ChatModelTests {
  @Test
  void stalledResponseBodyHasAnAbsoluteDeadline() throws Exception {
    var release = new java.util.concurrent.CountDownLatch(1);
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/classify",
        exchange -> {
          exchange.getRequestBody().readAllBytes();
          exchange.sendResponseHeaders(200, 0);
          exchange.getResponseBody().write('{');
          exchange.getResponseBody().flush();
          try {
            release.await(3, java.util.concurrent.TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          } finally {
            exchange.close();
          }
        });
    server.start();
    try {
      var model =
          new ChatModel(
              "http://127.0.0.1:" + server.getAddress().getPort(),
              true,
              java.time.Duration.ofMillis(250));
      long start = System.nanoTime();
      assertThat(model.reply(List.of("Fact"), "en", new ChatRequest("Hi", List.of()))).isEmpty();
      assertThat(java.time.Duration.ofNanos(System.nanoTime() - start))
          .isLessThan(java.time.Duration.ofSeconds(2));
    } finally {
      release.countDown();
      server.stop(0);
    }
  }

  @Test
  void oversizedModelResponsesAreRejected() throws Exception {
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/classify",
        exchange -> {
          exchange.getRequestBody().readAllBytes();
          byte[] body = new byte[16_385];
          exchange.sendResponseHeaders(200, body.length);
          try (var output = exchange.getResponseBody()) {
            output.write(body);
          }
        });
    server.start();
    try {
      var model = new ChatModel("http://127.0.0.1:" + server.getAddress().getPort(), true);
      assertThat(model.reply(List.of("Fact"), "en", new ChatRequest("Hi", List.of()))).isEmpty();
    } finally {
      server.stop(0);
    }
  }

  @Test
  void sendsOnlyTheQuestionAndApprovedFactsToTheClassifier() throws Exception {
    var requestBody = new AtomicReference<String>();
    var selection = new AtomicReference<>("{\"fact\":0}");
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/classify",
        exchange -> {
          requestBody.set(
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          byte[] response = selection.get().getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, response.length);
          try (var output = exchange.getResponseBody()) {
            output.write(response);
          }
        });
    server.start();
    try {
      var model = new ChatModel("http://127.0.0.1:" + server.getAddress().getPort(), true);
      assertThat(
              model.reply(
                  List.of("Janek works with Laravel."),
                  "en",
                  new ChatRequest("Tell me a fact", List.of())))
          .contains(0);
      var sent = JsonMapper.builder().build().readTree(requestBody.get());
      assertThat(sent.path("facts").path(0).asText()).isEqualTo("Janek works with Laravel.");
      assertThat(sent.path("message").asText()).isEqualTo("Tell me a fact");
      assertThat(sent.path("language").asText()).isEqualTo("en");
      assertThat(sent.has("history")).isFalse();
      assertThat(sent.has("messages")).isFalse();
      selection.set("{\"fact\":-1}");
      assertThat(
              model.reply(List.of("Verified fact"), "en", new ChatRequest("Birthday?", List.of())))
          .contains(-1);
      for (String invalid :
          List.of("Janek loves puzzles.", "{\"fact\":100}", "{\"fact\":\"0\"}", "{}")) {
        selection.set(invalid);
        assertThat(model.reply(List.of("Verified fact"), "en", new ChatRequest("Hi", List.of())))
            .isEmpty();
      }
    } finally {
      server.stop(0);
    }
  }

  @Test
  void stoppedOrDisabledModelsFallBack() {
    var request = new ChatRequest("Hi", List.of());
    assertThat(new ChatModel("http://127.0.0.1:1", true).reply(List.of("Facts"), "en", request))
        .isEmpty();
    assertThat(new ChatModel("http://127.0.0.1:1", false).reply(List.of("Facts"), "en", request))
        .isEmpty();
  }
}
