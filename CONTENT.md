# Images and journal

## Projects and images

Open `/admin`, choose a project, and use the Images section. Upload a JPEG or PNG
up to 5 MB and 20 million pixels (each dimension must also be at most 10,000).
Provide an English description for screen readers; a Dutch description is optional.
Choose existing images from the library to reuse them. A project can have eight
images; the first is its cover. Use **Make cover** to move a selected image first.
Save the project to apply the gallery selection.

An upload is stored immediately, independently of saving the project or journal
entry. Removing an image from a selection leaves it in the library for reuse.
There is no permanent image-deletion or description-editing screen yet.

Uploads are checked using their image headers and dimensions, rather than trusting
the filename or MIME type. The upload returns a processing status immediately;
a durable background job decodes the source and writes JPEG variants with longest
edges of at most 1920, 1280, and 640 pixels. The picker updates automatically;
choose **Use image** when processing finishes. Failed uploads can be retried.
Only ready images can be selected for projects or published journal entries.
Smaller images are not enlarged. The original is kept privately until processing
commits successfully; failed sources remain available for retry. Camera metadata
is not copied into the public variants; PNG transparency becomes white. Rotate
phone photos before uploading if their orientation relies on camera metadata.
Large reductions use multiple resize passes to avoid aliasing fine details. Each
variant is generated from the decoded source and written at 92% JPEG quality.
These settings apply to new uploads; existing cached image files are unchanged.

Files live in `uploads/` by default, excluded from Git. Set
`MEDIA_STORAGE_DIRECTORY` before starting Spring to choose a different directory.
Back up the directory alongside PostgreSQL. Future Docker/Azure deployment needs
persistent storage: a mounted volume initially, or Azure Blob Storage later.
Ready images have public URLs, including images attached to journal drafts;
draft text itself remains private. Sources and unfinished variants are never
served publicly. Upload only images intended for the website.

## Journal writing

Open `/admin/journal` and choose **New entry**. Enter a unique URL name such as
`learning-spring`, an English title, a short introduction, and the story. Add Dutch
versions in the language tab; missing Dutch fields fall back to English per field.
Optionally upload or select one cover image.

The wider journal workspace uses Tiptap, a free MIT-licensed visual editor. No
license key, cloud account, or paid extension is required. Use the toolbar for
headings, bold/italic, lists, links, quotes, code blocks, undo/redo, and images.
**Image** opens the existing upload/library picker; **Insert selected image**
places it at the cursor. English and Dutch stories have separate editors.

The stored format remains Markdown. **Markdown source** lets you edit it directly
or preserve syntax outside the visual editor's supported features. For example:

````markdown
## What I learned

Spring's **dependency injection** reminds me of Laravel's service container.

- Controllers receive their dependencies.
- Services handle reusable work.

```java
public ContactController(ContactCaptcha captcha) {
    this.captcha = captcha;
}
```
````

Use **Toggle preview** to check formatting. Headings, lists, links, and fenced code
work; raw HTML is escaped and external inline images display their description
instead of downloading an image. Uploaded images can appear inside a story using
`![Description](/api/media/IMAGE-UUID/full.jpg)`. Image URLs are available in
the upload/library API responses. Inline images use responsive variants and lazy
loading; their metadata is fetched in one bounded batch before rendering the body.
The development sample at `/journal/the-long-way-home` demonstrates this syntax.

**Save draft** creates a private revision. If the story is already published, its
live version stays unchanged. **Publish now** saves and publishes the current
content, including both languages and the cover. Publishing a changed URL name
changes the public address; no redirect is created. **Unpublish** hides the story
and cancels any schedule. Publishing after an unpublish sets a new publication date.

**Revision history** lists twenty saved versions per page, with author and date.
Choose one to compare it with the current draft. Green additions are in the
current draft; red removals are in the selected revision. **Restore as draft**
creates a new revision rather than rewriting history. The live and scheduled
versions remain unchanged until you explicitly publish or replace the schedule.

