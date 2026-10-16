-- Preserve the application outbox and historical results. JobRunr owns execution.
ALTER TABLE background_jobs ADD COLUMN jobrunr_id UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE background_jobs ADD COLUMN jobrunr_dispatched_at TIMESTAMPTZ;
CREATE UNIQUE INDEX background_jobs_jobrunr_id ON background_jobs(jobrunr_id);

-- The old worker is no longer running. JobRunr will claim unfinished work.
UPDATE background_jobs SET status='PENDING', locked_until=NULL, lock_token=NULL
WHERE status='RUNNING';
