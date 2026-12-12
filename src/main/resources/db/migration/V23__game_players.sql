-- Names are not accounts, so two people can pick the same one. `player` is a digest of a random
-- identifier in their browser; `number` tells players with the same name apart (the first is 1).
-- `country` is the two-letter code of the flag next to a score; the address is never stored.
ALTER TABLE game_scores
    ADD COLUMN player CHAR(64),
    ADD COLUMN number INTEGER NOT NULL DEFAULT 1 CHECK (number >= 1),
    ADD COLUMN country CHAR(2);

-- The leaderboard now shows the best run per player.
DROP INDEX game_scores_best;
CREATE INDEX game_scores_best ON game_scores (lower(name), number, score DESC, id);
