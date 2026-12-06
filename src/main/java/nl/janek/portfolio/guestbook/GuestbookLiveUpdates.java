package nl.janek.portfolio.guestbook;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Pushes guestbook changes to open pages with Server-Sent Events.
 *
 * <p>The spam check runs in the worker process, while visitors are connected to a web process. A
 * change therefore travels through Redis: the process that made it publishes on a channel after its
 * transaction commits, and every web process forwards the message to its own visitors.
 */
@Component
public class GuestbookLiveUpdates implements MessageListener {
  static final String CHANNEL = "portfolio:guestbook";
  // Bounds open connections per process; the count may briefly exceed it under a race.
  static final int MAX_CLIENTS = 200;
  // Closing now and then lets the browser reconnect, which also drops connections a proxy lost.
  static final Duration TIMEOUT = Duration.ofMinutes(5);
  private static final Logger log = LoggerFactory.getLogger(GuestbookLiveUpdates.class);
  private final StringRedisTemplate redis;
  private final Set<SseEmitter> clients = ConcurrentHashMap.newKeySet();

  public GuestbookLiveUpdates(StringRedisTemplate redis) {
    this.redis = redis;
  }

  /**
   * Runs only after the change committed, so a page never reloads for a change that was rolled
   * back. A failure here must not fail the moderation or the job: pages still catch up on reload.
   */
  @TransactionalEventListener
  public void changed(GuestbookChanged event) {
    try {
      redis.convertAndSend(CHANNEL, Long.toString(event.entryId()));
    } catch (RuntimeException error) {
      log.warn("Could not announce guestbook change {}", event.entryId(), error);
    }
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
      // The first bytes confirm the connection; reconnect after 3 seconds when it closes.
      emitter.send(SseEmitter.event().reconnectTime(3000).comment("connected"));
    } catch (IOException error) {
      clients.remove(emitter);
    }
    return emitter;
  }

  int clientCount() {
    return clients.size();
  }

  /** A message from Redis: tell every visitor connected to this process. */
  @Override
  public void onMessage(Message message, byte[] pattern) {
    for (var client : clients) {
      try {
        client.send(SseEmitter.event().name("changed").data("guestbook"));
      } catch (IOException | IllegalStateException gone) {
        // The visitor left; the container reports completion, this just stops early.
        clients.remove(client);
      }
    }
  }
}
