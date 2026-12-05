# Janek's website assistant

The public site has a bottom-right chat panel. It opens on a first visit without
stealing keyboard focus. Opening or closing it remembers that state across reloads and
other tabs; conversations themselves are never stored there. The launcher has a
short attention animation respecting reduced motion. It is hidden while the panel
is open, leaving one close button in the panel header. Escape also closes the panel
and returns keyboard focus to the launcher.
It has a robot avatar until a portrait
is available. It uses a personal site-guide introduction without AI labels or claims of a live
conversation with Janek. English and Dutch follow the site's language selection.

## How it answers

The chat is a rule-based site guide inside Spring. There is no language model,
no separate service and nothing extra to run or pay for. An earlier MiniLM
classifier was removed because running it live cost too much for a personal site;
it remains available in Git history.

Vue sends a question and up to four short previous turns to `POST /api/chat`.
`ChatService` checks the current question, in this order:

1. **Page questions.** If it mentions a public page (`ChatKnowledge.Page`
   keywords) together with a location word such as "where" or "waar", it answers
   with that page's description and a page card. An explicit command such as
   "Show me your projects" or "Breng me naar je journal" also opens the page.
2. **Fun facts.** "fact", "weetje" and similar return a random approved fact.
3. **Greetings and introductions** ("Hi", "Who is Janek?") return the background fact.
4. **Fact keywords.** The first fact in `facts.json` whose `keywords` occur in
   the question is returned, with a page card if a page was also mentioned.
5. **General help.** Words such as "website", "work" or "help" get a short menu
   of what the guide can help with.
6. **Anything else** gets "I don't have that information" and a Contact card.

History is not used for matching: ask self-contained questions.

## Editing facts

`src/main/resources/chat/facts.json` is the only source of answers about Janek.
Each fact has a stable `id`, English `en` and Dutch `nl` text, and `keywords`:
a case-insensitive regular-expression alternation such as `php|laravel|ervaring`.
Each keyword must begin at a word boundary, so `project` also matches `projects`.
Order matters: the first matching fact wins, so put more specific facts first.
A fact without keywords stops startup. Restart Spring after editing.

Only include information you would publish. Page descriptions and navigation
words remain in `ChatKnowledge.Page`. The `background` fact is used for greetings,
so keep that ID.

The guide knows the public profile and site sections. It does not read
individual CMS projects or journal articles, private drafts, emails, analytics or
the admin area. It cannot contact Janek, save messages or book appointments.

## Navigation and limits

Only the five public section paths are accepted by both Spring and Vue.

Messages are limited to 600 characters. History is limited to four turns of
400 characters, with only `user` and `assistant` roles. The actual HTTP body is
capped at 8 KiB, including requests without a Content-Length header.

Admission limits apply before parsing, shared by every tab at an IP:

- One active chat request per IP, at most four across the Spring instance.
- Three admitted requests per ten seconds, sixteen per ten minutes per IP.
- Sixty admitted requests per minute across all IPs. Invalid requests count too.
- At most 10,000 tracked IPs; new addresses are rejected at capacity rather than
  evicting a caller's quota. Entries expire after their ten-minute window.

Rejected admission returns 429 with a conservative ten-minute `Retry-After`.
These are fixed windows, so their boundaries can allow adjacent bursts.
Limits use the network peer address, not user-supplied forwarding headers.
The browser gives up after fifteen seconds and never retries automatically.

Limits are in memory and reset on application restart.
Neither database storage nor browser storage is used for conversations. Reload,
Clear chat or changing language clears the temporary conversation.
Vue displays replies as text, without rendering HTML or links.

## Production

Nothing extra to deploy: the chat is part of the Spring application. For multiple
Spring replicas, replace the in-memory rate/concurrency limits with shared limits.
A reverse proxy must enforce connection, request-body read timeouts and broader
request/bandwidth limits: application quotas do not prevent a network-level
denial of service or slow uploads. Respect the existing forwarded-header policy;
do not trust visitor-supplied proxy headers to identify IPs.

## Verification

Run focused backend checks with `./mvnw.cmd '-Dtest=Chat*Tests' test`, then the
required backend verification. From `frontend/`, run
`npm run test:browser -- --grep "chat"`, then the complete browser suite.
