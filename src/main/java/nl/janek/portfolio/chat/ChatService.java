package nl.janek.portfolio.chat;

import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Rule-based site guide. Answers come only from approved texts: page descriptions in {@link
 * ChatKnowledge.Page} and facts in chat/facts.json, selected by keywords. No model is involved.
 */
@Service
public class ChatService {
  private static final Pattern NAVIGATE =
      Pattern.compile(
          "(?iu)^(?:please\\s+|can you\\s+|could you\\s+|kun je\\s+|kan je\\s+|wil je\\s+|zou je\\s+|graag\\s+)?(?:show|open|take|bring|go|navigate|toon|laat|breng|ga|navigeer|bekijk|stuur)\\b");
  private static final Pattern LOCATION =
      Pattern.compile(
          "(?iu)\\b(where|waar|find|vind|vinden|page|pagina|section|sectie|show|toon|laat)\\b");
  private static final Pattern FUN_FACT = Pattern.compile("(?iu)\\b(fact|facts|weetje|weetjes)\\b");
  private static final Pattern INTRODUCTION =
      Pattern.compile(
          "(?iu)^(?:(?:hi|hello|hey|hoi|hallo)(?: janek)?[!?. ]*|who (?:is janek|are you)[!?. ]*|wie (?:is janek|ben je)[!?. ]*|(?:tell me more|vertel meer)[!?. ]*)$");
  // On-topic words without a specific fact get a short menu instead of "I don't know".
  private static final Pattern GENERAL_TOPIC =
      Pattern.compile(
          "(?iu)\\b(website|site|work|werk|help|hulp|what can you|wat kun je|wat kan je)\\b");

  private final ChatKnowledge knowledge;

  public ChatService(ChatKnowledge knowledge) {
    this.knowledge = knowledge;
  }

  public record Destination(String path, String label) {}

  public record Reply(String answer, Destination destination, boolean navigate, String mode) {}

  public Reply reply(ChatRequest request, Locale locale) {
    String language = locale.getLanguage().equals("nl") ? "nl" : "en";
    String message = request.message().strip();
    var page = ChatKnowledge.Page.matching(message);
    var destination = page == null ? null : new Destination(page.path(), page.label(language));
    boolean navigate = page != null && NAVIGATE.matcher(message).find();
    // Only known public pages are offered, and only explicit commands navigate.
    if (page != null && (navigate || LOCATION.matcher(message).find()))
      return guide(page.description(language), destination, navigate);
    if (FUN_FACT.matcher(message).find()) return guide(knowledge.funFact(language), null, false);
    if (INTRODUCTION.matcher(message).matches())
      return guide(knowledge.fact("background", language), null, false);
    var fact = knowledge.matching(message, language);
    if (fact.isPresent()) return guide(fact.get(), destination, false);
    if (GENERAL_TOPIC.matcher(message).find())
      return guide(
          language.equals("nl")
              ? "Ik kan je helpen met Janeks achtergrond, werk, journal en contactpagina. Wat wil je ontdekken?"
              : "I can help with Janek's background, work, journal and contact page. What would you like to explore?",
          null,
          false);
    return unknown(language);
  }

  private Reply guide(String answer, Destination destination, boolean navigate) {
    return new Reply(answer, destination, navigate, "guide");
  }

  private Reply unknown(String language) {
    return guide(
        language.equals("nl")
            ? "Dat staat niet in mijn informatie over Janek. Vraag het hem gerust via de contactpagina."
            : "I don't have that information about Janek. You can ask him through the contact page.",
        new Destination("/contact", ChatKnowledge.Page.CONTACT.label(language)),
        false);
  }
}
