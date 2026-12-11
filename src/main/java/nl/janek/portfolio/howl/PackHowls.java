package nl.janek.portfolio.howl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Counts how often visitors made the wolf howl, and tells open home pages about every howl.
 *
 * <p>The total is one Redis counter. {@code INCR} is atomic: Redis runs commands one at a time, so
 * simultaneous howls each get their own number and none is lost. Reading the value, adding one in
 * Java and writing it back would lose howls whenever two requests read the same value.
 *
 * <p>Like the guestbook's live updates, a howl travels through Redis publish/subscribe so every web
 * process can pass it on to the visitors connected to it.
 */
@Component
public class PackHowls implements MessageListener {
  static final String TOTAL = "portfolio:howls:total";
  static final String CHANNEL = "portfolio:howls";
  // Bounds open connections per process; the count may briefly exceed it under a race.
  static final int MAX_CLIENTS = 200;
  // Closing now and then lets the browser reconnect, which also drops connections a proxy lost.
  static final Duration TIMEOUT = Duration.ofMinutes(5);
  private static final Logger log = LoggerFactory.getLogger(PackHowls.class);
  private final StringRedisTemplate redis;
  private final Set<SseEmitter> clients = ConcurrentHashMap.newKeySet();

  public PackHowls(StringRedisTemplate redis) {
    this.redis = redis;
  }

  public long total() {
    String value = redis.opsForValue().get(TOTAL);
    return value == null ? 0 : Long.parseLong(value);
  }

  /**
   * Counts one howl. The browser chose the id, so it recognises its own howl when the live event
   * arrives, even if that event is faster than this response.
   */
  public Howl howl(UUID id) {
    long total = redis.opsForValue().increment(TOTAL);
    try {
      redis.convertAndSend(CHANNEL, id + " " + total);
    } catch (RuntimeException error) {
      // The howl is counted; open pages catch up with the total on their next howl or visit.
      log.warn("Could not announce howl {}", total, error);
    }
    return new Howl(id, total);
  }

  public SseEmitter open() {
    if (clients.size() >= MAX_CLIENTS)
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    var emitter = new SseEmitter(TIMEOUT.toMillis());
    clients.add(emitter);
    emitter.onCompletion(() -> clients.remove(emitter));
    emitter.onTimeout(emitter::complete);
    emitter.onError(error -> clients.remove(emitter));
    try {
      emitter.send(SseEmitter.event().reconnectTime(3000).comment("connected"));
    } catch (IOException error) {
      clients.remove(emitter);
    }
    return emitter;
  }

  /** A howl from Redis, made on any web process: tell every visitor connected to this one. */
  @Override
  public void onMessage(Message message, byte[] pattern) {
    String[] parts = new String(message.getBody(), StandardCharsets.UTF_8).split(" ");
    if (parts.length != 2) return;
    // Both parts came from howl(): a UUID and a number, so the JSON needs no escaping.
    String data = "{\"id\":\"%s\",\"total\":%s}".formatted(parts[0], parts[1]);
    for (var client : clients) {
      try {
        client.send(SseEmitter.event().name("howl").data(data));
      } catch (IOException | IllegalStateException gone) {
        clients.remove(client);
      }
    }
  }

  public record Howl(UUID id, long total) {}
}
