-- Preserve the old execution history rather than rewriting applied migrations.
ALTER TABLE background_jobs RENAME TO legacy_background_jobs;

CREATE TABLE job_outbox (
    id UUID PRIMARY KEY,
    type VARCHAR(40) NOT NULL,
    target VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    dispatched_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    failed_at TIMESTAMPTZ,
    legacy_status VARCHAR(20),
    legacy_error VARCHAR(200)
);
CREATE UNIQUE INDEX job_outbox_active_target ON job_outbox(type, target)
    WHERE completed_at IS NULL AND failed_at IS NULL;
CREATE INDEX job_outbox_undispatched ON job_outbox(created_at) WHERE dispatched_at IS NULL;

-- Stable IDs make importing/replaying an outbox row safe after a restart.
INSERT INTO job_outbox(id, type, target, created_at, available_at, completed_at,
    failed_at, legacy_status, legacy_error)
SELECT md5('portfolio:legacy-job:' || id::text)::uuid, type, target, created_at,
    CASE WHEN status='RUNNING' THEN CURRENT_TIMESTAMP ELSE available_at END,
    CASE WHEN status='SUCCEEDED' THEN coalesce(finished_at, created_at) END,
    CASE WHEN status='FAILED' THEN coalesce(finished_at, created_at) END,
    status, last_error
FROM legacy_background_jobs;
