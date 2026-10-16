# Read statistics

Project and journal detail pages display an approximate read count. Open
`/admin/statistics` to compare popular content over the last 7 or 30 days, view
all-time totals, and expand daily counts. Days use UTC; rankings are paginated.
The daily bar chart supports hover, touch, and keyboard arrow keys. Exact daily
figures remain available below it. Popular content uses comparison bars and
separate period/all-time figures rather than a cramped table.
No historical visits are invented when the feature is installed.

## What counts

The Vue `ReadCounter` starts after content loads and counts ten seconds while
the document is visible. Switching tabs pauses the timer. Leaving the page
cancels it. This measures attention to an open page, not proof that a person read
the entire article. It does not require scrolling or reaching a particular heading.

A random UUID in `sessionStorage` identifies the current tab session. Redis keeps
a SHA-256 digest in a per-content deduplication key with a 30-minute TTL, counting
at most once per content item per tab session during that period. No IP address,
browser fingerprint, referrer, or raw session UUID is stored in the statistics
database. Separate tabs or sessions can count separately; these are not unique
visitor totals. Developer tools, bots, and modified clients can influence counts.

Signed-in admin visits are excluded server-side. The frontend also skips collection
when Do Not Track or Global Privacy Control is enabled. A failed statistics
request never blocks the article or displays an unrelated page error. Only
existing projects and currently published journals can be counted or queried.
Cross-site browser POSTs are rejected; JSON requests use the normal same-origin
policy. The anonymous write endpoint is separate from protected CMS mutations.

## Why Redis

`ReadStatistics.record` uses one Lua script to create the temporary deduplication
key and increment a hash counter atomically. Concurrent requests cannot both pass
the same deduplication check. Expiry happens inside Redis without a cleanup job.
The counters contain only a UTC day, content type, content ID, and number.

Every thirty seconds `ReadStatisticsFlusher` atomically renames active counters
into an immutable batch and registers it as pending. New reads immediately go
into a fresh active hash. A transaction applies the batch to PostgreSQL daily
totals and inserts a unique batch UUID into `content_read_batches`. A replay of
the same batch is skipped. Redis removes the batch only after SQL commits.

This handles concurrent flushers, database rollback, and a crash between SQL
commit and Redis cleanup without double counting. Unfinished batches stay in
Redis for retry. Counts shown publicly and in the CMS come from PostgreSQL and
normally lag by at most about thirty seconds, longer if services are unavailable.
The batch UUID ledger is retained; no automatic statistics retention policy is
introduced in this first version.

Redis has AOF persistence, but this is analytics rather than a financial ledger:
a sudden Redis storage loss can lose unflushed counts and deduplication keys.
Durable PostgreSQL totals remain. There is no fallback that writes a database
row for every page visit while Redis is unavailable. Jobs have a separate SQL
outbox precisely because their delivery guarantees need to be stronger.

## Local test

1. Run the normal commands in [STARTUP.md](STARTUP.md), including Compose's Redis.
2. Open a public project or journal detail page in a private browser window,
   signed out of the CMS. Browser tracking preferences can disable collection.
3. Keep it visible for at least ten seconds. Reloading within thirty minutes
   should not add another read for the same item and tab session.
4. After the next aggregation tick, open `/admin/statistics` in your normal
   signed-in window, or refresh the public page, to see the persisted count.

The tests exercise Redis and PostgreSQL in isolated Testcontainers, including
concurrent deduplication, key expiry, simultaneous reads and flushes, batch
rollback/replay, unpublished content, and admin access. Frontend tests use a fake
clock to verify visible-time accounting and cleanup without waiting ten seconds.
