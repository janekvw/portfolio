-- Moderation of the canvas, as events too: a revert says which pixels no longer count and
-- deletes nothing. It covers the pixels after `after_id` up to and including `until_id`, of
-- one visitor or (without a visitor) of everyone. Undoing a revert brings them back.
CREATE TABLE canvas_reverts (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    visitor CHAR(64),
    after_id BIGINT NOT NULL,
    until_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    undone_at TIMESTAMPTZ,
    CHECK (after_id < until_id)
);

-- The one place that decides which pixels count, for the picture and for its replay.
CREATE VIEW canvas_visible_pixels AS
SELECT pixel.id, pixel.x, pixel.y, pixel.color, pixel.placed_at
FROM canvas_pixels pixel
WHERE NOT EXISTS (
    SELECT 1 FROM canvas_reverts revert
    WHERE revert.undone_at IS NULL
      AND pixel.id > revert.after_id
      AND pixel.id <= revert.until_id
      AND (revert.visitor IS NULL OR revert.visitor = pixel.visitor)
);
