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

`.github/workflows/ci.yml` is the equivalent of a GitLab CI configuration. Once
committed and pushed, GitHub discovers it automatically. Automatic runs on pushes
and pull requests are currently disabled. Use **Run workflow** in the repository's
**Actions** tab to run two independent jobs on Ubuntu when needed:

| Check | What it runs |
| --- | --- |
| Backend | Java 21, Maven wrapper, Spotless, tests including PostgreSQL integration, JAR packaging |
| Frontend | Node 24, locked dependencies, Prettier, ESLint, frontend tests, production build |

Dependency caches speed up subsequent runs without skipping checks. New manual runs
cancel older runs for the same Git ref. Jobs have timeouts and read-only repository
permissions. They require no deployment secrets. Test reports are kept for seven
days, including when backend tests fail; successful frontend builds are also
available as downloadable artifacts. Artifacts are outputs of a build, not a
running website.

Open your repository's **Actions** tab to inspect runs and logs. **Run workflow**
is available after this workflow exists on the default branch. Run the local
checks before pushing while automatic CI is disabled.

CI verifies code; deployment is a separate step. Docker and Azure deployment can
be added when the hosting setup is ready and understood.

## Make the checks enforceable

When automatic CI is re-enabled, configure a rule for your default branch in repository
Settings. Require pull requests and the **Backend** and **Frontend** status checks
before merging. Apply the rule to administrators too if you want it to enforce
your own workflow. As a solo developer, required checks are useful without
requiring another person's review.

GitHub's plan and whether the repository is public or private affect which branch
protection features are available. See
[GitHub's branch protection documentation](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/about-protected-branches).
Writing a workflow does not itself enable branch protection; that is a repository
setting.

`.github/dependabot.yml` asks GitHub to propose weekly updates for Maven, npm, and
GitHub Actions dependencies, with at most three open update PRs per ecosystem.
Those PRs do not trigger CI while automatic runs are disabled. Run the checks
locally or start a manual workflow for their branch before merging.

## Editor setup

For VS Code, use the Prettier, ESLint, Vue Official, and EditorConfig extensions.
Choose Prettier as the formatter for frontend files. For Java, treat
`spotless:apply` as the authoritative formatter; a different editor formatter may
use a different style. Keep using the command-line checks even if the editor
looks satisfied, because those are what GitHub runs.

Further reference:
[Spotless Maven](https://github.com/diffplug/spotless/blob/main/plugin-maven/README.md),
[Vue ESLint configuration](https://eslint.vuejs.org/user-guide/).
