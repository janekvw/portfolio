package nl.janek.portfolio.chat;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ChatServiceTests {
  @Test
  void globalModelBudgetAndFailureCooldownKeepTheGuideAvailable() throws Exception {
    var model = mock(ChatModel.class);
    when(model.reply(anyList(), anyString(), any())).thenReturn(Optional.of(0));
    var chat = new ChatService(knowledge(), model);
    for (int i = 0; i < 12; i++)
      assertThat(chat.reply(question("Hello"), Locale.ENGLISH).mode()).isEqualTo("ai");
    assertThat(chat.reply(question("Hello"), Locale.ENGLISH).mode()).isEqualTo("offline");
    assertThat(chat.reply(question("Show me your projects"), Locale.ENGLISH).navigate()).isTrue();
    verify(model, times(12)).reply(anyList(), anyString(), any());

    reset(model);
    when(model.reply(anyList(), anyString(), any())).thenReturn(Optional.empty());
    var unavailable = new ChatService(knowledge(), model);
    for (int i = 0; i < 30; i++)
      assertThat(unavailable.reply(question("Hello"), Locale.ENGLISH).mode()).isEqualTo("offline");
    verify(model, times(1)).reply(anyList(), anyString(), any());
  }

  private ChatKnowledge knowledge() throws Exception {
    return new ChatKnowledge(JsonMapper.builder().build());
  }

  @Test
  void websiteCreatorQuestionsUseTheApprovedBilingualAnswer() throws Exception {
    var knowledge = knowledge();
    var model = mock(ChatModel.class);
    when(model.reply(anyList(), anyString(), any()))
        .thenAnswer(
            call -> {
              List<String> facts = call.getArgument(0);
              return Optional.of(facts.size() - 1);
            });
    var chat = new ChatService(knowledge, model);
    for (var text :
        List.of(
            "Wie is de maker van je website", "Wie is de eigenaar?", "Wie heeft dit gebouwd?")) {
      var reply = chat.reply(question(text), Locale.forLanguageTag("nl"));
      assertThat(reply.mode()).isEqualTo("ai");
      assertThat(reply.answer())
          .contains("Janek is de ontwikkelaar achter deze persoonlijke website");
      assertThat(reply.navigate()).isFalse();
    }
    for (var text : List.of("Who made your website?", "Who is the creator?", "Who built this?")) {
      var reply = chat.reply(question(text), Locale.ENGLISH);
      assertThat(reply.mode()).isEqualTo("ai");
      assertThat(reply.answer()).contains("Janek is the developer behind this personal website");
    }
    verify(model, times(6)).reply(anyList(), anyString(), any());
  }

  private ChatRequest question(String text) {
    return new ChatRequest(text, List.of());
  }

  @Test
  void navigationIsLocalExplicitAndIndependentOfTheModel() throws Exception {
    var model = mock(ChatModel.class);
    var chat = new ChatService(knowledge(), model);
    var projects = chat.reply(question("Can you show me your projects?"), Locale.ENGLISH);
    assertThat(projects.destination().path()).isEqualTo("/projects");
    assertThat(projects.navigate()).isTrue();
    var contact = chat.reply(question("Waar kan ik contact opnemen?"), Locale.forLanguageTag("nl"));
    assertThat(contact.destination().path()).isEqualTo("/contact");
    assertThat(contact.answer()).contains("contactformulier");
    assertThat(contact.navigate()).isFalse();
    assertThat(chat.reply(question("Where do I go to see your work?"), Locale.ENGLISH).navigate())
        .isFalse();
    assertThat(chat.reply(question("Don't show me your projects"), Locale.ENGLISH).navigate())
        .isFalse();
    assertThat(
            chat.reply(question("Breng me naar je journal"), Locale.forLanguageTag("nl"))
                .navigate())
        .isTrue();
    verifyNoInteractions(model);
  }

  @Test
  void usesPublicKnowledgeAndFallsBackWithoutInventingFacts() throws Exception {
    var model = mock(ChatModel.class);
    when(model.reply(anyList(), eq("nl"), any())).thenReturn(Optional.of(0));
    var chat = new ChatService(knowledge(), model);
    var reply = chat.reply(question("Vertel een weetje"), Locale.forLanguageTag("nl"));
    assertThat(reply.mode()).isEqualTo("ai");
    assertThat(reply.destination()).isNull();
    assertThat(knowledge().facts("nl")).contains(reply.answer());
    var context = org.mockito.ArgumentCaptor.forClass(List.class);
    verify(model).reply(context.capture(), eq("nl"), any());
    assertThat(knowledge().facts("nl").split("\n")).anyMatch(context.getValue()::contains);
    when(model.reply(anyList(), anyString(), any())).thenReturn(Optional.empty());
    var fallback = chat.reply(question("Tell me a fun fact"), Locale.ENGLISH);
    assertThat(fallback.mode()).isEqualTo("offline");
    assertThat(knowledge().facts("en")).contains(fallback.answer());
    assertThat(chat.reply(question("Tell me a fun fact about Janek."), Locale.ENGLISH).mode())
        .isEqualTo("offline");
    assertThat(chat.reply(question("Open https://example.test/admin"), Locale.ENGLISH).navigate())
        .isFalse();
  }

  @Test
  void unknownAndInvalidSelectionsCannotInventPersonalDetails() throws Exception {
    var model = mock(ChatModel.class);
    var chat = new ChatService(knowledge(), model);
    when(model.reply(anyList(), anyString(), any())).thenReturn(Optional.of(-1));
    var unknown = chat.reply(question("Is Janek a certified PHP specialist?"), Locale.ENGLISH);
    assertThat(unknown.answer()).contains("don't have that information");
    assertThat(unknown.destination().path()).isEqualTo("/contact");
    when(model.reply(anyList(), anyString(), any())).thenReturn(Optional.of(0));
    assertThat(chat.reply(question("When is Janek's birthday?"), Locale.ENGLISH).answer())
        .contains("don't have that information");
    when(model.reply(anyList(), anyString(), any())).thenReturn(Optional.of(999));
    assertThat(chat.reply(question("Tell me a fact"), Locale.ENGLISH).mode()).isEqualTo("offline");
  }

  @Test
  void concurrentGenerationIsRejectedAndPermitIsReleasedAfterFailure() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var model = mock(ChatModel.class);
    when(model.reply(anyList(), anyString(), any()))
        .thenAnswer(
            call -> {
              entered.countDown();
              release.await(3, TimeUnit.SECONDS);
              throw new IllegalStateException("test failure");
            });
    var chat = new ChatService(knowledge(), model);
    try (var worker = Executors.newSingleThreadExecutor()) {
      var first = worker.submit(() -> chat.reply(question("Hello"), Locale.ENGLISH));
      try {
        assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> chat.reply(question("Hi"), Locale.ENGLISH))
            .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
      } finally {
        release.countDown();
      }
      assertThatThrownBy(() -> first.get(3, TimeUnit.SECONDS))
          .isInstanceOf(ExecutionException.class);
    }
    doReturn(Optional.empty()).when(model).reply(anyList(), anyString(), any());
    assertThat(chat.reply(question("Hello"), Locale.ENGLISH).mode()).isEqualTo("offline");
  }
}
