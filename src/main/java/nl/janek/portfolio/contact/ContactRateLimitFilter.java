package nl.janek.portfolio.contact;

import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ContactRateLimitFilter extends OncePerRequestFilter {
    private final Map<String, Window> attempts = new HashMap<>();
    private final Clock clock;
    private static final long WINDOW_MS = 15 * 60 * 1000;

    public ContactRateLimitFilter() { this(Clock.systemUTC()); }
    ContactRateLimitFilter(Clock clock) { this.clock = clock; }

    // Bounded storage and synchronized updates prevent memory growth and racing requests.
    synchronized long retryAfter(String address) {
        long now = clock.millis();
        attempts.entrySet().removeIf(entry -> entry.getValue().expires <= now);
        Window window = attempts.get(address);
        if (window == null) {
            if (attempts.size() >= 10000) return 60;
            window = new Window(now + WINDOW_MS);
            attempts.put(address, window);
        }
        if (window.count >= 5) return Math.max(1, (window.expires - now + 999) / 1000);
        window.count++;
        return 0;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !"/api/contact".equals(request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        long seconds = retryAfter(request.getRemoteAddr());
        if (seconds > 0) {
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(seconds));
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Too many attempts. Please try again later.\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static class Window {
        final long expires;
        int count;
        Window(long expires) { this.expires = expires; }
    }
}
