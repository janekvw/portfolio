-- JobRunr migration was applied locally before tool selection was reconsidered.
-- Keep V9 and its data intact, and restore the previously working Redis worker.
ALTER TABLE legacy_background_jobs RENAME TO background_jobs;

-- Reconcile anything the transitional worker completed. Do not re-send it.
UPDATE background_jobs b SET
    status=CASE WHEN o.completed_at IS NOT NULL THEN 'SUCCEEDED'
        WHEN o.failed_at IS NOT NULL THEN 'FAILED' ELSE b.status END,
    finished_at=coalesce(o.completed_at, o.failed_at, b.finished_at),
    locked_until=NULL, lock_token=NULL, redis_dispatched_at=NULL
FROM job_outbox o
WHERE o.id=md5('portfolio:legacy-job:' || b.id::text)::uuid;

-- Preserve any genuinely new tasks created during the transitional period.
INSERT INTO background_jobs(type, target, status, created_at, available_at, finished_at)
SELECT type, target,
    CASE WHEN completed_at IS NOT NULL THEN 'SUCCEEDED'
        WHEN failed_at IS NOT NULL THEN 'FAILED' ELSE 'PENDING' END,
    created_at, available_at, coalesce(completed_at, failed_at)
FROM job_outbox WHERE legacy_status IS NULL
ON CONFLICT (type, target) WHERE status IN ('PENDING', 'RUNNING') DO NOTHING;

-- Retain transitional outbox/JobRunr tables for inspection; do not discard history.
