package nl.janek.portfolio.live;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The visitors connected to this process for one live feature, over Server-Sent Events. Each
 * feature keeps its own instance; messages reach every process through a Redis channel.
 */
public class LiveClients {
  // Bounds open connections per process; the count may briefly exceed it under a race.
  static final int MAX_CLIENTS = 200;
  // Closing now and then lets the browser reconnect, which also drops connections a proxy lost.
  static final Duration TIMEOUT = Duration.ofMinutes(5);
  private final Set<SseEmitter> clients = ConcurrentHashMap.newKeySet();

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

  public void send(String event, String data) {
    for (var client : clients) {
      try {
        client.send(SseEmitter.event().name(event).data(data));
      } catch (IOException | IllegalStateException gone) {
        // The visitor left; the container reports completion, this just stops early.
        clients.remove(client);
      }
    }
  }
}
