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

## Separate web and worker processes (first Azure migration step)

The default startup still runs everything together. The optional `web` profile
serves HTTP/CMS and records transactional jobs, but disables JobRunr workers,
outbox polling and ALL Spring scheduled tasks. That includes journal publishing,
read-statistics flushing and media cleanup, not only emails. A separate `worker`
profile runs those tasks without an HTTP server or servlet security. Both profiles
disable the separate JobRunr dashboard by default.

From the repository root, use two terminals:

```powershell
# Terminal 1: replaces the normal combined backend command.
mvn spring-boot:run "-Dspring-boot.run.profiles=dev,web"

# Terminal 2: continuous background worker, no website port.
mvn spring-boot:run "-Dspring-boot.run.profiles=worker"
```

Do not run a combined backend alongside the split pair. Never combine `web` and
`worker` profiles. Keep `web` after `dev` so its dashboard setting wins. These
commands are optional and are NOT extra processes to add to the normal startup.
Two JVMs use more local RAM; the normal combined command is preferable when local
memory is tight. Check host RAM before testing the split arrangement.
The worker enables Spring's `spring.main.keep-alive` so it stays alive without an
HTTP listener, even if its other threads are daemon threads.
[Spring lifecycle documentation](https://docs.spring.io/spring-boot/reference/features/spring-application.html#features.spring-application.virtual-threads).

Both processes need the SAME database, Redis configuration, SMTP settings and
media directory. Run from the same root directory locally, or set the same
absolute `MEDIA_STORAGE_DIRECTORY` in both terminals. Files are still local at
this stage; different machines/containers require shared storage until Blob
Storage is implemented. Custom database and SMTP environment values set in one
terminal are not automatically inherited by another terminal.

The worker must remain running for queued work and periodic publication checks.
Stopping it leaves committed jobs pending; restarting it resumes dispatch and
JobRunr recovery. The web process keeps accepting work while the worker is down.
No schema, transaction, retry or handler changes are part of this step. CMS job
metadata remains available, but the dedicated JobRunr dashboard is off in these
profiles. Existing individual-worker and scheduling properties can override role
defaults; do not enable them in a web-only production deployment.

This is NOT yet the scale-to-zero deployment. The worker still polls PostgreSQL
and must not be deployed as a sleeping event job. Next steps are finite
queue-triggered work, durable retries/reconciliation and external publication
wakeups, followed by shared Blob media storage and production origin/session
configuration. The [low-cost proposal](docs/AZURE_LOW_COST_PLAN.md) describes that
remaining work. No Azure services are created by selecting these local profiles.

Configuration checks: `ApplicationRoleTests` exercises all four actual scheduled
components under the role profiles. `WorkerApplicationIntegrationTests` starts
the real non-web Spring context with isolated PostgreSQL/Redis and verifies that
both committed contact emails complete through JobRunr. Mock SMTP avoids sending
messages externally. The latter test needs Docker and adequate host memory.

## Optional finite Azure Storage Queue route (in development)

This is an opt-in implementation, not yet a replacement for normal startup.
`jobs.delivery=storage-queue` creates new jobs with a separate `delivery_mode`.
V15 preserves existing rows as `jobrunr`; its dispatcher never takes over queue
rows. Drain existing pending/running JobRunr work before switching the website.
Do not rewrite old history or switch ownership while old workers are executing.

The application saves its job in PostgreSQL and sends only `id:execution-uuid`
after commit. Rollback sends nothing. Failed notification does not turn an
already-saved contact form into a failure; the SQL row remains recoverable.
Manual retry changes the execution UUID, so stale messages cannot execute the
new run. No contact message bodies enter the transport or notification logs.

`queue-worker` starts without HTTP, JobRunr, scheduled tasks or keep-alive. It
receives at most one message, processes it, then the application main method
closes Spring and exits. Empty queues exit too. A received message is invisible
for five minutes. SQL commits an attempt and a five-minute lease before handler
execution; the handler and result run under the SQL row lock. Overlapping
messages cannot concurrently execute the same row. Completion is acknowledged
only after commit; lost acknowledgements replay harmlessly. Process death leaves
a recoverable lease and consumes an attempt. Deferred/duplicate deliveries do not
consume attempts until a new claim can actually run.

Failures roll back handler database changes, persist a sanitized exception class
and retry after 5, 20, 80 and 300 seconds, with five total attempts by default.
Final failure invokes the existing handler failure callback. The transport's
visibility is updated for a retry; if that fails, SQL and later redelivery still
retain the work. SMTP's existing accepted-before-commit duplicate risk remains.
There is no safe general-purpose Java thread kill: a production Container Apps
Job must have a runtime timeout (start with 180 seconds, below the SQL lease),
and existing SMTP/image bounds still apply.

`queue-reconcile` sends fresh notifications for at most 100 due pending or expired
running queue jobs and exits. It does NOT restart failed jobs or steal JobRunr
jobs. It deliberately can emit duplicate notifications. Run it again for a larger
backlog; schedule it externally for recovery. No web-process polling is added.
Malformed transport messages are removed without executing SQL work or logging
message contents; application failures remain in the SQL failed-job history.
Keep queue write credentials private to the application.

### Local opt-in commands

Check host memory first. Azurite starts only with its explicit profile; no Azure
account or cloud resource is needed. Keep normal startup for daily work until
this route's integration checks are green. From the repository root:

```powershell
# Start only the local queue emulator, in addition to the normal DB/Redis/Mailpit.
docker compose --profile queue up -d azurite

# One-time queue creation; this process exits.
mvn spring-boot:run "-Dspring-boot.run.profiles=queue-init"

# Replaces the combined backend or dev,web command; do not run both.
mvn spring-boot:run "-Dspring-boot.run.profiles=dev,web,queue"

# Separate terminal: one notification, then exit. Repeat for remaining messages.
mvn spring-boot:run "-Dspring-boot.run.profiles=queue-worker"

# Repair missed notifications/expired leases, then exit.
mvn spring-boot:run "-Dspring-boot.run.profiles=queue-reconcile"
```

Default connection `UseDevelopmentStorage=true` addresses local Azurite only.
`JOBS_QUEUE_CONNECTION_STRING` and `JOBS_QUEUE_NAME` override it. Share the same
DB/media/queue configuration across producer, worker and reconciler. Cloud
connection strings belong in secrets, not committed files. `queue-init` explicitly
creates the configured queue; ordinary web/worker starts do not provision it.
The SDK uses raw text messages, not Base64; other message clients must use the
same encoding. The Azure scaler only observes queue length.
Stop task-owned Azurite when finished; its named volume retains queue data.

**Still missing before public deployment:** Container Apps event scaler/image
configuration, externally triggered scheduled publications/statistics/media
maintenance, measured boot/runtime limits, shared Blob storage and origin/session
changes. Azurite alone does not automatically start JVMs. Locally the worker is
started manually; in Azure the event scaler will start the same finite process.
The queue profiles disable periodic maintenance and must not replace your normal
running site before those external triggers exist. This step alone is not the
EUR 3-6 production architecture.

Checks: `QueueTransportTests` covers the after-commit callback and message
protocol; `QueueExecutionIntegrationTests` uses real PostgreSQL for rollback,
leases, duplicates, retry timing, stale generations and reconciliation;
`StorageJobMessagesIntegrationTests` exercises the actual Azure SDK against
Azurite. The actual process lifecycle is checked separately; production scaling
still needs deployment validation. Validation on 2026-10-18: 26 focused role/transport/contact/chat tests pass.
Subsequently all eight real PostgreSQL queue execution tests and the Azure SDK
visibility/receipt test against Azurite passed, in separate guarded runs. Those
runs used bounded JVM/container memory; minimum available host RAM was 1.68 GiB
and 1.39 GiB respectively. Test containers were closed afterward. The development
database, Redis and Mailpit were untouched.

The actual headless Spring worker/delivery test subsequently passed too: Spring
started without HTTP, both contact email jobs completed through JobRunr with mock
SMTP, and the worker/context stopped cleanly. The developer explicitly authorized
this bounded focused check with approximately 2 GiB available. It ran with
128/256 MiB Maven/test heaps, capped PostgreSQL/Redis containers, a 1.5 GiB
admission floor and an unchanged 1 GiB emergency-stop floor. Minimum free host RAM
was 1.10 GiB; the guard did not abort. All test containers were closed afterward.

The finite command's main-method/process lifecycle is now verified by
`FiniteQueueProcessIntegrationTests`: six child JVMs naturally exit for queue
initialization, empty work, reconciliation, successful email processing, replay
without a second email, and broker failure (nonzero exit). SQL completion,
transport acknowledgement and one actual Mailpit delivery are asserted. The
process check passed with at least 1.56 GiB free during its successful run.

Comprehensive backend verification subsequently passed too: 126 remaining tests
through Maven `verify`, plus the separately passed process test, give **127 tests,
zero failures/errors/skips**. Spotless and executable-JAR packaging passed.
Coverage was split to avoid three JVMs at once: the process test ran inside Maven
(no Surefire fork), and all other test classes ran sequentially in fresh bounded
forks. No test/assertion was omitted across these two parts. The verify run kept
at least 1.13 GiB available; all task-owned containers were cleaned up.

An earlier three-JVM process-test harness was stopped by the unchanged 1 GiB
memory guard. The successful retry reduced harness process count rather than
relaxing assertions, timeouts or the emergency floor. The developer explicitly
authorized these bounded runs near 2 GiB; the normal 3 GiB project rule in
CLAUDE.md remains the default for future full suites/builds. This validates the
current local queue foundation, not automatic Azure scaling, external publication
triggers, Blob storage, or the rest of the proposed production migration.

References: [Azure Java queue SDK](https://learn.microsoft.com/en-us/azure/storage/queues/storage-quickstart-queues-java),
[queue visibility API](https://learn.microsoft.com/en-us/java/api/com.azure.storage.queue.queueclient),
[event-driven Container Apps Jobs](https://learn.microsoft.com/en-us/azure/container-apps/tutorial-event-driven-jobs).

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
