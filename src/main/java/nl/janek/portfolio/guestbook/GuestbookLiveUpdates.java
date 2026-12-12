package nl.janek.portfolio.guestbook;

import nl.janek.portfolio.live.LiveClients;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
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
  private static final Logger log = LoggerFactory.getLogger(GuestbookLiveUpdates.class);
  private final StringRedisTemplate redis;
  private final LiveClients clients = new LiveClients();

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
    return clients.open();
  }

  /** A message from Redis: tell every visitor connected to this process. */
  @Override
  public void onMessage(Message message, byte[] pattern) {
    clients.send("changed", "guestbook");
  }
}
