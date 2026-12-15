# AGENTS.md

Guidance for AI coding agents working in this repository. This assumes Claude Code with the
[aihero.dev](https://www.aihero.dev/) skill set (`grilling`, `domain-modeling`, `tdd`, `codebase-design`,
`diagnosing-bugs`, `code-review`, `simplify`, `pr`, `research`, `prototype`, `wayfinder`,
`improve-codebase-architecture`) installed. Start with [README.md](./README.md) for what NL Portal is and
how the monorepo is laid out.

Issue tracker: GitHub Issues on this repo (`gh issue ...`), using native sub-issues and blocking
relationships. Any skill that needs to find, file, or link a ticket — `wayfinder`'s map and tickets
included — looks here.

## Hard rules

Read these before anything else; every other section is reference.

1. **Skill first.** Match the task to the table under "Workflow" and call that skill before acting.
2. **Eigen branch per taak.** Elke taak krijgt een eigen branch vanaf `main`, ook als je al op een
   andere branch staat; changes reach `main` only through a PR (see "Branches").
3. **Hooks pass.** Run `git commit` and `git push` directly and let the Husky hooks pass; fix the
   cause when one fails, never `--no-verify` (see "Git hooks and `pnpm`").
4. **Mise for tasks.** Run scripts and repeatable tasks as `mise run <task>`; add a task when none
   exists. `mise tasks` lists what exists.
5. **Done means green.** Build and tests pass per "Before you call it done"; a security- or
   dependency-relevant change also passes the matching `mise run security:*` task.
6. **PR title is a Conventional Commit** and non-trivial work starts from an issue (see
   "Contributing").

## Agent skills

### Issue tracker

Issues live as GitHub Issues on this repo (`gh issue ...`). See
[docs/agents/issue-tracker.md](docs/agents/issue-tracker.md).

### Triage labels

