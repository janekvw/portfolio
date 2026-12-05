-- Existing work remains owned by JobRunr. Opt-in queue work has a separate owner.
ALTER TABLE background_jobs ADD COLUMN delivery_mode VARCHAR(20) NOT NULL DEFAULT 'jobrunr'
    CHECK (delivery_mode IN ('jobrunr', 'storage-queue'));
CREATE INDEX background_jobs_queue_recovery ON background_jobs(available_at, id)
    WHERE delivery_mode='storage-queue' AND status IN ('PENDING', 'RUNNING');
