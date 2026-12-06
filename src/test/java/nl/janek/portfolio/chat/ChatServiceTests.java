package nl.janek.portfolio.chat;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ChatServiceTests {
  private static final Locale DUTCH = Locale.forLanguageTag("nl");

  private ChatService chat() throws Exception {
    return new ChatService(knowledge());
  }

  private ChatKnowledge knowledge() throws Exception {
    return new ChatKnowledge(JsonMapper.builder().build());
  }

  private ChatRequest question(String text) {
    return new ChatRequest(text, List.of());
  }

  @Test
  void keywordsSelectTheApprovedBilingualFact() throws Exception {
    var chat = chat();
    for (var text :
        List.of(
            "Wie is de maker van je website", "Wie is de eigenaar?", "Wie heeft dit gebouwd?")) {
      var reply = chat.reply(question(text), DUTCH);
      assertThat(reply.answer())
          .contains("Janek is de ontwikkelaar achter deze persoonlijke website");
      assertThat(reply.navigate()).isFalse();
      assertThat(reply.mode()).isEqualTo("guide");
    }
    for (var text : List.of("Who made your website?", "Who is the creator?", "Who built this?"))
      assertThat(chat.reply(question(text), Locale.ENGLISH).answer())
          .contains("Janek is the developer behind this personal website");
    assertThat(chat.reply(question("Does he know Redis?"), Locale.ENGLISH).answer())
        .contains("areas of expertise");
    assertThat(chat.reply(question("Wat is zijn ervaring met Laravel?"), DUTCH).answer())
        .contains("ervaren softwareontwikkelaar die in systemen denkt");
    assertThat(chat.reply(question("What is Janek curious about?"), Locale.ENGLISH).answer())
        .contains("curious about how the parts of a system work together");
  }

  @Test
  void greetingsAndFunFactsUseApprovedTexts() throws Exception {
    var chat = chat();
    assertThat(chat.reply(question("Hello!"), Locale.ENGLISH).answer())
        .contains("experienced software developer who thinks in systems");
    var fact = chat.reply(question("Vertel een weetje"), DUTCH);
    assertThat(fact.destination()).isNull();
    assertThat(knowledge().facts("nl")).contains(fact.answer());
  }

  @Test
  void navigationIsExplicitAndLimitedToPublicPages() throws Exception {
    var chat = chat();
    var projects = chat.reply(question("Can you show me your projects?"), Locale.ENGLISH);
    assertThat(projects.destination().path()).isEqualTo("/projects");
    assertThat(projects.navigate()).isTrue();
    var contact = chat.reply(question("Waar kan ik contact opnemen?"), DUTCH);
    assertThat(contact.destination().path()).isEqualTo("/contact");
    assertThat(contact.answer()).contains("contactformulier");
    assertThat(contact.navigate()).isFalse();
    assertThat(chat.reply(question("Where do I go to see your work?"), Locale.ENGLISH).navigate())
        .isFalse();
    assertThat(chat.reply(question("Don't show me your projects"), Locale.ENGLISH).navigate())
        .isFalse();
    assertThat(chat.reply(question("Breng me naar je journal"), DUTCH).navigate()).isTrue();
    assertThat(chat.reply(question("Open https://example.test/admin"), Locale.ENGLISH).navigate())
        .isFalse();
  }

  @Test
  void unknownQuestionsPointToContactInsteadOfInventingDetails() throws Exception {
    var chat = chat();
    var unknown = chat.reply(question("When is Janek's birthday?"), Locale.ENGLISH);
    assertThat(unknown.answer()).contains("don't have that information");
    assertThat(unknown.destination().path()).isEqualTo("/contact");
    assertThat(chat.reply(question("What can you help with?"), Locale.ENGLISH).answer())
        .contains("I can help with Janek's background");
  }
}
