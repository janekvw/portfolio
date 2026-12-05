# Contact emails and editable templates

Open **CMS > Settings** at http://localhost:5173/admin/settings.

Each new, valid contact submission queues two independent JobRunr jobs:

- `CONTACT_EMAIL`: notification to `CONTACT_MAIL_TO`, with the visitor as Reply-To.
- `CONTACT_RECEIPT`: confirmation to the submitted address, with `CONTACT_MAIL_TO` as Reply-To.

Both use `CONTACT_MAIL_FROM` as the sender. Keep that address on a domain your
production email provider permits. SMTP credentials and delivery addresses remain
server configuration, never browser-accessible settings.

## Editing

Settings contain four templates: owner notification and visitor confirmation,
each in English and Dutch. Edit the subject, inbox preview text, heading, body
and footer. Brand/sender name and accent colour apply to all four templates.
Settings persist in PostgreSQL. Version checks reject stale saves rather than
silently overwriting changes from another tab.

The selected language on the contact form travels in `Accept-Language`, is
normalised to `nl` or `en`, and is saved with the contact message. Both emails
use that saved language, even if a job runs later. Other languages fall back to
English. Existing contacts do not get confirmations retroactively.

Write ordinary text with blank lines for paragraphs. A responsive HTML layout
supplies the site's geometric wordmark, accent strip, reading area, date and
footer. Owner notifications also show the contact reference; the default visitor
replies omit it. The wordmark is a PNG export of `JanekWordmark.vue`, attached
inline for delivery and embedded in the CMS preview. No external images, fonts
or tracking pixels are required. Re-export the PNG when changing the wordmark.
Every email also includes a plain-text alternative.

Email paragraphs use padding instead of CSS margins, with line height inherited
from their reading area. Long unbroken strings get invisible Unicode break
opportunities in HTML; the plain-text alternative keeps the original unchanged.
This avoids depending on poorly supported wrapping CSS. The Mailpit SMTP test
checks both delivered emails against its HTML compatibility API (at least 95%).
This score is a compatibility estimate, not a guarantee of identical rendering.

Daylight uses the homepage's blue sky and warm surfaces. Clients supporting
`prefers-color-scheme: dark` switch to a static starry sky and the site's dark
palette. These are lightweight CSS interpretations of the animated homepage.
Inline light colours provide the fallback when styles or gradients are unsupported.
Email clients may apply their own colour inversion; preview is browser rendering,
not proof of Gmail, Outlook or Apple Mail rendering. See the
[email client support matrix](https://www.caniemail.com/features/css-at-media-prefers-color-scheme/).
The migration updates only untouched seeded reply bodies, preserving custom copy.

Use the placeholder buttons to insert values at the cursor:

| Placeholder | Replaced with |
| --- | --- |
| `{{name}}` | Submitted name |
| `{{email}}` | Submitted email address |
| `{{site_name}}` | Configured brand/sender name |
| `{{reference}}` | Contact reference, for example `CONTACT-1042` |
| `{{date}}` | Submission date in the email language, using UTC |
| `{{message}}` | Submitted message; owner notification body only |

For example, `Hello {{name}},` becomes `Hello Alex,`.

The renderer supports only these named placeholders: no Java expressions,
conditionals, executable templates, or HTML. Unknown or malformed placeholders
are rejected when saving/previewing. Submitted values are substituted once and
HTML-escaped, so visitor content cannot turn into markup or more placeholders.
Both emails include the submitted message in a labelled panel with an accent
border and light/dark colours. Line breaks are preserved and HTML remains escaped.
In owner templates, `{{message}}` positions this panel within the body. Without
that placeholder, the panel is appended after the body, as in visitor confirmations.
The plain-text alternative also includes the original message.

Preview uses the same renderer as sending, sample contact details, and your
unsaved settings. Change the sample name and switch between desktop/mobile
widths or inspect the plain-text alternative. Preview does not enqueue or send
mail. Saved edits apply when a job prepares its next delivery; already-sent
messages are unchanged.

## Delivery and retries

The message and both outbox requests are saved in one transaction. Each recipient
has a separate delivery timestamp. Jobs lock the contact row while sending and
recording delivery, so concurrent workers cannot overwrite each other's markers.
A confirmation failure therefore does not cause the owner's successful
notification to be retried. JobRunr shows failures and manages retries as before.

SMTP delivery is still at least once: if SMTP accepts mail and the application
crashes before its transaction commits, a retry can send it again. These markers
prevent normal repeat delivery but do not make SMTP transactional.

## Local testing

Start the normal development stack in [STARTUP.md](STARTUP.md). Submit the contact
form, then open http://localhost:8025. Mailpit should receive two styled messages:
one to your configured inbox and one to the visitor address. It captures mail
locally; it does not deliver to the visitor's real inbox.

Watch both jobs at http://localhost:8000. Background polling can take a few
seconds. Settings preview is the quicker way to check wording and design.

Implementation: `email/` owns settings, validation, rendering and the admin API;
`resources/mail/contact.html` owns the shared design; `contact/` owns recipients,
locale and delivery handlers. The tiny placeholder renderer is intentionally
restricted rather than exposing a general-purpose expression/template engine.

Verification covers both MIME alternatives, actual SMTP delivery to isolated
Mailpit, placeholder validation/escaping, saved locale, atomic enqueue,
independent retries, concurrent delivery markers, admin/CSRF and stale saves.
