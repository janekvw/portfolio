package nl.janek.portfolio.chat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class ChatKnowledge {
  private final List<Fact> facts;

  public ChatKnowledge(ObjectMapper json) throws IOException {
    var content =
        new ClassPathResource("chat/facts.json").getContentAsString(StandardCharsets.UTF_8);
    facts = List.of(json.readValue(content, Fact[].class));
  }

  public record Fact(String id, String en, String nl) {}

  public String facts(String language) {
    return facts.stream()
        .map(f -> language.equals("nl") ? f.nl() : f.en())
        .collect(java.util.stream.Collectors.joining("\n"));
  }

  public String funFact(String language) {
    var fact = facts.get(ThreadLocalRandom.current().nextInt(facts.size()));
    return language.equals("nl") ? fact.nl() : fact.en();
  }

  public enum Page {
    PROJECTS(
        "/projects",
        "Work",
        "Werk",
        "Projects and the problem, approach and outcome behind each one.",
        "Projecten met het probleem, de aanpak en het resultaat.",
        "project|portfolio|work|werk|case stud"),
    CONTACT(
        "/contact",
        "Contact",
        "Contact",
        "Use the contact form to send Janek a message.",
        "Stuur Janek een bericht via het contactformulier.",
        "contact|email|e-mail|hire|hiring|samenwerk|bericht|bereik"),
    JOURNAL(
        "/journal",
        "Journal",
        "Journal",
        "Published stories and notes from behind the scenes.",
        "Gepubliceerde verhalen en notities van achter de schermen.",
        "journal|blog|article|artikel|stories|verhalen"),
    ABOUT(
        "/about",
        "About Janek",
        "Over Janek",
        "Meet Janek and learn about his development background.",
        "Leer Janek en zijn achtergrond als ontwikkelaar kennen.",
        "about|over (jou|je|janek)|background|achtergrond|experience|ervaring|skills|vaardigheden"),
    HOME(
        "/",
        "Home",
        "Home",
        "An introduction, current interests and a selection of work.",
        "Een introductie, huidige interesses en een selectie van werk.",
        "home|homepage|startpagina|interests|interesses");

    private final String path;
    private final String enLabel, nlLabel, enDescription, nlDescription;
    private final Pattern keywords;

    Page(
        String path,
        String enLabel,
        String nlLabel,
        String enDescription,
        String nlDescription,
        String keywords) {
      this.path = path;
      this.enLabel = enLabel;
      this.nlLabel = nlLabel;
      this.enDescription = enDescription;
      this.nlDescription = nlDescription;
      this.keywords = Pattern.compile("(?iu)\\b(?:" + keywords + ")");
    }

    public String path() {
      return path;
    }

    public String label(String language) {
      return language.equals("nl") ? nlLabel : enLabel;
    }

    public String description(String language) {
      return language.equals("nl") ? nlDescription : enDescription;
    }

    public static Page matching(String message) {
      return Arrays.stream(values())
          .filter(p -> p.keywords.matcher(message).find())
          .findFirst()
          .orElse(null);
    }
  }
}
