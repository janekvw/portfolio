# Background jobs and monitoring

## Execution and workers

JobRunr OSS 9.0.1 manages background worker threads inside the Spring application.
It stores job state in PostgreSQL, retries failures, detects stopped worker
servers, and provides its own dashboard. Redis remains responsible for read
statistics; it no longer transports jobs.

The existing handlers still do the application work:

- Image variants: validate/decode the uploaded source, resize it, then mark it READY.
- Contact notification: send the saved message to the configured SMTP recipient.
- Visitor confirmation: independently acknowledge the submission to its sender.
- Journal publication: update the live search projection and invalidate the local cache.

No job chains or paid JobRunr features are introduced. These jobs are
independent. Future sequencing can be designed separately when a feature needs it.

## Dashboard

Start the backend with the `dev` profile, then open http://localhost:8000 or use
**Background tasks** in the CMS. The browser asks for HTTP Basic credentials:
the same configured `ADMIN_USERNAME` and `ADMIN_PASSWORD` as the CMS, but a
separate login from the CMS session. The dashboard refuses to start with blank
credentials. It is disabled outside development unless explicitly enabled.

The dashboard shows scheduled/enqueued, processing, succeeded and failed jobs,
exception messages and stack traces, execution state history, and worker servers.
Use its requeue action to retry a failed job. Existing image retry controls in the
CMS also work; those create a fresh JobRunr execution while preserving the old
failed execution. Job arguments contain identifiers, never contact message bodies.
Exception details can contain operational information, so the dashboard is private.

A stopped worker is different from a handler that never returns. JobRunr can
recover work from stopped servers, but OSS does not provide a general job timeout
that safely terminates arbitrary Java code. SMTP has connection/read/write
timeouts; image uploads have file-size and dimension limits. Diagnose unusually
long processing through the job details, worker health and application logs.

| Setting | Default / purpose |
| --- | --- |
| `JOBS_WORKER_ENABLED` | `true`; disables both workers and outbox forwarding when false |
| `JOBS_WORKER_COUNT` | `4` worker threads per application instance |
| `JOBRUNR_DASHBOARD_ENABLED` | `true` in dev, otherwise `false` |
| `JOBRUNR_DASHBOARD_PORT` | `8000` |
| `jobs.dashboard.public-url` | CMS dashboard link; defaults to `http://localhost:8000` |
| `jobrunr.background-job-server.poll-interval-in-seconds` | `5` seconds |
| `jobs.outbox.interval-ms` | `1000` ms |
| `jobrunr.jobs.delete-succeeded-jobs-after` | `720h` / 30 days |

A new job can wait for the next outbox tick and worker poll; asynchronous means
it need not complete before the HTTP response. No separate worker command is
needed locally. In deployment, keep port 8000 private or put it behind an
authenticated HTTPS reverse proxy, and set the CMS dashboard link accordingly.
JobRunr starts its own HTTP listener; Spring Security's CMS session rules do not
protect that separate port. Set non-default admin credentials for deployment.

## Transactional handoff

`JobQueue.enqueue` inserts into `background_jobs` in the caller's transaction.
Saving contact/content and requesting work therefore succeed or roll back
together. This small outbox remains because JobRunr OSS scheduling does not
participate in Spring's application transaction automatically.

`JobOutboxDispatcher` forwards committed rows to JobRunr. Each row has a stable
UUID and a dispatch timestamp. The dispatcher locks rows with `FOR UPDATE SKIP
LOCKED`, checks for that UUID in JobRunr, creates it if missing, and records the
handoff. A crash after JobRunr accepts a job but before marking the outbox does
not create another JobRunr job on replay. Previously dispatched jobs are not
recreated after JobRunr's normal history cleanup.

JobRunr owns worker allocation, heartbeats, retries and retry timing. The
application no longer implements Redis streams, consumer acknowledgements,
worker leases or retry backoff. `BackgroundJobs.execute` runs a handler and its
application result in one transaction, with an outbox-row lock. Already completed
work is skipped. A small JobRunr filter reflects terminal failures and manual
requeues into image/application state. The dashboard is the source for execution
attempts and processing history; old SQL lease/counter columns remain for legacy
history, not worker coordination.

Repeated pending publication requests coalesce by type and target. Publication
handlers read the latest committed live revision rather than a stale payload.

## Migration and history

Applied Flyway migrations are immutable. V7/V8 introduced the former SQL/Redis
worker. V9-V11 preserve an earlier JobRunr evaluation and restoration. V12 adds
the final JobRunr handoff identifiers and releases old RUNNING leases after the
old worker is stopped. Do not run an old application version against this schema
alongside the new one during the handoff.

Pending work is forwarded on startup. Existing failed work is imported into
JobRunr as failed, without automatically executing it. Existing successes stay in
`background_jobs` and are never re-sent or fabricated as new JobRunr executions.
The old transitional `job_outbox` and any prior JobRunr tables are preserved.
The authenticated `/api/admin/jobs` endpoint remains available for application
outbox/legacy metadata; use JobRunr for current worker and execution monitoring.

## Reliability and retries

New jobs normally have five total attempts (four retries); JobRunr applies its
retry backoff. Exceptions propagate to JobRunr so its dashboard retains the cause
and stack trace. Terminal image failures retain their source for retry; retry
returns the image to QUEUED and successful completion marks it READY.

Delivery is **at least once**. Already-notified contact messages are skipped, but
SMTP cannot participate in the application transaction. A crash after SMTP
accepts a message but before the database commits can cause a duplicate email.
A mail provider with idempotency keys would be needed to close that gap.

## Images, search and caching

Public image requests only expose READY images. Private source files are removed
after the processing transaction commits. Rollback retains the source, and
partially written variants cannot pass the READY check. Daily cleanup retains
sources belonging to unfinished or failed images. Back up media with PostgreSQL;
multiple worker instances need shared media storage.

Journal search uses PostgreSQL English/Dutch dictionaries, weighted title,
summary/body vectors and GIN indexes. Only live snapshots are indexed. Search
also checks the current live revision so stale projections cannot expose drafts.
The Caffeine detail cache has at most 200 entries and a ten-minute expiry, uses
revision/language keys, and checks current publication visibility before serving
cached content. Revision keys keep application instances correct without requiring
a distributed invalidation channel.

## Verification

Run `.\mvnw.cmd verify` with Docker available, and `npm run check` from `frontend/`.
Tests use isolated PostgreSQL/Redis/Mailpit containers. JobRunr integration tests
start real worker threads and cover transactional rollback, stable-ID handoff
replay, automatic retry, terminal exception details, manual retry, and preservation
of legacy failures. Application tests cover image processing/rollback, private
search revisions, publication coalescing, statistics concurrency and admin/CSRF.

References: [Spring integration](https://www.jobrunr.io/en/documentation/configuration/spring/),
[dashboard](https://www.jobrunr.io/en/documentation/background-methods/dashboard/).

## Editable contact emails

Contact submissions now queue independent owner-notification and visitor-confirmation
jobs. Each has its own delivery marker and retries. Templates and previews are
available in CMS Settings; see [EMAILS.md](EMAILS.md). New submissions save their
English/Dutch language. V13 adds the templates and receipt timestamp without
emailing historical contacts.
