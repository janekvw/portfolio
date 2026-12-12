package nl.janek.portfolio.canvas;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Takes pixels off the canvas without deleting them. A revert is an event of its own that says
 * which pixels no longer count, so the picture and its replay both lose them and a mistake can be
 * undone.
 */
@Service
public class CanvasModeration {
  private final JdbcClient jdbc;
  private final CanvasLive live;

  public CanvasModeration(JdbcClient jdbc, CanvasLive live) {
    this.jdbc = jdbc;
    this.live = live;
  }

  /** Who drew on this cell, newest first. The visitor stays a short, meaningless code. */
  public List<CellPixel> cell(int x, int y) {
    return jdbc.sql(
            """
            SELECT pixel.id, pixel.color, left(pixel.visitor, 8) AS visitor, pixel.placed_at,
                   visible.id IS NULL AS reverted,
                   (SELECT count(*) FROM canvas_pixels other
                    WHERE other.visitor = pixel.visitor) AS visitor_pixels
            FROM canvas_pixels pixel LEFT JOIN canvas_visible_pixels visible USING (id)
            WHERE pixel.x = :x AND pixel.y = :y ORDER BY pixel.id DESC LIMIT 20
            """)
        .param("x", x)
        .param("y", y)
        .query(CellPixel.class)
        .list();
  }

  /** Reverts everything the visitor behind this pixel has drawn so far. */
  public Optional<Long> revertVisitor(long pixelId) {
    return revert(
        """
        INSERT INTO canvas_reverts(visitor, after_id, until_id)
        SELECT visitor, 0, (SELECT max(id) FROM canvas_pixels) FROM canvas_pixels WHERE id = :pixel
        RETURNING id
        """,
        pixelId);
  }

  /** Reverts everything drawn after this pixel; 0 empties the canvas. */
  public Optional<Long> restoreTo(long pixelId) {
    return revert(
        """
        INSERT INTO canvas_reverts(after_id, until_id)
        SELECT :pixel, max(id) FROM canvas_pixels HAVING max(id) > :pixel
        RETURNING id
        """,
        pixelId);
  }

  private Optional<Long> revert(String sql, long pixelId) {
    var id = jdbc.sql(sql).param("pixel", pixelId).query(Long.class).optional();
    if (id.isPresent()) live.announceRedraw();
    return id;
  }

  public List<Revert> reverts() {
    return jdbc.sql(
            """
            SELECT id, left(visitor, 8) AS visitor, created_at, undone_at,
                   (SELECT count(*) FROM canvas_pixels pixel
                    WHERE pixel.id > revert.after_id AND pixel.id <= revert.until_id
                      AND (revert.visitor IS NULL OR revert.visitor = pixel.visitor)) AS pixels
            FROM canvas_reverts revert ORDER BY id DESC LIMIT 50
            """)
        .query(Revert.class)
        .list();
  }

  /** False when there is no such revert, or it was undone already. */
  public boolean undo(long revertId) {
    boolean undone =
        jdbc.sql(
                    """
                    UPDATE canvas_reverts SET undone_at = CURRENT_TIMESTAMP
                    WHERE id = :id AND undone_at IS NULL
                    """)
                .param("id", revertId)
                .update()
            > 0;
    if (undone) live.announceRedraw();
    return undone;
  }

  public record CellPixel(
      long id, int color, String visitor, Instant placedAt, boolean reverted, long visitorPixels) {}

  /** Without a visitor, the canvas went back to an earlier moment for everyone. */
  public record Revert(long id, String visitor, Instant createdAt, Instant undoneAt, long pixels) {}
}
