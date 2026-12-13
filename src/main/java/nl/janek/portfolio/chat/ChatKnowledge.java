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
  private final List<Pattern> keywords;

  public ChatKnowledge(ObjectMapper json) throws IOException {
    var content =
        new ClassPathResource("chat/facts.json").getContentAsString(StandardCharsets.UTF_8);
    facts = List.of(json.readValue(content, Fact[].class));
    for (var fact : facts)
      if (fact.keywords() == null || fact.keywords().isBlank())
        throw new IllegalStateException("Chat fact '" + fact.id() + "' has no keywords");
    // Same matching style as Page: a keyword must start at a word boundary.
    keywords =
        facts.stream().map(f -> Pattern.compile("(?iu)\\b(?:" + f.keywords() + ")")).toList();
  }

  /** One approved answer, plus the words (a regex alternation) that select it. */
  public record Fact(String id, String en, String nl, String keywords) {
    String text(String language) {
      return language.equals("nl") ? nl : en;
    }
  }

  /** The first fact, in file order, whose keywords occur in the message. */
  public Optional<String> matching(String message, String language) {
    for (int i = 0; i < facts.size(); i++)
      if (keywords.get(i).matcher(message).find()) return Optional.of(facts.get(i).text(language));
    return Optional.empty();
  }

  public String fact(String id, String language) {
    return facts.stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow().text(language);
  }

  public String facts(String language) {
    return facts.stream()
        .map(f -> f.text(language))
        .collect(java.util.stream.Collectors.joining("\n"));
  }

  public String funFact(String language) {
    var fact = facts.get(ThreadLocalRandom.current().nextInt(facts.size()));
    return fact.text(language);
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
    GUESTBOOK(
        "/guestbook",
        "Guestbook",
        "Gastenboek",
        "Leave a short message for Janek and read what other visitors wrote.",
        "Laat een kort bericht achter en lees wat andere bezoekers schreven.",
        "guest ?book|gastenboek|leave a (message|note)|groet"),
    CANVAS(
        "/canvas",
        "Pixel canvas",
        "Pixel canvas",
        "Draw together with other visitors, one pixel at a time.",
        "Teken samen met andere bezoekers, pixel voor pixel.",
        "canvas|pixel|draw|pixeldoek|doek"),
    ARCADE(
        "/arcade",
        "Arcade",
        "Arcade",
        "Play Wolf Run, make an 8-bit melody or draw on the pixel canvas.",
        "Speel Wolf Run, maak een 8-bit melodie of teken op het pixel canvas.",
        "arcade|games?\\b|play\\b|wolf run|high ?score|speelhal|spel\\b|spelen|spelletje|wolvenren|scorelijst|melod|deuntje|music|muziek"),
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

    /** Whether the text mentions this page's keywords; shared by the chat and site search. */
    public boolean mentionedIn(String text) {
      return keywords.matcher(text).find();
    }

    public static Page matching(String message) {
      return Arrays.stream(values())
          .filter(p -> p.keywords.matcher(message).find())
          .findFirst()
          .orElse(null);
    }
  }
}
