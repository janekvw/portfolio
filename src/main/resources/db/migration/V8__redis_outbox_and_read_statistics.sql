-- Keep the transactionally saved job as an outbox and execution history.
-- Workers now receive job identifiers from Redis, rather than selecting due work.
ALTER TABLE background_jobs ADD COLUMN redis_dispatched_at TIMESTAMPTZ;

CREATE TABLE content_read_daily (
    content_type VARCHAR(10) NOT NULL CHECK (content_type IN ('PROJECT', 'JOURNAL')),
    content_id BIGINT NOT NULL,
    read_day DATE NOT NULL,
    reads BIGINT NOT NULL CHECK (reads >= 0),
    PRIMARY KEY (content_type, content_id, read_day)
);

-- Each immutable Redis counter batch is applied at most once to PostgreSQL.
CREATE TABLE content_read_batches (
    id UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
