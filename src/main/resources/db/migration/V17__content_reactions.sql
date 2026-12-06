-- Visitors react to a project or journal entry with a few pixel icons.
-- One row per visitor and reaction: the primary key turns a repeated or concurrent
-- reaction from the same visitor into a no-op, so counts cannot drift. Counts are
-- derived with count(*) instead of a counter column that would need read-modify-write.
-- `visitor` is a SHA-256 digest of a random browser identifier, never the raw value.
CREATE TABLE content_reactions (
    content_type VARCHAR(10) NOT NULL CHECK (content_type IN ('PROJECT', 'JOURNAL')),
    content_id BIGINT NOT NULL,
    reaction VARCHAR(10) NOT NULL CHECK (reaction IN ('HEART', 'STAR', 'IDEA', 'PAW')),
    visitor CHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (content_type, content_id, reaction, visitor)
);
