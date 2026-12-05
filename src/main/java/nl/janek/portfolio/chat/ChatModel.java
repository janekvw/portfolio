package nl.janek.portfolio.chat;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ChatModel {
  private final HttpClient client;
  private final URI endpoint;
  private final Duration deadline;
  private final JsonMapper json = JsonMapper.builder().build();
  private final boolean enabled;

  @Autowired
  public ChatModel(
      @Value("${chat.model.url:http://localhost:8081}") String url,
      @Value("${chat.model.enabled:true}") boolean enabled) {
    this(url, enabled, Duration.ofSeconds(12));
  }

  ChatModel(String url, boolean enabled, Duration deadline) {
    client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    endpoint = URI.create(url + "/classify");
    this.deadline = deadline;
    this.enabled = enabled;
  }

  public Optional<Integer> reply(List<String> facts, String language, ChatRequest request) {
    if (!enabled) return Optional.empty();
    CompletableFuture<HttpResponse<byte[]>> call = null;
    try {
      var payload =
          json.writeValueAsBytes(
              Map.of("facts", facts, "language", language, "message", request.message()));
      var httpRequest =
          HttpRequest.newBuilder(endpoint)
              .timeout(deadline)
              .header("Content-Type", "application/json")
              .POST(HttpRequest.BodyPublishers.ofByteArray(payload))
              .build();
      call = client.sendAsync(httpRequest, info -> new LimitedBody());
      // Future completion includes the entire response body, not just response headers.
      var response = call.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
      if (response.statusCode() != 200) return Optional.empty();
      var result = json.readTree(response.body());
      if (result == null || !result.isObject()) return Optional.empty();
      var selected = result.path("fact");
      if (!selected.isInt()) return Optional.empty();
      int index = selected.intValue();
      return index >= -1 && index < facts.size() ? Optional.of(index) : Optional.empty();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    } catch (ExecutionException | TimeoutException | tools.jackson.core.JacksonException error) {
      // Offline/loading models never prevent visitors from using the site guide.
      return Optional.empty();
    } finally {
      if (call != null && !call.isDone()) call.cancel(true);
    }
  }

  /** Cancel a malformed/oversized upstream reply before allocating an unbounded body. */
  private static class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
    private final CompletableFuture<byte[]> result = new CompletableFuture<>();
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private Flow.Subscription subscription;

    @Override
    public CompletionStage<byte[]> getBody() {
      return result;
    }

    @Override
    public void onSubscribe(Flow.Subscription value) {
      subscription = value;
      value.request(1);
    }

    @Override
    public void onNext(List<ByteBuffer> buffers) {
      for (var buffer : buffers) {
        if (buffer.remaining() > 16_384 - bytes.size()) {
          subscription.cancel();
          result.completeExceptionally(new IllegalStateException("Oversized model response"));
          return;
        }
        byte[] part = new byte[buffer.remaining()];
        buffer.get(part);
        bytes.writeBytes(part);
      }
      subscription.request(1);
    }

    @Override
    public void onError(Throwable error) {
      result.completeExceptionally(error);
    }

    @Override
    public void onComplete() {
      result.complete(bytes.toByteArray());
    }
  }
}
