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

## Run the small local model

The ordinary `docker compose up -d --wait` starts the model automatically with
the database, Redis and Mailpit. To rebuild it after changes and check it:

```powershell
docker compose up -d --build --wait assistant
docker compose logs --tail 30 assistant
Invoke-RestMethod http://127.0.0.1:8081/health
```

The first build installs the small Python runtime dependencies and downloads the
pinned INT8 multilingual MiniLM encoder (about 118 MB) and tokenizer (about 9 MB).
The download is checked against committed SHA-256 hashes. Weights are baked into
the image: subsequent starts do not download from Hugging Face. Rebuild after changing service code. Local Compose mounts the approved facts
and question examples read-only; after editing these, run `docker compose restart
assistant` and reload/restart Spring so both use the same catalogue. No Hugging Face account, paid AI
API, PyTorch or GPU is required.

The service is capped at 1 GiB RAM, one CPU core, one inference thread and
128 input tokens. The earlier standalone measurement used about 436 MiB resident
memory, with a 517 MiB startup peak; that is not a Docker memory measurement.
The process runs without root, with a read-only filesystem, no added capabilities
and no automatic restart. Check available host memory first; follow the 3 GiB
heavy-work threshold in CLAUDE.md. Keep it stopped during full test suites:

```powershell
docker compose stop assistant
```

The old Qwen model volume is no longer used. Existing Docker volumes are not
automatically deleted by this change.

Spring uses `CHAT_MODEL_URL=http://localhost:8081` by default. Restart Spring
after changing environment configuration. To disable model calls entirely, set
`CHAT_MODEL_ENABLED=false` before starting Spring. Navigation and the basic
site guide continue to work when the model is stopped, loading or unavailable.
Fallback replies carry a short site-guide note.

## How the pieces fit together

Vue sends a question and up to four short previous turns to `POST /api/chat`.
Spring still validates the request and owns every visible answer and navigation
action. It sends only the current question, language and approved candidate texts
to the private MiniLM service at `POST /classify`. History is not used for
classification: ask self-contained questions rather than relying on follow-ups.

MiniLM turns a question into a semantic vector. It compares that vector with
English and Dutch example questions in `assistant/examples.json`. Low similarity,
close competing topics and matches to unsupported-question examples return `-1`.
Explicit private-detail questions are rejected before encoding. The thresholds
are conservative fixed heuristics, not calibrated probabilities. Classification
can still be wrong; no accuracy guarantee follows from the research prototype.
A generic fun-fact request can select the single already-randomized approved fact.

The service returns only `{"fact": index}` or `{"fact": -1}`; Spring validates
that index and returns the original text. There is no generated prose, route,
tool execution or runtime training. Encoder weights stay frozen; the small
example index is constructed once at startup. This replaces Qwen/llama.cpp.

The encoder is
[`paraphrase-multilingual-MiniLM-L12-v2`](https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2),
revision `e8f8c211226b894fcb81acc59f3b34ba3efd5f42`, INT8 AVX2 ONNX export,
Apache 2.0. The measured export targets x86-64 with AVX2; do not choose an ARM
host/image without selecting and testing a compatible export. ONNX Runtime and
the tokenizer run on CPU; no Sentence Transformers/PyTorch stack is installed.

`src/main/resources/chat/facts.json` remains the source of approved English/Dutch
answers, initially from the public Home/About pages. Stable IDs connect facts to
`fact_ids` and example groups in `assistant/examples.json`; reordering facts is
safe, but a missing/duplicate ID stops startup. For a new fact add its bilingual
text and example group. Locally restart the assistant and reload/restart Spring;
production images still need rebuilding on both sides. Mismatched catalogues fail closed.
Only include information you would publish. Page descriptions and navigation
words remain in `ChatKnowledge.Page`.

This first version knows the public profile and site sections. It does not read
individual CMS projects or journal articles, private drafts, emails, analytics or
the admin area. It cannot contact Janek, save messages or book appointments.
The small model can still select an irrelevant fact or misread a question. Unknown
selections direct visitors to Contact. Use that page for confirmation by Janek.
`ChatService` also guards the supported public topics before classification, so
questions about unpublished details such as birthdays go straight to Contact.
Expand that topic scope when adding a new kind of public fact.

## Navigation and limits

Questions such as “Where can I contact Janek?” return a page button. Explicit
commands such as “Show me your projects” or “Breng me naar je journal” also open
that page. Only the five public section paths are accepted by both Spring and
Vue. The model cannot return navigation actions or arbitrary URLs.

Messages are limited to 600 characters. History is limited to four turns of
400 characters, with only `user` and `assistant` roles. The actual HTTP body is
capped at 8 KiB, including requests without a Content-Length header.

Admission limits apply before parsing/model work, shared by every tab at an IP:

- One active chat request per IP, at most four across the Spring instance.
- Three admitted requests per ten seconds, sixteen per ten minutes per IP.
- Sixty admitted requests per minute across all IPs. Invalid requests count too.
- At most 10,000 tracked IPs; new addresses are rejected at capacity rather than
  evicting a caller's quota. Entries expire after their ten-minute window.

Rejected admission returns 429 with a conservative ten-minute `Retry-After`.
These are fixed windows, so their boundaries can allow adjacent bursts. The
in-flight limits and separate model budget still apply at those boundaries.
Limits use the network peer address, not user-supplied forwarding headers.

Model work has one concurrent slot and at most twelve attempts per rolling minute
per Spring instance. Budget exhaustion uses the offline site guide. Failed,
invalid or timed-out model replies trigger a thirty-second cooldown, during which
requests use that guide without contacting the model. A busy generation slot
returns 503 instead of queueing work. Each upstream call has a twelve-second
absolute deadline covering headers **and the entire body**, cancellation on
expiry and a 16 KiB response cap. The classifier has an 8 KiB request cap, at most
four socket handlers, one inference slot and a 128-token encoding cap. The browser gives up
after fifteen seconds and never retries automatically. Cancellation is best effort
at the model server; its single slot, token cap and Docker resource caps
remain the final bounds on inference work. Impossible questions cannot start an
unbounded reasoning loop or execute tools; unsupported topics bypass the model.

