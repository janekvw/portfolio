-- V10 cleared transitional worker leases. Return only unfinished imported work
-- without a lease to the Redis queue; never replay completed or failed tasks.
UPDATE background_jobs b SET
    status='PENDING', locked_until=NULL, lock_token=NULL, redis_dispatched_at=NULL
WHERE b.status='RUNNING' AND b.locked_until IS NULL
    AND EXISTS (
        SELECT 1 FROM job_outbox o
        WHERE o.id=md5('portfolio:legacy-job:' || b.id::text)::uuid
            AND o.completed_at IS NULL AND o.failed_at IS NULL
    );
