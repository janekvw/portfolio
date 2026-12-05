package nl.janek.portfolio.chat;

import jakarta.validation.Valid;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestController
public class ChatController {
  private final ChatService chat;

  public ChatController(ChatService chat) {
    this.chat = chat;
  }

  @PostMapping("/api/chat")
  public ChatService.Reply reply(@Valid @RequestBody ChatRequest request, Locale locale) {
    return chat.reply(request, locale);
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalid() {
    return Map.of(
        "message", "Use a message up to 600 characters and at most four short history turns.");
  }
}
