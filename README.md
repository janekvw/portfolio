# Portfolio

A learning project using Java 21, Spring Boot, Vue 3, Vite, Bulma, and PostgreSQL.

For daily startup commands, see [STARTUP.md](STARTUP.md).
For formatting, linting, and GitHub Actions checks, see [QUALITY.md](QUALITY.md).
For responsive layouts and accessibility checks, see [ACCESSIBILITY.md](ACCESSIBILITY.md).
For background jobs, retries, and publication search, see [JOBS.md](JOBS.md).
For editable contact notifications, visitor confirmations and placeholders, see [EMAILS.md](EMAILS.md).
For Redis-backed read counts and the private statistics page, see [ANALYTICS.md](ANALYTICS.md).

## Local development

Run commands from the repository root unless noted otherwise.

### Database

Start Docker Desktop, then start PostgreSQL, Redis, and local email in the background:

```powershell
docker compose up -d --wait
```

Docker Compose reads `compose.yaml`. The `db` service uses the official PostgreSQL
18 image. The named volume `postgres_data` keeps database files when the container
is recreated. Port 5432 is exposed only on this computer's loopback interface.

Local connection settings:

| Setting | Value |
| --- | --- |
| Host | `localhost` |
| Port | `5432` |
| Database | `portfolio` |
| Username | `portfolio` |
| Password | `portfolio_local` |

These credentials are for local development only. PostgreSQL uses the environment
variables to initialize an empty data volume; changing them later does not update
existing database users or passwords.

Open a SQL prompt:

```powershell
docker compose exec db psql -U portfolio -d portfolio
```

Try `SELECT current_database();` and use `\q` to exit.

Check status with `docker compose ps`. Stop the database with `docker compose stop`.
`docker compose down` removes the container and network but retains the volume.
Adding `--volumes` deletes the stored database data.

Spring connects to PostgreSQL and runs Flyway migrations on startup. The API reads
projects through Spring Data JPA and Hibernate. Flyway owns schema changes;
Hibernate validates the entity mappings rather than creating or altering tables.

### Migrations

SQL migrations live in `src/main/resources/db/migration/`. For example,
`V1__create_projects.sql` creates the projects table. The two underscores separate
the version from its description. Flyway records applied migrations in
`flyway_schema_history`, similar to Laravel's `migrations` table.

After a migration has run, add a new version for further changes instead of editing
the applied file. Flyway checks its checksum on later startups.

`application.properties` contains local database defaults. Override them with
`DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` environment variables when needed.
`DB_URL` is a JDBC URL, for example `jdbc:postgresql://localhost:5432/portfolio`.

### Backend

With the database running, in a terminal:

```powershell
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

The API is available at http://localhost:8080/api/projects.
Get one project at `/api/projects/{id}`, using an ID from the list response.
An unknown ID returns HTTP 404; a nonnumeric ID returns HTTP 400.
The `dev` profile enables `DevelopmentProjectSeeder`. It inserts one sample project
only when the projects table is empty, preserving existing rows and edits.
If all projects are deleted, the next development startup seeds the table again.
Without the `dev` profile, the seeder does not run. Do not enable it in production.

Run backend tests with `mvn test`. Docker must be running: database integration
tests use disposable PostgreSQL and Redis containers via Testcontainers, separate from your
local database. Controller tests mock the repository and do not need a database.

### Frontend

In a second terminal:

```powershell
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. Vite forwards `/api` requests to Spring on port 8080.
Click a project title to open `/projects/{id}`. Vue Router selects the page, and
the detail page fetches `/api/projects/{id}` from Spring. Unknown projects and
unrecognized page URLs display a not-found view.

### Project case studies

Migration `V2__add_project_case_study.sql` adds optional `challenge`, `approach`,
and `outcome` text columns. After Spring starts, refresh the projects table in
your database client and edit these fields on an existing row. Save your edits,
then refresh the project detail page. Empty or whitespace-only sections are hidden.
Text is displayed as plain text with line breaks preserved; HTML is not rendered.
The development seeder leaves these fields empty for you to write your own content.

### Contact messages

The contact page posts JSON to `POST /api/contact`. Spring validates name (required,
up to 100 characters), email (required, valid format, up to 254 characters), and
message (required, up to 5000 characters). Values are trimmed before validation.
Invalid input returns HTTP 400 with field errors; a saved message returns HTTP 201.

Flyway migration `V3__create_contact_messages.sql` creates `contact_messages`.
Messages are stored in PostgreSQL and then emailed to the configured fixed inbox. In your VS Code database client,
refresh the tables and open `contact_messages` to read submissions, newest first
by `created_at`. There is no public endpoint for reading messages.

After adding this feature, restart Spring with the command in `STARTUP.md` so Maven
loads the validation dependency and Flyway applies the migration. The normal
frontend startup command is unchanged. Automated tests use an isolated database.

Local email is captured by Mailpit at http://localhost:8025. Start it with
`docker compose up -d --wait` alongside PostgreSQL. SMTP listens on localhost:1025;
no real mailbox is involved. Mailpit messages are temporary; PostgreSQL is the
persistent inbox. SMTP delivery runs through PostgreSQL-backed JobRunr jobs with automatic
retries, managed workers, and a private dashboard; see [JOBS.md](JOBS.md). The HTTP submission
succeeds once the message and its outbox entry are saved.