Limits are in memory and reset on application restart.
Neither database storage nor browser storage is used for conversations. Reload,
Clear chat or changing language clears the temporary conversation. Text sent
to the model is processed on your own server; avoid entering private information.
Vue displays replies as text, without executing generated HTML or rendering links.

## Production

Run the built MiniLM image next to Spring with the resource limits retained.
Model assets are in the image; no persistent model volume is needed. The separate
[low-cost Azure proposal](docs/AZURE_LOW_COST_PLAN.md) still requires further
application work; this chat replacement does not implement sleeping workers or
Azure deployment. When Spring also runs
in Docker, set `CHAT_MODEL_URL=http://assistant:8080` and put both services on the
same private Docker network. Remove the model's published host port in production;
only the website's Spring endpoint should be public. The browser never calls the
model server directly. No model needs to run on visitors' devices or your home PC
once the website is deployed.

Size the host for Spring, PostgreSQL, Redis and the model together. For multiple
Spring replicas, replace the in-memory rate/concurrency limits with shared limits
before exposing the assistant at scale. A reverse proxy must enforce connection,
request-body read timeouts and broader request/bandwidth limits: application
quotas do not prevent a network-level denial of service or slow uploads. If the
proxy makes all visitors share one peer address, configure trusted proxy handling
and matching edge limits deliberately before launch. Respect the existing forwarded-header
policy; do not trust visitor-supplied proxy headers to identify IPs.

## Verification

Run focused backend checks with `./mvnw.cmd '-Dtest=Chat*Tests' test`, then the
required backend verification. From `frontend/`, run
`npm run test:browser -- --grep "chat"`, then the complete browser suite.
Run these sequentially with the model stopped. Backend checks use a tiny local
HTTP stub, and browser checks use controlled responses; neither downloads nor
runs a language model. Real-model smoke checks must be run separately and their
observations reported separately from these automated checks.

## Smaller bilingual model research

The latest user-requested follow-up is
[`gemma_glossary_training.ipynb`](assistant/training/gemma_glossary_training.ipynb):
baseline and LoRA comparisons both with and without a question-specific glossary,
covering public profile, navigation and a public-project API snapshot. It contains
114 training examples and 30 development questions at the current snapshot. Six
lightweight checks pass; the model/training run is pending. Earlier failed Gemma
results still stand; this bounded experiment does not accept or deploy Gemma.

Isolated generative Gemma 270M experiments are prepared in
[assistant/training](assistant/training/README.md). It contains a public-copy
dataset builder, a baseline/LoRA comparison notebook and separate evaluation
questions. User-shared Colab outputs showed that the first LoRA adapter regressed
to generic biography responses; that adapter is rejected. The next
`gemma_grounded.ipynb` compares the original model with broad versus focused
public evidence, without training. User-shared outputs from that second trial
also show empty and semantically poor answers: Gemma 270M is not accepted for
this chat. The experiment now answers navigation directly and uses published
source text when generation fails, without counting those as model successes.
Its twelve lightweight regression checks pass; no new model run is claimed.
Neither experiment replaces the
running MiniLM service. Enter model access tokens only
in the notebook's masked field, never in chat or repository files.
Published personal values may be answered from explicit public sources. The
notebook is a snapshot; refreshing the live source index/cache on website edits
is still required before a production replacement can serve current data.

See [the comparison and training proposal](docs/CHAT_MODEL_RESEARCH.md) for smaller
English/Dutch alternatives and the measured lightweight classifier experiment.
The earlier research measurements describe the prototype, not a Docker benchmark
of this integration. See the checks below for the integration validation status.


### MiniLM service checks

Lightweight tests do not load the model:

```powershell
python assistant/test_classifier.py
```

A separate real-model check loads one encoder and checks the committed synthetic
English/Dutch cases. Use an environment with `assistant/requirements.txt` installed
and the two verified model files; the ignored research environment/cache can be
reused locally:

```powershell
.ai-workflow/chat/research/minilm-env/Scripts/python.exe assistant/check_model.py --model-directory .ai-workflow/chat/research/minilm-files
```

Keep this sequential with builds and other heavy checks. These examples are not
an independent quality benchmark. Do not train against `model-checks.json` or
change its expectations merely to obtain a pass.

Integration validation, 2026-10-18:

- Nine Python protocol/classifier tests pass; nine focused Java model/service
  tests pass. Spotless apply/check, Compose validation and whitespace checks pass.
- The Docker image builds successfully, including both model integrity checks.
- The real encoder gets 32/36 synthetic check cases as expected: 16/20 supported
  questions select the intended fact, and all 16 unsupported/private questions
  return unknown. Four supported paraphrases are conservatively rejected. The
  strict real-model check therefore still exits nonzero; it is not an all-green
  quality gate. No wrong fact was selected on this particular final check set.
- The initial check was 25/36. Diagnostic scores motivated pronoun normalization
  and explicit unsupported-detail guards. The check set is now development
  evidence, not an untouched independent evaluation. Future quality claims need
  new independently authored examples.
- Subsequent backend verification passed all 127 tests in two resource-bounded
  runs (see JOBS.md). A live MiniLM-container smoke check returned `mode: ai`
  for a Dutch fact request through Spring and an English fact request through
  the Vite proxy. Container memory at the observed sample was about 443 MiB;
  this is not a startup-peak measurement. The model was left running for local
  chat use. No browser was opened for this check.
