package nl.janek.portfolio.game;

import java.util.List;
import nl.janek.portfolio.game.Highscores.StoredScore;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Lets the owner remove a name; /api/admin/** requires the admin role (see AdminSecurity). */
@RestController
@RequestMapping("/api/admin/scores")
public class AdminGameController {
  private final Highscores highscores;

  public AdminGameController(Highscores highscores) {
    this.highscores = highscores;
  }

  @GetMapping
  public List<StoredScore> index() {
    return highscores.forAdmin();
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable long id) {
    if (!highscores.delete(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  }
}