Default canonical labels (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`,
`wontfix`), plus `epic` for an umbrella issue split into sub-tickets: work its sub-tickets, never the
epic itself. See [docs/agents/triage-labels.md](docs/agents/triage-labels.md).

### Domain docs

Single-context: `GLOSSARY.md` + `site/development/adr/` at the repo root. See
[docs/agents/domain.md](docs/agents/domain.md).

## Workflow: use the matching skill

Don't freelance a task a skill already covers. Before acting, match the situation below and call that
skill first:

| Situation | Skill |
|---|---|
| Stress-testing a design or architecture decision before building it | `grilling` |
| Sharpening domain language in `GLOSSARY.md`, or writing an ADR | `domain-modeling` |
| Designing or deepening a module's interface | `codebase-design` |
| Scanning the codebase for deepening/architecture-improvement candidates | `improve-codebase-architecture` |
| Building a feature or fixing a bug | `tdd` |
| Building or changing a frontend feature (page, query, component, exported prop) | `frontend-slice`, next to `tdd` |
| Building a well-scoped ticket: known files, an existing mise task as test, no design or security decision | outsource it: werkpakket plus `mise run agent:uitbesteden`, following [uitbesteden.md](site/development/workflows/uitbesteden.md) |
| Building a new module with an external source (a koppeling) | `tdd` per layer, following the blueprint [nieuwe-koppeling.md](site/development/workflows/nieuwe-koppeling.md) (`afval` is the reference) |
| Implementing an epic (a spec split into tickets) | `implement-spec`, following [epic-werkwijze.md](site/development/workflows/epic-werkwijze.md) |
| Investigating a hard bug or a performance regression | `diagnosing-bugs` |
| Reviewing changes before opening a PR | `code-review` (toetst aan [CODING_STANDARDS.md](./CODING_STANDARDS.md); `security-review` for security-sensitive changes) |
| A quality pass that isn't a bug hunt | `simplify` |
| Writing the PR description | `pr` |
| Bringing documentation in line with a change (`site/`, README, walkthroughs) | subagent `docs-bijwerker` (Haiku); ADRs and `GLOSSARY.md` stay with `domain-modeling` |
| Researching external facts or docs before deciding | `research` |
| Sanity-checking a design question with a throwaway prototype | `prototype` |

This is a **must**, not a default — the point is to avoid ad hoc changes. The only exception is a
trivial, mechanical change (a typo, a documentation fix, a dependency bump), matching the
exemption in [CONTRIBUTING.md](./CONTRIBUTING.md). If nothing in the table fits, don't improvise
either: run `research` or `grilling` first to pin down the approach, then build it.

## Adding new functionality

Start from [site/development/workflows/spec-driven-development.md](site/development/workflows/spec-driven-development.md)
(Dutch) rather than jumping straight to code — it ties the spec, threat-model, build and
architecture-doc-update steps together. Within that workflow: the build step is a `tdd` seam (for a new koppeling: [nieuwe-koppeling.md](site/development/workflows/nieuwe-koppeling.md)), and any
step that touches `GLOSSARY.md` or an ADR is a `domain-modeling` seam.

## Before you call it done

From the repo root:

```shell
mise run build                    # compile and assemble backend and frontend
mise run test                     # unit tests of backend, frontend and scripts, ArchUnit included; no integration tests (those need Docker)
mise run lint                     # ktlint/Spotless, ESLint, Stylelint, typecheck, Prettier, actionlint and zizmor (workflows), bash-syntaxis in mise-taken
mise run backend:pitest-diff      # only when backend/core changed: fast local loop (changed classes, tests that name them)
mise run backend:pitest-changed   # only when backend/core changed: CI's full 80% mutation gate; slow, run in the background
```

Narrow a loop with a domain task (`backend:test`, `frontend:lint`, `arch-check` for only the ArchUnit
rules, ...); `mise tasks` lists them all. Integration tests run with
`mise run backend:integration-test` when Docker is there.

CI rood op een PR? `mise run ci:waarom <pr>` toont per falende check de eerste fout, falende tests,
pitest-overlevers en ongedekte nieuwe Sonar-regels, in plaats van een eigen keten van `gh`-aanroepen.

Gradle hangs without output: stop stale daemons with `mise exec -- ./gradlew --stop` from `backend/`
and rerun.
Send long runs to a log file instead of piping through `grep`/`head`, which buffers until the end.
The same goes for `git push` and `git commit`: never pipe them (`| tail`, `| grep`), because the hooks start a
Gradle daemon that keeps the pipe open and the command never returns. Redirect to a file outside the repo (`> "${TMPDIR:-/tmp}/nl-portal-logs/push.log" 2>&1`, after `mkdir -p` on that folder)
and read that.

For a security- or dependency-relevant change, also run the applicable `mise run security:*` task
(see below) before considering it done.

### Branches: never commit on `main`

Before the first edit or commit of any task, run `git branch --show-current` and `git status --short`.
Cut a branch for the task from `main` (`git switch -c <type>/<short-name>-<issue>`, e.g.
`chore/remove-case-module-103`). Staat de huidige branch voor een ander ticket, of bevat de werkboom
wijzigingen die niet van jou zijn (bijvoorbeeld van een andere sessie), werk dan in een worktree:
`git worktree add -b <branch> ../nl-portal-worktrees/<map> main` (alle worktrees staan in die ene map naast de repo, nooit los in de projectenmap); ruim hem op met `mise run worktree:opruimen ../nl-portal-worktrees/<map>` (onder Windows krijgt `git worktree remove` diepe `node_modules`-paden niet weg: `Filename too long`). Stage alleen je eigen paden (nooit `git add <map>` op
een vuile werkboom) en controleer `git diff --cached --stat` vóór het commit. Types: `feat`, `fix`, `docs`, `refactor`, `test`, `build`, `ci` and
`chore`; maintenance tasks (removals, cleanup, dependency and tooling upkeep) use `chore/`.
Never commit to or push `main` directly, also not "just locally":
changes reach `main` only through a PR. If a commit already landed on `main` by mistake and is not
pushed, move it: `git branch <new-branch> && git reset --hard origin/main && git switch <new-branch>`.

### Sessie afronden

Een sessie is af als haar werk een PR heeft en na de merge is opgeruimd. Draai vóór je een sessie
afsluit of archiveert `mise run sessie:opruimen` (dry-run): de uitvoer toont gemergde worktrees en branches
en meldt onder "Werk zonder PR" wat nog een PR nodig heeft of bewust weg moet. Met `-- --ja` ruimt de
taak de gemergde op; werk zonder PR laat ze staan.

### Git hooks and `pnpm`

Draai `git commit` en `git push` direct: de Husky-hooks onder `frontend/.husky` draaien `pnpm` en
Gradle zelf via `mise exec` wanneer mise aanwezig is, dus ook vanuit een shell zonder mise-activatie.
Gebruik nooit `--no-verify`. Python is niet geïnstalleerd; gebruik `mise exec -- node` voor scripts.

Documentatie, commitberichten en ADR's schrijf je in het Nederlands (domeintaal); gespreksoutput mag Engels zijn.

## Repo-indeling

Geen root-`package.json`/`node_modules`. Node-tooling (Husky, lint-staged, commitlint,
pnpm-workspace) leeft onder `frontend/`. Backend-tooling (Gradle, Spotless/ktlint) leeft onder
`backend/`. Zoek dus per ecosysteem, niet op repo-root.

## Architecture & domain

- [site/architectuur/arc42](site/architectuur/arc42) — arc42 architecture (Dutch); [site/likec4](site/likec4) — the C1/C2/C3
  model (`mise run likec4:start` to preview it).
- [site/development/workflows/performance-testing.md](site/development/workflows/performance-testing.md) — k6-performancetesten:
  lokaal meten, baseline bijwerken, omslagpunt vaststellen, nachtelijke run lezen (`mise tasks` toont de `perf:*`-taken).
- [site/development/walkthrough.md](site/development/walkthrough.md) en
  [walkthrough-frontend.md](site/development/walkthrough-frontend.md) — leesroute voor nieuwe developers. Werk ze
  bij als een wijziging modules, packages, de opstartketen, authenticatie of de voorbeeldslice raakt.
- [GLOSSARY.md](GLOSSARY.md) — canonical domain terminology (Dutch), kept free of implementation
  details. Use `domain-modeling` to sharpen a term when its usage drifts from this, or to add one
  when a module gets named after it.
- [site/development/adr](site/development/adr) — architecture decision records. Only write one when the decision is hard to
  reverse, surprising without context, and the result of a real trade-off (see
  [site/development/adr/index.md](site/development/adr/index.md)); use `domain-modeling` to drive it.
- All other documentation lives in one VitePress site under [site/](site/) (`mise run docs:dev` to
  preview it): [Architectuur](site/architectuur/index.md), [Gebruik & inrichting](site/gebruik-en-inrichting/index.md),
  [Hosting & configuratie](site/hosting-en-configuratie/index.md), [Development](site/development/index.md)
  and, footer-only, [Compliance](site/compliance/index.md). Look there once something isn't in this file.

## Dependencies & security

- [site/development/workflows/dependency-updates.md](site/development/workflows/dependency-updates.md) and
  [site/development/workflows/security.md](site/development/workflows/security.md) (Dutch) are the source of truth; see also
  [SECURITY.md](SECURITY.md) for vulnerability disclosure.
- Use the `mise run security:*`, `sbom:*` and `deps:outdated*` tasks (`mise.toml`) for these jobs
  instead of hand-rolling `gradle`/`syft`/`grype`/`pnpm` invocations — they're what CI runs too.
- After any backend dependency bump, including the weekly Renovate PR, manually regenerate and
  commit `backend/gradle/verification-metadata.xml` via `mise run security:verify-dependencies` —
  this is not automated, and CI fails closed until it's done.

## CI-toolchain

[site/development/workflows/ci-toolchain.md](site/development/workflows/ci-toolchain.md) is the source
of truth. Three rules bind:

- A new tool goes in `[vars]` and on the task that uses it (`tools = { … }`, or `#MISE tools={…}` for a
  file task under `mise-tasks/`), **not** in `[tools]` — that holds only `pnpm` and `java`. A tool in
  `[tools]` is resolved by every job and takes the whole pipeline down when its upstream release breaks.
