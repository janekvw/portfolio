package nl.janek.portfolio.guestbook;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GuestbookSpamCheckTests {
  @Test
  void ordinaryMessagesPassIncludingOneLink() {
    assertThat(GuestbookSpamCheck.reason("Ada", "Lovely site, the wolf made me smile!")).isNull();
    assertThat(GuestbookSpamCheck.reason("Grace", "I wrote about this on https://example.com"))
        .isNull();
    assertThat(GuestbookSpamCheck.reason("Linus", "Great post about cryptography and APIs."))
        .isNull();
  }

  @Test
  void typicalSpamIsRecognisedWithAReason() {
    assertThat(GuestbookSpamCheck.reason("Bot", "See http://a.example and www.b.example"))
        .isEqualTo("links");
    assertThat(GuestbookSpamCheck.reason("Best Casino", "Hi")).isEqualTo("blocked_words");
    assertThat(GuestbookSpamCheck.reason("Loud", "THIS IS THE GREATEST WEBSITE EVER MADE"))
        .isEqualTo("shouting");
    assertThat(GuestbookSpamCheck.reason("Key", "aaaaaaaaaaaaaaa")).isEqualTo("repetition");
  }
}
