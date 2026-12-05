package nl.janek.portfolio.chat;

import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ChatService {
  private static final Pattern NAVIGATE =
      Pattern.compile(
          "(?iu)^(?:please\\s+|can you\\s+|could you\\s+|kun je\\s+|kan je\\s+|wil je\\s+|zou je\\s+|graag\\s+)?(?:show|open|take|bring|go|navigate|toon|laat|breng|ga|navigeer|bekijk|stuur)\\b");
  private static final Pattern LOCATION =
      Pattern.compile(
          "(?iu)\\b(where|waar|find|vind|vinden|page|pagina|section|sectie|show|toon|laat)\\b");
  private final Semaphore generation = new Semaphore(1);
  private static final Pattern KNOWN_TOPIC =
      Pattern.compile(
          "(?iu)\\b(php|laravel|apis?|databases?|queues?|redis|gitlab|mvc|sql|background|achtergrond|experience|ervaring|skills|programming|languages|talen|technolog\\w*|developer|development|ontwikkel\\w*|curious|nieuwsgierig|interests?|interess\\w*|projects?|projecten|work|werk|website|site|maker|auteur|eigenaar|bouwer|gebouwd|gemaakt|owner|creator|author|built|made)\\b");
  private static final Pattern INTRODUCTION =
      Pattern.compile(
          "(?iu)^(?:(?:hi|hello|hey|hoi|hallo)(?: janek)?[!?. ]*|who (?:is janek|are you)[!?. ]*|wie (?:is janek|ben je)[!?. ]*|(?:tell me more|vertel meer)[!?. ]*)$");
  private final java.util.ArrayDeque<Long> attempts = new java.util.ArrayDeque<>();
  private long retryModelAt;

  private synchronized boolean modelAvailable() {
    long now = System.nanoTime();
    while (!attempts.isEmpty()
        && now - attempts.peekFirst() >= java.time.Duration.ofMinutes(1).toNanos())
      attempts.removeFirst();
    if ((retryModelAt != 0 && now - retryModelAt < 0) || attempts.size() >= 12) return false;
    attempts.addLast(now);
    return true;
  }

  private synchronized void pauseModel() {
    retryModelAt = System.nanoTime() + java.time.Duration.ofSeconds(30).toNanos();
  }

  private final ChatKnowledge knowledge;
  private final ChatModel model;

  public ChatService(ChatKnowledge knowledge, ChatModel model) {
    this.knowledge = knowledge;
    this.model = model;
  }

  public record Destination(String path, String label) {}

  public record Reply(String answer, Destination destination, boolean navigate, String mode) {}

  public Reply reply(ChatRequest request, Locale locale) {
    String language = locale.getLanguage().equals("nl") ? "nl" : "en";
    var page = ChatKnowledge.Page.matching(request.message());
    var destination = page == null ? null : new Destination(page.path(), page.label(language));
    boolean navigate = page != null && NAVIGATE.matcher(request.message().strip()).find();
    // The model never supplies routes or controls navigation. Only known public pages are allowed.
    if (page != null && (navigate || LOCATION.matcher(request.message()).find()))
      return new Reply(page.description(language), destination, navigate, "guide");
    boolean factQuestion =
        Pattern.compile("(?iu)\\b(fact|facts|weetje|weetjes)\\b").matcher(request.message()).find();
    // Scope the tiny classifier to public topics; a forced choice is not proof of relevance.
    if (!factQuestion
        && !KNOWN_TOPIC.matcher(request.message()).find()
        && !INTRODUCTION.matcher(request.message().strip()).matches()) return unknown(language);
    if (!generation.tryAcquire())
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "The assistant is busy. Please try again shortly.");
    try {
      var facts =
          factQuestion
              ? List.of(knowledge.funFact(language))
              : List.of(knowledge.facts(language).split("\n"));
      Optional<Integer> selected = Optional.empty();
      if (modelAvailable()) {
        try {
          selected = model.reply(facts, language, request);
        } finally {
          if (selected.isEmpty()) pauseModel();
        }
      }
      // A tiny model may misclassify a question, but it must never invent biography text.
      if (selected.isPresent() && selected.get() >= 0 && selected.get() < facts.size())
        return new Reply(facts.get(selected.get()), destination, false, "ai");
      if (selected.isPresent() && selected.get() == -1) return unknown(language);
      String fallback =
          request
                  .message()
                  .toLowerCase(Locale.ROOT)
                  .matches("(?s).*(fact|weetje|tell me|vertel|janek|you|jou|hallo|hello|hi\\b).*")
              ? knowledge.funFact(language)
              : language.equals("nl")
                  ? "Ik kan je helpen met Janeks achtergrond, werk, journal en contactpagina. Wat wil je ontdekken?"
                  : "I can help with Janek's background, work, journal and contact page. What would you like to explore?";
      return new Reply(fallback, null, false, "offline");
    } finally {
      generation.release();
    }
  }

  private Reply unknown(String language) {
    return new Reply(
        language.equals("nl")
            ? "Dat staat niet in mijn informatie over Janek. Vraag het hem gerust via de contactpagina."
            : "I don't have that information about Janek. You can ask him through the contact page.",
        new Destination("/contact", ChatKnowledge.Page.CONTACT.label(language)),
        false,
        "guide");
  }
}
