-- A shared 64 x 64 pixel canvas, stored as a log of events: every placed pixel is a new
-- row and rows are never changed. The picture is the newest row per cell, and the same
-- log can replay how it was drawn. `color` is an index in the palette the frontend shows.
-- `visitor` is a SHA-256 digest of a random browser identifier, never the raw value.
CREATE TABLE canvas_pixels (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    x SMALLINT NOT NULL CHECK (x BETWEEN 0 AND 63),
    y SMALLINT NOT NULL CHECK (y BETWEEN 0 AND 63),
    color SMALLINT NOT NULL CHECK (color BETWEEN 0 AND 15),
    visitor CHAR(64) NOT NULL,
    placed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Finds the newest pixel of each cell without sorting the whole log.
CREATE INDEX canvas_pixels_newest ON canvas_pixels (y, x, id DESC);