Choose a future local date/time and use **Save and schedule** to publish a fixed
snapshot later. Later draft edits do not change that snapshot. **Cancel schedule**
leaves any live story unchanged. The backend checks PostgreSQL every 30 seconds,
processing up to twenty due entries per tick. It must be running to publish; overdue
entries are picked up after restart. Publication may take longer with a backlog.
A public URL conflict keeps a schedule pending until you choose an available URL
and replace the schedule or cancel it.

Every mutation includes the version loaded by the editor. If another tab or the
publisher changes the entry, saving returns a conflict and preserves your text.
Copy your unsaved changes, reopen the entry, then apply them to the latest version.
This prevents one editor silently overwriting another.

The public journal loads six summaries per page, then fetches an article body
when opened. The editor lists twenty entries per page; the image library lists
twenty-four. This keeps responses bounded as content grows.

Public project and journal details also show approximate read counts. A visit
counts after ten visible seconds, with Redis preventing repeat counts for the
same content and tab session within thirty minutes. Signed-in admin visits are
excluded. The private overview is at `/admin/statistics`; see
[ANALYTICS.md](ANALYTICS.md) for counting rules and batch processing.

The journal search uses PostgreSQL full-text search in the selected language,
with English fallback for missing Dutch fields. Publication queues an index
update, so a new result may take a few seconds to appear. Draft edits stay out of
search. Unpublishing immediately blocks both public detail and search responses,
even before the queued index cleanup runs. Article responses use a bounded cache
keyed by published revision and language. See [JOBS.md](JOBS.md) for the workflow.

### Site search

The search button in the header (or the `/` key on any public page) opens one
search across pages, projects and published journal entries: `GET /api/search?q=`,
in the `Accept-Language` language, at most five results per group.

- **Journal entries** reuse the full-text index above, so drafts never appear.
- **Projects** are matched with a text vector built during the query from title,
  technologies, description and case study, Dutch with English fallback. With a
  handful of projects an index or stored column would cost more to keep current
  than it saves; add one if the number of projects grows substantially.
- **Pages** use the descriptions and keywords the chat guide already has
  (`ChatKnowledge.Page`); keyword matches rank above description matches.
- **"Did you mean"**: when nothing matches, each query word is replaced by the most
  similar known word (trigram similarity of at least 0.3, PostgreSQL `pg_trgm`).
  Known words come from published titles and summaries, project text,
  technologies and page labels, collected per suggestion request. Migration V18
  creates the extension; on Azure Database for PostgreSQL it must first be allowed
  in the `azure.extensions` server parameter.

The frontend waits for a 250 ms pause in typing and aborts the previous request,
so a slow earlier answer cannot replace newer results (`site-search.js`).

## Guestbook

Visitors sign the guestbook at `/guestbook` (linked from the footer, site search and
the chat guide); the owner moderates at `/admin/guestbook`. Only a name and message
are stored: no IP address or e-mail address.

An entry moves through a small workflow:

| Status | Meaning |
| --- | --- |
| `PENDING` | Submitted; the spam check has not run yet. Not public. |
| `PUBLISHED` | Passed the check, or published by the owner. Public. |
| `SPAM` | Stopped by the check, with a reason the admin shows. |
| `HIDDEN` | Hidden by the owner afterwards. |

- **Before storing:** the same hidden honeypot field and Turnstile verification as
  the contact form, and at most 3 entries per address per 15 minutes.
- **Storing and checking:** `Guestbook.submit` saves the entry and enqueues a
  `GUESTBOOK_CHECK` job in one transaction, so a stored entry cannot lose its check.
  The API answers `202 Accepted`; the entry appears live once the check publishes it.
- **The check** (`GuestbookCheckJob`) only acts on a pending entry, so a retry
  changes nothing. Rules in `GuestbookSpamCheck`: more than one link, a blocked
  word, mostly capitals, a long run of one character, or the same message as an
  earlier entry in the last 7 days. They are deliberately simple and explainable;
  the owner corrects mistakes in the admin.
