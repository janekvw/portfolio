# Daily startup (PowerShell in VS Code)

## 1. Terminal 1: database and local email, then backend

Run each command in order. Wait for Docker to start and the database to be healthy
before starting Spring.

```powershell
cd C:\Users\janek\Documents\Projects2026\portfolio
docker desktop start
docker compose up -d --wait
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Leave this terminal running. Spring applies pending migrations automatically.
The `dev` profile adds one sample project only if the projects table is empty.
It also adds a long illustrated journal entry only if the journal is empty:
http://localhost:5173/journal/the-long-way-home. The sample has six illustrations
and is published for local testing. Existing journal entries and edits are
preserved. Set `JOURNAL_DEMO_ENABLED=false` before starting Spring to disable
sample creation (also prevents it returning after deleting every journal entry).
Existing rows and edits are preserved. Deleting every project allows the sample
to be inserted again on the next development startup.

## 2. Terminal 2: frontend

Open a second VS Code terminal:

```powershell
cd C:\Users\janek\Documents\Projects2026\portfolio\frontend
npm run dev
```

Leave this terminal running too.

## 3. Open the website

- Website: http://localhost:5173
- API: http://localhost:8080/api/projects
- Local email inbox (Mailpit): http://localhost:8025
- Private CMS: http://localhost:5173/admin (configure your account below)

Submit the contact form to see the notification in Mailpit. Messages are also
saved in the `contact_messages` database table. Local CAPTCHA uses Cloudflare's
public test keys automatically, so no account setup is needed for development;
it still needs internet access. These test keys do not block real bots.

The form allows five attempts per IP every 15 minutes. Local requests through
Vite share one IP quota. Restarting Spring resets this development limit.

## Stop when finished (not part of startup)

Press **Ctrl+C** in each running terminal to stop the frontend and backend.
Then stop the database and Mailpit from the project root:

```powershell
cd C:\Users\janek\Documents\Projects2026\portfolio
docker compose stop
```

Your database data is retained.

## Only when needed

Install frontend dependencies on first setup or after dependency changes
(run from `frontend/`, before `npm run dev`):

```powershell
npm ci
```

Check database status (run from the project root):

```powershell
docker compose ps
```

If port 5173 or 8080 is already in use, check for an existing development server
in another terminal and stop it with Ctrl+C before starting another.

## Languages

Use the language selector in the navigation to switch between English and Dutch.
The initial language follows the first supported language in the browser's ordered
preferences (including `nl-NL`, `nl-BE`, and English variants). An explicit choice
is saved in local storage and restored on the next visit; automatic detection
is not saved as a manual preference. Unsupported languages fall back
to English.

Frontend translations live in `frontend/src/locales/en.json` and
`frontend/src/locales/nl.json`. Keep the same keys in both files. Components use
Vue I18n's `t('contact.heading')` to look up the current translation.
`frontend/src/i18n.js` configures the languages and updates the document language.

Contact submissions send an `Accept-Language` header. Spring resolves validation
messages from `src/main/resources/messages.properties` (English) and
`src/main/resources/messages_nl.properties` (Dutch). For example,
`@NotBlank(message = "{contact.name.required}")` references a translation key.

Project content is edited in the CMS, with separate English and Dutch fields.
Public project requests send `Accept-Language`; empty Dutch fields fall back
to English. Interface translations remain in the JSON files.

## Private CMS account

Before starting Spring in Terminal 1, set your username and password for that
terminal session. The password prompt hides your input and keeps it out of shell
history. Use at least 8 characters (at most 72 UTF-8 bytes).

```powershell
$env:ADMIN_USERNAME = 'janek'
$cmsPassword = Read-Host 'Choose your CMS password' -AsSecureString
$env:ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $cmsPassword).Password
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Open http://localhost:5173/admin and sign in. You can create, edit, and delete
projects, including English and Dutch introductions, case studies, and image
galleries. Saving projects updates the public website immediately. Use the
Journal section at `/admin/journal` to write English/Dutch entries with a cover
image and the free Tiptap visual editor (no license key required). The journal
workspace is wider and supports private drafts, revision history, restoration,
and scheduled publishing. Saving a draft does not update the live story; use
**Publish now** explicitly. See [CONTENT.md](CONTENT.md) for the workflow.

Images are stored in `uploads/` in the project root; descriptions and associations
are stored in PostgreSQL. Keep both when making backups. Set
`MEDIA_STORAGE_DIRECTORY` to use another storage location. Restart Spring after
this update to apply migration V6 (which preserves existing journal content),
and run `npm ci` in `frontend/` to install the editor dependencies before
restarting Vite. The backend must stay running for scheduled publication; it
checks for due stories every 30 seconds.

The account is configured through environment variables and its password is
hashed in memory at startup. No password is stored in the repository or database.
Without `ADMIN_PASSWORD`, no account is created and the CMS remains locked.
Set the variables again in a new terminal; restart Spring to change the password.
Existing sessions also end when Spring restarts.

Sessions expire after 30 minutes of inactivity. The login endpoint allows ten
attempts per IP every 15 minutes. Local Vite requests share one IP quota, and
restarting Spring resets this in-memory limit. Development sample-project
seeding still runs when the projects table is empty.

For deployment, serve the website and API on the same origin over HTTPS and set
`SESSION_COOKIE_SECURE=true`. Store the account configuration in the deployment's
secret settings. Multi-instance sessions and shared rate limiting can be added
when the hosting setup needs them.

See [CMS.md](CMS.md) for how the implementation fits together.
See [CONTENT.md](CONTENT.md) for images, journal writing, and performance choices.
See [QUALITY.md](QUALITY.md) for the Pint-style formatters and GitHub CI pipeline.
