package nl.janek.portfolio.howl;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import nl.janek.portfolio.live.LiveClients;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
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
  private static final Logger log = LoggerFactory.getLogger(PackHowls.class);
  private final StringRedisTemplate redis;
  private final LiveClients clients = new LiveClients();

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
    return clients.open();
  }

  /** A howl from Redis, made on any web process: tell every visitor connected to this one. */
  @Override
  public void onMessage(Message message, byte[] pattern) {
    String[] parts = new String(message.getBody(), StandardCharsets.UTF_8).split(" ");
    if (parts.length != 2) return;
    // Both parts came from howl(): a UUID and a number, so the JSON needs no escaping.
    clients.send("howl", "{\"id\":\"%s\",\"total\":%s}".formatted(parts[0], parts[1]));
  }

  public record Howl(UUID id, long total) {}
}
