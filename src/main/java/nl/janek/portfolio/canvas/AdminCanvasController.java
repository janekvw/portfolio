package nl.janek.portfolio.canvas;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import nl.janek.portfolio.canvas.CanvasModeration.CellPixel;
import nl.janek.portfolio.canvas.CanvasModeration.Revert;
import nl.janek.portfolio.canvas.PixelCanvas.History;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Moderation for the owner; /api/admin/** requires the admin role (see AdminSecurity). */
@RestController
@RequestMapping("/api/admin/canvas")
public class AdminCanvasController {
  private final PixelCanvas canvas;
  private final CanvasModeration moderation;

  public AdminCanvasController(PixelCanvas canvas, CanvasModeration moderation) {
    this.canvas = canvas;
    this.moderation = moderation;
  }

  @GetMapping("/history")
  public History history() {
    return canvas.history();
  }

  @GetMapping("/cells/{x}/{y}")
  public List<CellPixel> cell(@PathVariable int x, @PathVariable int y) {
    return moderation.cell(x, y);
  }

  @GetMapping("/reverts")
  public List<Revert> reverts() {
    return moderation.reverts();
  }

  @PostMapping("/reverts/visitor")
  @ResponseStatus(HttpStatus.CREATED)
  public Created revertVisitor(@Valid @RequestBody PixelReference pixel) {
    return created(moderation.revertVisitor(pixel.pixelId()));
  }

  @PostMapping("/reverts/moment")
  @ResponseStatus(HttpStatus.CREATED)
  public Created restoreTo(@Valid @RequestBody PixelReference pixel) {
    return created(moderation.restoreTo(pixel.pixelId()));
  }

  @DeleteMapping("/reverts/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void undo(@PathVariable long id) {
    if (!moderation.undo(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  }

  private static Created created(Optional<Long> id) {
    return new Created(id.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
  }

  public record PixelReference(@NotNull @Min(0) Long pixelId) {}

  public record Created(long id) {}
}