- **Moderation uses optimistic locking:** each change sends the version the admin
  saw. If the check or another tab changed the entry since, the API answers
  `409 Conflict` and the admin reloads instead of overwriting that change
  (`@Version` on `GuestbookEntry` also guards the moment of the update itself).
- **Live updates:** an open guestbook page listens on `GET /api/guestbook/stream`
  (Server-Sent Events). Publishing, hiding or deleting a public entry raises
  `GuestbookChanged`; after the transaction commits, `GuestbookLiveUpdates` sends it
  over the Redis channel `portfolio:guestbook`, and each web process forwards a
  `changed` event to its visitors. The page then fetches the list as usual and
  briefly marks new entries. On page 2 and further nothing reloads. After a
  reconnect the page catches up; without a stream it falls back to reloading after
  5 and 15 seconds. Connections close after 5 minutes (the browser reconnects) and
  are limited to 200 per process. A proxy in front must not buffer `text/event-stream`;
  the response sends `X-Accel-Buffering: no` for Nginx.

## Performance choices

- `frontend/src/icons.js` imports individual Tabler icons. Add new icons there
  instead of importing the package-wide entry in components: that entry made
  Vite serve a roughly 15 MB development module including source maps. Production
  builds already remove unused icons through tree-shaking.
- `ResponsiveImage.vue` provides `srcset` and `sizes`: the browser chooses a
  suitable image size for the screen and pixel density.
- Below-the-fold images use native `loading="lazy"` and asynchronous decoding.
  The first cover on listing/detail pages loads eagerly with high priority so
  lazy loading does not delay the most visible image.
- Image width and height reserve space before loading to reduce layout shifts.
- Vue Router imports pages on demand. CMS, rich editor, revision comparison, image picker, and Markdown code are
  separate chunks, so homepage visitors do not download the editor.
- Header links preload their public page module on pointer hover, keyboard focus,
  or pointer press. Opening a page does not wait for a decorative fade-in.
  Content requests and images retain their own loading states and lazy loading.
- The initial public content request starts alongside the application modules.
  Its first view consumes the same response, avoiding a second request. Locale,
  URL, and a ten-second limit must match; later visits request fresh CMS content.
  Home's canvas code and CMS authentication code load only where needed.
- Vite warms common public modules when starting the development server, reducing
  the transform work needed for a first visit. This does not eagerly download
  those pages into the visitor's browser.
- Image responses have a one-year public immutable cache lifetime. Uploads get
  new UUID URLs, so replacing an image does not reuse stale cached bytes.
- Spring compresses eligible API responses above 1 KB. Vite produces minified,
  hashed frontend assets; the production web server should compress those too.
- Modular Bulma Sass includes the components and helpers in use. The production
  CSS build dropped from approximately 70 KB to 42 KB when gzip-compressed.
- JPA entity graphs fetch related image metadata with list queries to avoid
  querying a separate cover for every row.

Lazy loading helps once pages have images beyond the initial viewport. Resizing
and choosing suitable variants also reduce bytes for images that must load right
away. These changes are foundations, not a measured page-speed score. Check the
production build with representative images in browser DevTools/Lighthouse and
measure loading, layout shifts, and transferred bytes before adding more machinery.

On 15 October 2026, instrumented first visits to `/journal` in local Chrome found
the journal text ready in approximately 574ms before these startup changes and
401ms afterward in development. The production build measured approximately
223ms before and 148ms afterward. The journal API request started at 502ms versus
207ms in development, and 176ms versus 67ms in production. Separate browser
origins avoided reusing earlier asset caches. These are individual local runs,
not a cross-browser benchmark or a measurement of image decoding/LCP. They
demonstrate the removed request waterfall; actual timings vary by environment.

Backend checks: `mvn -B test` (Docker required for PostgreSQL integration tests).
Frontend checks, from `frontend/`: `npm test` and `npm run build`.
