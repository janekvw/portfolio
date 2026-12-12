package nl.janek.portfolio.canvas;

import java.nio.charset.StandardCharsets;
import nl.janek.portfolio.live.LiveClients;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Shows every placed pixel on the canvases that are open, through Redis to each web process. */
@Component
public class CanvasLive implements MessageListener {
  static final String CHANNEL = "portfolio:canvas";
  static final String REDRAW_CHANNEL = "portfolio:canvas:redraw";
  private static final Logger log = LoggerFactory.getLogger(CanvasLive.class);
  private final StringRedisTemplate redis;
  private final LiveClients clients = new LiveClients();

  public CanvasLive(StringRedisTemplate redis) {
    this.redis = redis;
  }

  /**
   * The id orders pixels on one cell: messages can overtake each other, ids tell which is newer.
   */
  void announce(long id, int x, int y, int color) {
    try {
      redis.convertAndSend(
          CHANNEL, "{\"id\":%d,\"x\":%d,\"y\":%d,\"color\":%d}".formatted(id, x, y, color));
    } catch (RuntimeException error) {
      // The pixel is stored; open pages show it after their next load.
      log.warn("Could not announce pixel {}", id, error);
    }
  }

  /** Moderation can change any number of cells, so open pages fetch the whole picture again. */
  void announceRedraw() {
    try {
      redis.convertAndSend(REDRAW_CHANNEL, "{}");
    } catch (RuntimeException error) {
      log.warn("Could not announce the changed canvas", error);
    }
  }

  SseEmitter open() {
    return clients.open();
  }

  @Override
  public void onMessage(Message message, byte[] pattern) {
    var channel = new String(message.getChannel(), StandardCharsets.UTF_8);
    clients.send(
        REDRAW_CHANNEL.equals(channel) ? "redraw" : "pixel",
        new String(message.getBody(), StandardCharsets.UTF_8));
  }
}
