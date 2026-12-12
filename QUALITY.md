# Code quality and GitHub CI

## The tools

Spotless formats Java using google-java-format, much like Laravel Pint formats
PHP. Prettier formats Vue, JavaScript, CSS, and JSON. ESLint checks Vue and
JavaScript for common mistakes; formatting and linting have separate jobs.
The configuration disables ESLint formatting rules that conflict with Prettier.

The initial baseline formats the existing Java and frontend files. Future
changes must pass the same rules. Formatters run locally; CI checks formatting
without rewriting files or committing changes.

`.editorconfig` describes indentation and line endings for supporting editors.
`.gitattributes` keeps source line endings consistent between Windows and Linux.

## Commands on Windows

Run from the project root to fix Java formatting:

```powershell
.\mvnw.cmd spotless:apply
```

Run all backend checks with Docker Desktop running:

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress verify
```

Spotless runs during Maven's `validate` phase and fails early if formatting is
wrong. `verify` then compiles, runs the tests, and packages the Spring Boot JAR.
Database integration tests start their own temporary PostgreSQL container using
Testcontainers. They do not need the development Compose database or a CMS login.
The Maven wrapper pins the Maven version, similar to using a project's tooling
rather than relying on whichever version happens to be installed globally.

From `frontend/`:

```powershell
npm ci
npm run format
npm run lint:fix
npm run check
```

`npm ci` installs exactly the dependency versions in the lockfile. `format` fixes
style; `lint:fix` fixes supported lint issues. Some lint issues need a manual edit.
`check` checks formatting, runs ESLint with zero warnings allowed, executes the
frontend tests, and creates a production build. It does not fix files.

Use Java 21. CI uses Node 24; locally the tooling also supports Node 20.19+ or
22.13+ within those major versions. Prefer the same Node version as CI when
investigating a difference between local and GitHub results.

## What happens on GitHub

`.github/workflows/ci.yml` is the equivalent of a GitLab CI configuration. It runs on
every push to `master`, on pull requests, and every Monday. **Run workflow** in the
repository's **Actions** tab starts it by hand. Three jobs run on Ubuntu:

| Check | What it runs |
| --- | --- |
| Backend | Java 21, Maven wrapper, Spotless, tests including PostgreSQL integration, JAR packaging |
| Frontend | Node 24, locked dependencies, Prettier, ESLint, frontend tests, production build |
| Browser | The Playwright suite in Chromium, desktop and mobile, with controlled API responses |

Dependency caches speed up subsequent runs without skipping checks. New runs cancel
older runs for the same Git ref. The checks have timeouts, read-only repository
permissions and no secrets. Reports are kept for seven days; successful frontend
builds are also available as downloadable artifacts.

When all checks pass on `master`, GitHub builds the two Docker images and stores them in
its container registry as `ghcr.io/janekvw/portfolio-app` and `portfolio-web`. Each gets the
tag `latest` and the commit's own tag, to go back to an older version. The Monday run also
picks up security fixes in Linux, Java and Caddy. The captcha's public key comes from the
repository variable `TURNSTILE_SITE_KEY`.

Putting the images on a server is not automated yet.

## Automatic updates

`.github/dependabot.yml` asks GitHub to look for updates every week.

| Update | What happens |
| --- | --- |
| Minor or patch version | One pull request for Maven and one for npm, merged when all three checks pass |
| Security fix | The same, but as soon as GitHub knows about it |
| Major version | Its own pull request, which waits for you |
| Prettier | None; a new version formats existing files differently. Update it by hand and run `npm run format` |
| A check fails | Not merged; you are mentioned in the pull request |
| Building fails after merging | The old images stay; you are mentioned in a new issue |

Regular updates wait until a version is five days old. A job in the workflow does the
merging. It only merges the commit that was tested, and then starts the checks and image
builds for the new `master`.

- The bot pushes to `master` too. Get its changes before you push:
  `git pull --rebase`, and `npm ci` in `frontend/` when the lockfile changed.
- Security fixes need **Dependabot alerts** and **Dependabot security updates**
  turned on once in the repository's settings.
- These runs are free because the repository is public. A private repository has a monthly
  limit.
- Undo a bad update with `git revert <commit>`.

## Editor setup

For VS Code, use the Prettier, ESLint, Vue Official, and EditorConfig extensions.
Choose Prettier as the formatter for frontend files. For Java, treat
`spotless:apply` as the authoritative formatter; a different editor formatter may
use a different style. Keep using the command-line checks even if the editor
looks satisfied, because those are what GitHub runs.

Further reference:
[Spotless Maven](https://github.com/diffplug/spotless/blob/main/plugin-maven/README.md),
[Vue ESLint configuration](https://eslint.vuejs.org/user-guide/).