Spam protection:
- Five POST attempts per remote IP in a fixed 15-minute window, including invalid
  submissions. Excess attempts return 429 and Retry-After. The limiter is in memory,
  bounded to 10,000 IP entries, and resets on restart. Multiple backend instances
  will require shared limits (for example Redis) or an edge rate limiter.
- A hidden website honeypot silently discards filled-in submissions.
- Cloudflare Turnstile tokens are verified server-side before saving or emailing.
  Missing, invalid, expired, and reused production tokens are rejected. Verification
  outages fail closed. Tokens are never stored in the database.

The Spring dev profile and Vite development server use Cloudflare's public test
keys. These exercise the integration but do NOT provide real bot protection.
Internet access is required even locally. Never deploy with the dev profile.

Before production, create a Turnstile widget restricted to your website hostname:
- Build the frontend with `VITE_TURNSTILE_SITE_KEY` set to its public site key.
- Set backend `TURNSTILE_SECRET_KEY` and `TURNSTILE_HOSTNAME` to its private secret
  and your exact hostname (without protocol or path). Keep the secret out of Git
  and frontend environment variables. Without a secret, submissions fail closed.
- Set `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_AUTH`, and
  `MAIL_TLS` for your SMTP provider, plus `CONTACT_MAIL_FROM` and `CONTACT_MAIL_TO`.
  Visitor addresses are used only as Reply-To, never as the sender or recipient.
- Forwarded headers are ignored by default to prevent spoofed IP bypasses. The server's
  compose file turns them on, because there Caddy sets the visitor's real address.
  Locally Vite proxies requests, so local browsers share the proxy's IP quota.
- For flags on the high score list, turn on IP geolocation in Cloudflare and set
  `GAME_COUNTRY_HEADER=CF-IPCountry`. Without it the list shows no flags.
- Decide on message retention and notification retries before opening the inbox
  publicly. An authenticated admin inbox can be added later.

References: [Mailpit Docker setup](https://mailpit.axllent.org/docs/install/docker/),
[Turnstile testing keys](https://developers.cloudflare.com/turnstile/troubleshooting/testing/),
[server-side validation](https://developers.cloudflare.com/turnstile/get-started/server-side-validation/).

### Docker images

| Image | Build | Contains |
| --- | --- | --- |
| Application | `docker build -t portfolio-app .` | Spring, without passwords |
| Web server | `docker build -t portfolio-web frontend` | The Vue pages and Caddy |

Caddy serves the pages, passes `/api` on to Spring and arranges HTTPS. Its settings are in
[Caddyfile](frontend/Caddyfile).
On the server Caddy only accepts connections from Cloudflare, so a visitor cannot skip it by
using the server's address. A new server therefore needs its DNS records unproxied (grey) until
Caddy has its first certificate.

[deploy/compose.yaml](deploy/compose.yaml) runs both on a server, together with PostgreSQL and
Redis. Copy [deploy/.env.example](deploy/.env.example) to `.env` next to it, fill it in and run
`docker compose up -d --wait`. Never run `docker compose down -v` there: it deletes the database
and the uploaded images.

The captcha's public key is needed while building the web server:
`--build-arg VITE_TURNSTILE_SITE_KEY=...`.

### Deploying

[deploy.yml](.github/workflows/deploy.yml) puts a version live with
[deploy/deploy.sh](deploy/deploy.sh). It runs after a person's push to `master` once the images
are built, by hand from the Actions tab, and every night for the updates Dependabot merged that
day. The script fetches that commit's compose file and images, waits until everything is healthy
and otherwise starts the previous version again. It keeps the running version as `VERSION` in
`.env`. By hand on the server: `sudo -u deploy portfolio-deploy <commit sha>` or `rollback`.

GitHub logs in as the user `deploy`, whose key may only run that script. It needs, under
Settings > Secrets and variables > Actions:

| Name | Kind | Value |
| --- | --- | --- |
| `DEPLOY_SSH_KEY` | secret | the private key of the deploy user |
| `DEPLOY_HOST` | variable | the server's IP address |
| `DEPLOY_KNOWN_HOSTS` | variable | `<IP address> <the server's /etc/ssh/ssh_host_ed25519_key.pub>` |

### Search engines

Spring serves `/robots.txt` and `/sitemap.xml` ([seo](src/main/java/nl/janek/portfolio/seo)). The
sitemap lists the fixed pages, every project and every published journal entry. It is kept in
memory and rebuilt after a `PublicContentChanged` event, which the project CMS and the journal
publication job send. Caddy answers addresses the Vue router does not know with status 404; a
unit test keeps its list of routes equal to [router.js](frontend/src/router.js). Pages set their
own description, and the CMS and missing pages ask search engines not to list them.

### Backups

Every night at 01:30 UTC [backup.sh](deploy/backup.sh) copies the database and the uploaded
images to `/srv/portfolio/backups` and keeps a week of them. It runs from
[portfolio-backup.timer](deploy/portfolio-backup.timer); `systemctl list-timers` shows the next run.
The copies stay on the server, so they help after a mistake, not when the server is lost; the
hosting provider's own snapshots cover that. Keep `.env` in a password manager: it is not copied.

To put a copy back, from `/srv/portfolio` (pick the files by their date):

```bash
docker compose stop app
docker compose exec -T db pg_restore -U portfolio -d portfolio --clean --if-exists < backups/database-<date>.dump
docker run --rm -i -v portfolio-live_uploads:/data postgres:18 tar -C /data -xzf - < backups/uploads-<date>.tar.gz
docker compose start app
```

Stop either development server with Ctrl+C in its terminal.
