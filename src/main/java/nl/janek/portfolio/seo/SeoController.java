package nl.janek.portfolio.seo;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * robots.txt and sitemap.xml, the two files search engines look for first. The web server passes
 * both addresses on to Spring. Links use the address the visitor asked for, so they are right on
 * the real domain and locally alike.
 */
@RestController
public class SeoController {
  private static final MediaType TEXT = new MediaType("text", "plain", StandardCharsets.UTF_8);
  private static final MediaType XML = new MediaType("application", "xml", StandardCharsets.UTF_8);

  private final Sitemap sitemap;

  public SeoController(Sitemap sitemap) {
    this.sitemap = sitemap;
  }

  @GetMapping("/robots.txt")
  public ResponseEntity<String> robots() {
    // The API stays open: search engines run the pages and need it to see their content.
    var body =
        """
        User-agent: *
        Disallow: /admin

        Sitemap: %s/sitemap.xml
        """
            .formatted(siteAddress());
    return ResponseEntity.ok().contentType(TEXT).cacheControl(oneHour()).body(body);
  }

  @GetMapping("/sitemap.xml")
  public ResponseEntity<String> sitemap() {
    var site = siteAddress();
    var xml = new StringBuilder();
    xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    xml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
    for (var entry : sitemap.entries()) {
      xml.append("  <url><loc>").append(escape(site + encodePath(entry.path()))).append("</loc>");
      if (entry.lastModified() != null)
        xml.append("<lastmod>")
            .append(
                DateTimeFormatter.ISO_LOCAL_DATE.format(
                    entry.lastModified().atOffset(ZoneOffset.UTC)))
            .append("</lastmod>");
      xml.append("</url>\n");
    }
    xml.append("</urlset>\n");
    // No browser or edge caching: a new journal entry should be listed the moment it is live.
    return ResponseEntity.ok()
        .contentType(XML)
        .cacheControl(CacheControl.noCache())
        .body(xml.toString());
  }

  private static String siteAddress() {
    return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
  }

  private static CacheControl oneHour() {
    return CacheControl.maxAge(java.time.Duration.ofHours(1)).cachePublic();
  }

  /** Slugs are checked when saved, but a path must never break the address or the XML. */
  private static String encodePath(String path) {
    var parts = path.split("/", -1);
    for (int i = 0; i < parts.length; i++)
      parts[i] = URLEncoder.encode(parts[i], StandardCharsets.UTF_8).replace("+", "%20");
    return String.join("/", parts);
  }

  private static String escape(String text) {
    return text.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;");
  }
}
