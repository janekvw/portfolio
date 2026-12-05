package nl.janek.portfolio.chat;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Admission is shared across tabs and bounded even when callers rotate addresses. */
@Component
public class ChatRateLimitFilter extends OncePerRequestFilter {
  private static final int MAX_BODY = 8192;
  private final Clock clock;
  private final Map<String, Window> clients = new HashMap<>();
  private final Window global = new Window();

  public ChatRateLimitFilter() {
    this(Clock.systemUTC());
  }

  ChatRateLimitFilter(Clock clock) {
    this.clock = clock;
  }

  private static class Window {
    long start, burstStart;
    int count, burstCount, active;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !request.getMethod().equals("POST")
        || !(request.getServletPath().equals("/api/chat")
            || request.getRequestURI().equals(request.getContextPath() + "/api/chat"));
  }

  private synchronized Window admit(String address) {
    long now = clock.millis();
    if (now - global.start >= 60_000) {
      global.start = now;
      global.count = 0;
    }
    // Reject before allocating state for a new address.
    if (global.active >= 4 || global.count >= 60) return null;
    clients
        .entrySet()
        .removeIf(entry -> entry.getValue().active == 0 && now - entry.getValue().start >= 600_000);
    Window client = clients.get(address);
    if (client == null) {
      // Fail closed at capacity rather than evicting a caller's quota.
      if (clients.size() >= 10_000) return null;
      client = new Window();
      client.start = now;
      clients.put(address, client);
    }
    if (now - client.burstStart >= 10_000) {
      client.burstStart = now;
      client.burstCount = 0;
    }
    if (client.active >= 1
        || global.active >= 4
        || client.count >= 16
        || client.burstCount >= 3
        || global.count >= 60) return null;
    client.count++;
    client.burstCount++;
    client.active++;
    global.count++;
    global.active++;
    return client;
  }

  private synchronized void release(Window client) {
    client.active--;
    global.active--;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    response.setHeader("Cache-Control", "no-store");
    Window client = admit(request.getRemoteAddr());
    if (client == null) {
      response.setStatus(429);
      response.setHeader("Retry-After", "600");
      response.setContentType("application/json");
      response.getWriter().write("{\"message\":\"Too many chat messages. Try again later.\"}");
      return;
    }
    try {
      if (request.getContentLengthLong() > MAX_BODY) {
        response.sendError(413);
        return;
      }
      byte[] body = request.getInputStream().readNBytes(MAX_BODY + 1);
      if (body.length > MAX_BODY) {
        response.sendError(413);
        return;
      }
      chain.doFilter(
          new HttpServletRequestWrapper(request) {
            @Override
            public ServletInputStream getInputStream() {
              var input = new ByteArrayInputStream(body);
              return new ServletInputStream() {
                @Override
                public int read() {
                  return input.read();
                }

                @Override
                public int read(byte[] b, int off, int len) {
                  return input.read(b, off, len);
                }

                @Override
                public boolean isFinished() {
                  return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                  return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                  throw new UnsupportedOperationException("Synchronous chat body");
                }
              };
            }

            @Override
            public BufferedReader getReader() {
              return new BufferedReader(
                  new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
            }
          },
          response);
    } finally {
      release(client);
    }
  }
}
