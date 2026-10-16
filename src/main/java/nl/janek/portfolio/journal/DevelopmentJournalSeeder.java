package nl.janek.portfolio.journal;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Random;
import javax.imageio.ImageIO;
import nl.janek.portfolio.media.ImageStorage;
import nl.janek.portfolio.media.MediaImage;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
@ConditionalOnProperty(name = "journal.demo.enabled", havingValue = "true")
public class DevelopmentJournalSeeder implements CommandLineRunner {
  private final JournalRepository entries;
  private final ImageStorage storage;
  private final JournalWorkflow workflow;

  public DevelopmentJournalSeeder(
      JournalRepository entries, ImageStorage storage, JournalWorkflow workflow) {
    this.entries = entries;
    this.storage = storage;
    this.workflow = workflow;
  }

  @Override
  public void run(String... args) throws Exception {
    // Like a Laravel development seeder: populate an empty journal, preserve edits.
    if (entries.count() != 0) return;
    String[] labels = {
      "THE LONG WAY HOME",
      "START WITH THE FIRST FRAME",
      "FOLLOW THE REQUEST",
      "MAKE ROOM FOR THE IMAGE",
      "DELAY WHAT CAN WAIT",
      "MEASURE THE JOURNEY"
    };
    String[] descriptions = {
      "Illustrated night sky above layers of mountains",
      "A blue landscape with a first-frame marker",
      "A violet landscape showing the path of a request",
      "A teal landscape representing reserved image space",
      "An amber landscape representing images waiting to load",
      "A rose landscape representing the end of the test journey"
    };
    String[] dutch = {
      "Geïllustreerde nachtelijke hemel boven berglagen",
      "Blauw landschap met een markering voor het eerste beeld",
      "Paars landschap met het pad van een verzoek",
      "Groenblauw landschap als voorbeeld van gereserveerde afbeeldingsruimte",
      "Amberkleurig landschap met afbeeldingen die wachten om te laden",
      "Roze landschap aan het einde van de testreis"
    };
    var images = new ArrayList<MediaImage>();
    for (int index = 0; index < labels.length; index++) {
      byte[] bytes = illustration(index, labels[index]);
      var image =
          storage.upload(
              new ByteArrayInputStream(bytes), bytes.length, descriptions[index], dutch[index]);
      // Seeding needs ready files before publishing its sample; uploads through
      // the CMS use the worker. The queued seed jobs later complete as no-ops.
      storage.process(image.getId());
      images.add(image);
    }
    String body =
        new ClassPathResource("demo/journal-performance.md")
            .getContentAsString(StandardCharsets.UTF_8);
    for (int index = 1; index < images.size(); index++)
      body = body.replace("${image" + index + "}", images.get(index).getUrl());
    workflow.save(
        null,
        new JournalEditRequest(
            "the-long-way-home",
            "The long way home: a journal for testing performance",
            "A deliberately long development sample with six original test illustrations, reading notes, and a practical lazy-loading experiment.",
            body,
            "De lange weg naar huis: een dagboek om snelheid te testen",
            "Een lang ontwikkelvoorbeeld met zes testillustraties en een praktisch experiment met lazy loading. De verhaaltekst is in het Engels.",
            null,
            images.getFirst().getId(),
            true),
        "development");
  }

  static byte[] illustration(int index, String label) throws Exception {
    var image = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
    var graphics = image.createGraphics();
    var random = new Random(8128 + index);
    Color accent = Color.getHSBColor((0.55f + index * 0.13f) % 1, 0.55f, 0.9f);
    try {
      graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      graphics.setRenderingHint(
          RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      graphics.setRenderingHint(
          RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      graphics.setPaint(
          new GradientPaint(0, 0, new Color(13, 22, 38), 1920, 1080, accent.darker()));
      graphics.fillRect(0, 0, 1920, 1080);
      // Fine texture makes the variants realistic enough to compare transferred bytes.
      for (int dot = 0; dot < 35000; dot++) {
        graphics.setColor(new Color(255, 255, 255, random.nextInt(22)));
        graphics.fillRect(random.nextInt(1920), random.nextInt(1080), 2, 2);
      }
      for (int layer = 0; layer < 4; layer++) {
        var path = new java.awt.geom.Path2D.Double();
        path.moveTo(0, 1080);
        for (int x = 0; x <= 1920; x += 80)
          path.lineTo(
              x, 590 + layer * 95 + Math.sin(x * 0.004 + index + layer) * 90 + random.nextInt(50));
        path.lineTo(1920, 1080);
        path.closePath();
        graphics.setColor(new Color(15 + layer * 9, 27 + layer * 9, 40 + layer * 12));
        graphics.fill(path);
      }
      graphics.setColor(accent);
      graphics.setStroke(new BasicStroke(3));
      graphics.drawOval(1440, 150, 210, 210);
      graphics.fillOval(1490, 200, 110, 110);
      graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 42));
      graphics.setColor(new Color(195, 210, 224));
      graphics.drawString("FIELD NOTES", 100, 150);
      int titleSize = 90;
      do {
        graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, titleSize--));
      } while (graphics.getFontMetrics().stringWidth(label) > 1250);
      graphics.setColor(Color.WHITE);
      graphics.drawString(label, 100, 280);
      graphics.setFont(new Font(Font.MONOSPACED, Font.BOLD, 48));
      graphics.drawString(String.format("FRAME %02d / 06", index + 1), 100, 375);
    } finally {
      graphics.dispose();
    }
    var bytes = new ByteArrayOutputStream();
    ImageIO.write(image, "png", bytes);
    return bytes.toByteArray();
  }
}
