package nl.janek.portfolio.howl;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import nl.janek.portfolio.ratelimit.RedisRateLimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limits howls per address so one visitor cannot pump up the pack's total.
 *
 * <p>Registered in {@link HowlConfiguration} rather than as a {@code @Component}:
 * {@code @WebMvcTest} loads every component filter, and those tests have no Redis.
 */
public class HowlRateLimitFilter extends OncePerRequestFilter {
  static final int LIMIT = 20;
  static final Duration WINDOW = Duration.ofMinutes(1);
  private static final Logger log = LoggerFactory.getLogger(HowlRateLimitFilter.class);
  private final RedisRateLimit limits;

  public HowlRateLimitFilter(RedisRateLimit limits) {
    this.limits = limits;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !"POST".equals(request.getMethod()) || !"/api/howls".equals(request.getServletPath());
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    long seconds;
    try {
      seconds = limits.retryAfter("portfolio:howls:limit:", request.getRemoteAddr(), LIMIT, WINDOW);
    } catch (RuntimeException error) {
      // Without Redis the howl cannot be counted either; let the controller report that.
      log.warn("Could not check the howl limit", error);
      seconds = 0;
    }
    if (seconds > 0) {
      response.setStatus(429);
      response.setHeader("Retry-After", Long.toString(seconds));
      response.setContentType("application/json");
      response.getWriter().write("{\"message\":\"Too many howls. Please try again later.\"}");
      return;
    }
    chain.doFilter(request, response);
  }
}
