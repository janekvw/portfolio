-- Finished runs of the arcade game that a player put their name on. `run` is the identifier
-- the server gave out at the start; unique, so sending a run twice stores it once.
CREATE TABLE game_scores (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    run UUID NOT NULL UNIQUE,
    name VARCHAR(12) NOT NULL,
    score INTEGER NOT NULL CHECK (score >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- The leaderboard shows the best run per name, whatever its capitals.
CREATE INDEX game_scores_best ON game_scores (lower(name), score DESC, id);
