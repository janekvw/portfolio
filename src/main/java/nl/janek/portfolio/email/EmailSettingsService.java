package nl.janek.portfolio.email;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmailSettingsService {
  private final JdbcClient jdbc;
  private final EmailRenderer renderer;

  public EmailSettingsService(JdbcClient jdbc, EmailRenderer renderer) {
    this.jdbc = jdbc;
    this.renderer = renderer;
  }

  @Transactional(
      readOnly = true,
      isolation = Isolation.REPEATABLE_READ,
      propagation = Propagation.REQUIRES_NEW)
  public EmailSettings get() {
    var header =
        jdbc.sql("SELECT version,brand_name,accent_color FROM email_settings WHERE id=1")
            .query(
                (rs, n) ->
                    new EmailSettings(
                        rs.getLong("version"),
                        rs.getString("brand_name"),
                        rs.getString("accent_color"),
                        java.util.List.of()))
            .single();
    var templates =
        jdbc.sql("SELECT * FROM email_templates ORDER BY kind,language")
            .query(
                (rs, n) ->
                    new EmailSettings.Template(
                        rs.getString("kind"),
                        rs.getString("language"),
                        rs.getString("subject"),
                        rs.getString("preheader"),
                        rs.getString("heading"),
                        rs.getString("body"),
                        rs.getString("footer")))
            .list();
    return new EmailSettings(header.version(), header.brandName(), header.accentColor(), templates);
  }

  @Transactional
  public EmailSettings save(EmailSettings request) {
    renderer.validate(request);
    if (jdbc.sql(
                """
        UPDATE email_settings SET brand_name=:brand,accent_color=:color,version=version+1
        WHERE id=1 AND version=:version
        """)
            .param("brand", request.brandName())
            .param("color", request.accentColor())
            .param("version", request.version())
            .update()
        != 1)
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "Email settings were changed in another session.");
    for (var template : request.templates()) {
      jdbc.sql(
              """
          UPDATE email_templates SET subject=:subject,preheader=:preheader,
              heading=:heading,body=:body,footer=:footer
          WHERE kind=:kind AND language=:language
          """)
          .params(
              Map.of(
                  "subject",
                  template.subject(),
                  "preheader",
                  template.preheader(),
                  "heading",
                  template.heading(),
                  "body",
                  template.body(),
                  "footer",
                  template.footer(),
                  "kind",
                  template.kind(),
                  "language",
                  template.language()))
          .update();
    }
    return get();
  }
}
