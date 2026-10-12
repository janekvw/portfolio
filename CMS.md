# Private CMS

The CMS lives at `/admin`; the login page is `/admin/login`. Projects have optional
Dutch translations and image galleries. Saving projects makes changes public
immediately. The Journal workspace at `/admin/journal` supports bilingual entries,
cover images, and private drafts. Homepage and about text still live in the
frontend translation files.

## Authentication

`admin/AdminSecurity.java` configures Spring Security, which runs a chain of
Servlet filters before controllers. This plays the role of Laravel's session
authentication and `auth` middleware. All `/api/admin/**` endpoints require the
ADMIN role, except login and the CSRF-token endpoint. The Vue route guard is for
navigation convenience; the server enforces access independently.

For this single-owner version, an in-memory account is built from `ADMIN_USERNAME`
and `ADMIN_PASSWORD`. BCrypt hashes the password when Spring starts. There is no
public registration, user-management screen, or user database table. Adding
other accounts later would mean changing account storage, not replacing the
session login flow.

Spring handles password checking, session fixation protection, and logout. An
HttpOnly session cookie carries authentication; the frontend never stores an
authentication token in local storage. Sessions expire after 30 minutes of
inactivity. `AdminLoginRateLimitFilter` limits login attempts separately from
contact submissions.

`AdminSessionController` exposes the current username and a CSRF token.
`frontend/src/admin-api.js` fetches a fresh CSRF token before every admin write,
including login and logout, then sends it in the expected header. This is similar
to Laravel's CSRF token, adapted to Vue requests. The token is not a login token.

## Content

`AdminProjectController` provides list, create, update, and delete endpoints under
`/api/admin/projects`. `ProjectEditRequest` validates submitted fields, just as a
Laravel Form Request would. `ProjectEntity.update()` applies validated changes,
and `ProjectRepository` persists them through Spring Data JPA.

Migration `V4__add_dutch_project_content.sql` adds nullable Dutch columns. Existing
English content is preserved. The public `ProjectController` selects content
using `Accept-Language`, falling back to English for each missing Dutch field.
Technology names are shared between languages. Content is plain text and Vue
escapes it when rendering.

Migration V5 adds image metadata, ordered project/image associations, and journal
entries. `ImageStorage` resizes uploads and writes files, similar to using Laravel's
Filesystem with an image processor. PostgreSQL holds metadata, not image bytes.
`MediaPicker.vue` shares uploads and the image library between both editors.

`AdminJournalController` handles authenticated edits. `JournalController` exposes
only published entries, selects translations per field, and returns paginated
summaries without article bodies. Markdown rendering disables raw HTML and external
inline images; uploaded images render with responsive variants and lazy loading.
Server validation and the unique slug constraint apply independently of
frontend checks. Image descriptions have English and optional Dutch versions.

`@EntityGraph` fetches related image metadata together with project/journal queries,
similar to Eloquent's `with()`. This avoids one additional query per cover on lists.

`AdminLayout.vue` provides a separate CMS toolbar and workspace navigation.
Admin routes do not use the public site's header or footer. The website link
opens the public site in another tab.

`AdminLoginView.vue` handles login. `AdminProjectsView.vue` lists projects and
edits both languages. It warns before discarding unsaved changes and keeps text
available if saving fails or the session expires. Connection failures and
unavailable API responses have specific messages, separate from invalid login
or expired-session messages. A Vite 502 means its backend proxy cannot reach
Spring; start the backend with the account configuration in `STARTUP.md`.

## Journal revisions and publishing

Migration V6 adds immutable `journal_revisions` snapshots and version/publication
pointers to journal entries. It creates a baseline revision for every existing
story and preserves published content. Back up the database before applying
schema changes to production.

`JournalWorkflow` owns transactions for saving, restoring, scheduling, and
publishing. Think of it as a Laravel service that wraps related Eloquent writes
in `DB::transaction()`. `@Version` provides optimistic locking, and a database row
lock serializes changes to an entry so two writers cannot allocate the same
revision number. The request's version detects stale browser tabs and returns
HTTP 409 without overwriting their work.

`JournalPublisher` uses Spring's `@Scheduled`, comparable to Laravel's scheduler.
The durable schedule and its fixed revision are stored in PostgreSQL rather than
an in-memory timer. The scheduled job rechecks each due entry under a row lock;
multiple instances cannot publish the same schedule twice. Cancellation clears
the pointer. The backend must be running; overdue schedules resume after restart.
A public slug collision leaves that schedule pending for correction.

Public endpoints read the published snapshot, including its translated fields
and cover, rather than exposing the working draft. Lists batch-load snapshots
and covers to avoid one query per entry. Revisions are accessible only through
admin endpoints, which also check that a revision belongs to the requested entry.

`JournalEditor.vue` uses only Tiptap's MIT-licensed open-source packages. Content
remains Markdown for the existing safe public renderer. The visual editor and
`JournalHistory.vue` comparison are loaded asynchronously inside the CMS. Our
revision history uses PostgreSQL; it does not require Tiptap Cloud or a Pro license.

## Checks

Security tests cover anonymous access, role restrictions, CSRF, password login,
session rotation, and logout. Controller tests cover validation and project
changes. A PostgreSQL-backed integration test exercises actual session login,
CSRF renewal, bilingual persistence, public translated output, and deletion.
Frontend API regression tests run with `npm test` from `frontend/` and cover
proxy/network failures, unexpected HTML, CSRF headers, and expired sessions.
New tests cover image resizing, rejected files, cleanup after database failures,
safe Markdown, journal pagination, draft visibility, bilingual publishing, and
persisted project galleries. See [CONTENT.md](CONTENT.md) for the editing workflow
and storage requirements.

Workflow integration checks cover private draft edits, restoring without publishing,
fixed scheduled snapshots, cancellation, stale versions, concurrent saves,
revision ownership, CSRF protection, and cascading history deletion.