- A CI step reaches a **mise tool** through `mise run <task>`, never as a bare binary: a bare binary
  only works when the tool is installed globally, which is exactly what we don't do. No task yet? Add
  one. (`node` is the exception: it comes from the runner image or `actions/setup-node`, not mise.)
- Every workflow sets mise up through `./.github/actions/setup-mise`, never `jdx/mise-action` directly.
  Bumping a tool in `[tools]` or `[vars]`, or adding one to a task, means rerunning
  `mise lock -p linux-x64,windows-x64,macos-arm64` and committing `mise.lock`; `mise.lock` covers all tools and
  `locked = true` keeps a task call from topping it up (`mise run mise:lock-check` guards this in CI).

## Contributing

Open an issue before a non-trivial PR, and give the PR title a valid
[Conventional Commit](https://www.conventionalcommits.org/) form — it becomes the squash-merge
message. See [CONTRIBUTING.md](CONTRIBUTING.md) for the full branch model and review process.
Auto-merge staat uit: `mise run pr:merge <nr>` wacht op groene checks, voegt de PR toe aan de merge queue (ADR 0027; zolang die uit staat merget hij direct met squash) en wacht tot hij `MERGED` is. Hij stopt bij een falende check, een conflict of een PR die uit de queue is gehaald.
Commitlint (`@commitlint/config-conventional`) controleert ook merge-commits: `merge:` is geen toegestaan type, dus geef een merge-commit het type van het ticket (bijvoorbeeld `chore: merge main in <branch>`), met het subject in kleine letters en een header van hooguit 100 tekens.
