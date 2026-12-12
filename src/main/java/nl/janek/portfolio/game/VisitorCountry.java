package nl.janek.portfolio.game;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The country a request comes from, as reported by the network in front of this server.
 *
 * <p>Cloudflare, for example, adds it as CF-IPCountry. A visitor who reaches the server directly
 * can invent that header, so it is only read when configured and only decides which flag is shown.
 */
@Component
public class VisitorCountry {
  private static final Pattern CODE = Pattern.compile("[A-Z]{2}");

  /** What Cloudflare sends when it does not know the country; Tor is T1, which is no code. */
  private static final String UNKNOWN = "XX";

  private final String header;
  private final String fallback;

  public VisitorCountry(
      @Value("${game.country.header:}") String header,
      @Value("${game.country.fallback:}") String fallback) {
    this.header = header;
    this.fallback = fallback;
  }

  /** A two-letter country code, or null when it is not known. */
  public String of(HttpServletRequest request) {
    String code = header.isBlank() ? null : request.getHeader(header);
    if (code == null) code = fallback;
    return CODE.matcher(code).matches() && !UNKNOWN.equals(code) ? code : null;
  }
}
