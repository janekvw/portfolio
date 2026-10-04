package nl.janek.portfolio.admin;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

// Registered inside the security chain, before password authentication.
class AdminLoginRateLimitFilter extends OncePerRequestFilter {
    private final Map<String, Window> attempts = new HashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !"/api/admin/login".equals(request.getServletPath());
    }

    private synchronized long retryAfter(String address) {
        long now = System.currentTimeMillis();
        attempts.entrySet().removeIf(entry -> entry.getValue().expires <= now);
        if (!attempts.containsKey(address) && attempts.size() >= 10000) return 60;
        var window = attempts.computeIfAbsent(address, key -> new Window(now + 900000));
        if (window.count >= 10) return Math.max(1, (window.expires - now + 999) / 1000);
        window.count++;
        return 0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        long retry = retryAfter(request.getRemoteAddr());
        if (retry > 0) {
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(retry));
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
