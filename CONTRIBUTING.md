# Contributing to NL Portal

Thank you for your interest in contributing to NL Portal. This repository is a monorepo containing
the backend libraries + application, the frontend libraries + application, the local development
stack and the documentation. Backend and frontend release at a single, shared version.

## Ownership

This project is owned and maintained by pinkroccade. It was originally built by
[Ritense](https://ritense.com/) together with its community; this repository is now developed
independently.

## How to contribute

1. **Open an issue first.** Every pull request needs a linked issue in this repository's own
   Issues: an RFC for a bigger feature, a bug report or task for smaller work. For anything beyond
   a small fix, let a maintainer weigh in before you start building. A pull request without a
   linked issue may be closed without review. Typos, documentation fixes and dependency bumps are
   exempt.

   For a bigger feature, follow the project's spec-driven workflow:
   [`site/development/workflows/spec-driven-development.md`](site/development/workflows/spec-driven-development.md). Write
   the issue with [`site/development/workflows/feature-spec-template.md`](site/development/workflows/feature-spec-template.md)
   and get the spec reviewed *before* you start building - that is the cheapest point to redirect a
   wrong approach, not during PR review.
2. **Fork, or branch.** External contributors work on a branch in their own fork; contributors
   with write access branch directly in this repository. See [Branch model](#branch-model) for
   which line your change starts from and how to name the branch.
3. **Write the code**, with tests, following the style of the surrounding code.
4. **Open the pull request** against the branch your change targets. Filling in the pull request
   template is mandatory, and the title must be a valid
   [Conventional Commit](https://www.conventionalcommits.org/) because it becomes the
   squash-merge commit. Link the issue in the `Closes #` line.
5. A maintainer reviews. Once approved and green, it is squash-merged. Auto-merge is off;
   `mise run pr:merge <number>` waits for green checks, adds the PR to the merge queue (or squash-merges directly while the queue is off) and waits until it is `MERGED`.

## Branch model

NL Portal is trunk-based ([ADR 0019](site/development/adr/0019-trunk-based-continuous-delivery.md)):

- **`main`** - the only long-lived line and the default branch. All work targets `main`, including
  bug fixes and security patches. Every merge builds the images once and tests them; a release
  promotes one of those builds (see [the release how-to](site/development/workflows/release.md)).
  Versions come from tags, and `CHANGELOG.md` is written by the changelog bot at promotion time; it
  isn't hand-edited.

Contributor branches are cut from `main` and merge back through a pull request:

- **`feature/*`** - new functionality (optionally split into short-lived `story/*` branches that
  merge back into the feature branch).
- **`bugfix/*`** - bug fixes.
- **`chore/*`** - maintenance tasks: removals, cleanup, dependency and tooling upkeep
  (e.g. `chore/remove-case-module-103`). This is the form `AGENTS.md` prescribes for AI-assisted work.

### Fixes and security patches

A fix follows the same path as any other change: pull request to `main`, the same gates, then a patch
release by promoting the resulting build. There are no maintenance lines; one is created only when a
second major version has to be supported in parallel.

Security fixes must reference the relevant vulnerability identifier in the fix commit - that
reference is how a vulnerability is confirmed patched.

## Commit messages

This repository uses [Conventional Commits](https://www.conventionalcommits.org/). Format:

```
<type>(<optional scope>): <description>
```

Common types: `feat`, `fix`, `docs`, `refactor`, `test`, `build`, `ci`, `chore`. Example:

```
fix(zgw): handle empty zaak result in case overview
```

Because pull requests are **squash-merged**, the PR title is what lands on the branch - make it a
valid Conventional Commit.

## Building and testing locally

Tasks run through [mise](https://mise.jdx.dev/) from the repo root; it also installs the pinned Java
and pnpm. The aggregates cover backend and frontend at once:

- `mise run build` compiles and assembles everything.
- `mise run test` runs the unit tests of backend, frontend and scripts.
- `mise run lint` runs ktlint/Spotless, ESLint, Stylelint, the typecheck, Prettier, actionlint and zizmor (config and exceptions in `.github/zizmor.yml`) on the
  GitHub workflows and a check that inline mise tasks with bash syntax set `shell = "bash -c"`.
- `mise run arch-check` checks the ArchUnit layer rules.

Integration tests run with `mise run backend:integration-test`. No database is needed; only the
`zgw:openklant` integration tests start an OpenKlant container through the docker-compose plugin, so
Docker must be running for those. The PR gate in CI runs `mise run backend:check` (the full
`./gradlew build`, integration tests included) and `mise run frontend:check`.

`mise tasks` lists every task with its description. See `backend/README.md`, `frontend/README.md` and
`docker-compose/README.md` for details.

## Helm-chart

Een PR die `helm/nl-portal` wijzigt, moet `version` in `helm/nl-portal/Chart.yaml` ophogen: `mise run helm:ct-lint` (chart-testing, CI-job
`helm-chart-version`) faalt anders. `mise run helm:kind-install` (CI-job `helm-chart-install`, vereist Docker) installeert de chart als subchart van een
dummy-base-chart (`helm/kind-test/dummy-base`) op kind, in een namespace met Pod Security "restricted", en wacht tot backend en frontend ready zijn.
De installatie test het image uit dezelfde run (dat van de PR als die backend of frontend raakt, anders de laatste groene `main`-build; zie [CI-toolchain](site/development/workflows/ci-toolchain.md#welk-image-test-de-kind-installatie)); de tenantbestanden in die dummy-chart moeten dus passen bij het schema van die image. `helm/` heeft codeowners (`.github/CODEOWNERS`).

## CodeGraph (optional)

CodeGraph indexes the codebase so an AI agent can look up symbols, call paths and callers in one call instead of
reading files. It is optional and nothing in the build depends on it. The index and the MCP configuration are per
machine: `.codegraph/` and `.mcp.json` are both in `.gitignore`.

To use it:

1. Make sure the `codegraph` CLI is on your `PATH`.
2. From the repo root, run `codegraph init -y`. It builds the initial index in `.codegraph/`. `codegraph sync` brings
   the index up to date after changes made while no CodeGraph server was running, and `codegraph status` shows its
   state.
3. Create `.mcp.json` in the repo root so your agent can call the `codegraph` tools:

   ```json
   {
     "mcpServers": {
       "codegraph": {
         "type": "stdio",
         "command": "codegraph",
         "args": ["serve", "--mcp"],
         "alwaysLoad": true
       }
     }
   }
   ```

The rest is already in the repository: `.claude/settings.json` allows the `codegraph` tools and runs a prompt hook
(`scripts/codegraph-prompt-hook.mjs`) that skips system-generated messages, and `.claude/CLAUDE.md` tells agents when
to use CodeGraph. To remove it again, run `codegraph uninit` and delete `.mcp.json`.

## Copyright headers

Every backend `.kt` / `.kts` and frontend `.ts` / `.tsx` / `.js` / `.jsx` file
carries the EUPL 1.2 header, in one of two forms
([ADR 0015](site/development/adr/0015-copyright-headers-pink-edition.md)):

- A file that already has `Copyright 2015-<year> Den Haag, Ritense, the Netherlands.`
  keeps it, also when you change it. Its year is frozen.
- Every other file, so every new file, gets
  `Copyright <year> PinkRoccade Local Government B.V.`. The end year moves to the
  current year when the file is changed (`2026` becomes `2026-2027`).

Both templates live in `backend/licenses/`. Never remove a Ritense header by hand:
the tooling would then put the PinkRoccade header on that file. Enforcement:

- Any change: `mise run copyright:check` (part of `mise run lint`, own CI job) compares with the target branch:
  a new source file needs the PinkRoccade header, and in a changed, moved or copied file the existing header
  stays as it was (Ritense including its year; for PinkRoccade only the year may move). A rename or copy
  that git detects only counts as a move when the content without the header comment is at least 70% the same
  lines; otherwise it is a new file and gets the PinkRoccade header.

- Backend: `mise run backend:lint` (`./gradlew spotlessCheck`; CI-blocking, part
  of `check` / `build`). Apply locally with `./gradlew spotlessApply` from
  `backend/`; that also brings the PinkRoccade year up to date in files that
  differ from `origin/main` (another base: `-PcopyrightRatchetFrom=<ref>`).
- Frontend: `mise run frontend:lint` (CI-blocking via `mise run frontend:check` in `_validate-build.yml`, husky
  pre-commit via lint-staged, husky pre-push via `.husky/pre-push`). Apply /
  auto-repair locally with `pnpm lint:fix`. Lint-staged brings the PinkRoccade
  year of committed files up to date via `eslint.copyright-year.config.mjs`.

The frontend quality gate is normally Prettier, not ESLint. The `copyright/header`
rule (`frontend/eslint-rules/copyright-header.mjs`) is an intentional exception
because ESLint is the only tool with a fixable header rule that plugs into the
existing husky / lint-staged wiring.
`eslint-config-prettier` is included in the flat config so ESLint's stylistic
rules cannot collide with Prettier.

The header-consolidation rewrite is listed in `.git-blame-ignore-revs`. GitHub's
blame view and most IDEs (IntelliJ, VS Code + GitLens) honor this file
automatically. If your tooling doesn't, run
`git config blame.ignoreRevsFile .git-blame-ignore-revs` once locally so
`git blame` skips the rewrite.

## Code of Conduct

By participating you agree to abide by our [Code of Conduct](./CODE_OF_CONDUCT.md).

## Security

Please report security issues privately - see the [Security Policy](./SECURITY.md). Do not open a
public issue for vulnerabilities.

## Where documentation lives

All documentation (architecture, ADRs, workflows, product docs) lives in one VitePress site under
[`site/`](site/). Preview it with `mise run docs:dev`; `mise run docs:build` runs the same
navigation, dead-link and anchor checks as CI. Start at the section that fits:
[Architectuur](site/architectuur/index.md), [Gebruik & inrichting](site/gebruik-en-inrichting/index.md),
[Hosting & configuratie](site/hosting-en-configuratie/index.md), [Development](site/development/index.md).
