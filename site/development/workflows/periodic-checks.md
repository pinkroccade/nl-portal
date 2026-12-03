# Workflow: periodieke checks

Eén overzicht van alle security- en kwaliteitschecks die *niet* op elke push/PR draaien, maar op
een vaste cadans - en wat er gebeurt zodra een van die checks (of een van de wél-continue checks)
iets Critical/High vindt. Dit document dupliceert [`security.md`](./security.md),
[`dependency-updates.md`](./dependency-updates.md) en [`sbom.md`](./sbom.md) niet; het verwijst ernaar
en voegt de twee lagen toe die daar nog ontbraken: een afgedwongen maandelijkse cadans, en directe
escalatie bij een productie-relevante vondst.

## 1. Wat al continu/wekelijks draait (ongewijzigd)

| Check | Cadans | Workflow |
|---|---|---|
| SAST frontend | Elke push naar `main` + elke PR | [`sonarcloud.yml`](https://github.com/pinkroccade/nl-portal/blob/main/.github/workflows/sonarcloud.yml) |
| SAST Keycloak-provider (Java) | Elke push naar `main` en elke PR die `keycloak/provider` raakt | [`sonarcloud.yml`](https://github.com/pinkroccade/nl-portal/blob/main/.github/workflows/sonarcloud.yml) (job `keycloak-provider`) |
| SAST backend | Elke push naar `main` (in de build-once-run) + elke PR (in de CI-build); hergebruikt de testresultaten van die run, geen aparte testrun | [`build-once.yml`](https://github.com/pinkroccade/nl-portal/blob/main/.github/workflows/build-once.yml), [`_validate-build.yml`](https://github.com/pinkroccade/nl-portal/blob/main/.github/workflows/_validate-build.yml) |
| Secret-scanning | Elke push naar `main` + elke PR | [`secret-scan.yml`](https://github.com/pinkroccade/nl-portal/blob/main/.github/workflows/secret-scan.yml) |
| Backend dependency-kwetsbaarheden | Wekelijks, zo 18:00 UTC | [`dependency-check.yml`](https://github.com/pinkroccade/nl-portal/blob/main/.github/workflows/dependency-check.yml) |
| Frontend dependency-kwetsbaarheden | Wekelijks, zo 19:00 UTC | [`frontend-vulnerability-scan.yml`](https://github.com/pinkroccade/nl-portal/blob/main/.github/workflows/frontend-vulnerability-scan.yml) |
| Dependency-updates (minor/patch) | Wekelijks, zo 18-23 UTC | Renovate (`.github/renovate.json`) |

Dit is niets nieuws - zie [`security.md`](./security.md)'s "Repeat"-sectie. Deze tabel bestaat hier
alleen om het complete beeld te laten zien naast de nieuwe laag hieronder.

**Belangrijk, specifiek voor deze fork** (`pinkroccade/nl-portal`): Renovate's config bestaat al
langer, maar de Renovate GitHub App moet apart op *deze* fork geïnstalleerd zijn
(github.com/apps/renovate) voordat er ook echt iets draait - een config-bestand alleen doet niets.
Geverifieerd actief sinds 2026-10-22 (zie issue #31, "Dependency Dashboard").

## 2. De nieuwe laag: maandelijks, oordeel-vereisend

Deze checks hadden een mise-task, maar geen cadans - ze gebeurden alleen als iemand er expliciet
aan dacht. `.github/workflows/periodic-maintenance.yml` draait ze nu maandelijks (1e van de maand,
06:00 UTC) en post de uitkomst als een nieuwe reactie op het doorlopende issue **"Periodieke
onderhoudscontrole"** (zelfde issue blijft open, elke maand een nieuwe reactie - vergelijkbaar met
Renovate's eigen Dependency Dashboard-issue, maar dan voor deze checks).

| Check | mise-task | Wat het oplevert |
|---|---|---|
| Major-dependency-review | `deps:outdated` | Lijst beschikbare major-updates (zie [dependency-updates.md §2](./dependency-updates.md)) |
| SonarCloud-backlog-triage | `sonar:issues` | Open Bug-issues per project, gegroepeerd per regel |
| License-rapport | `security:license-report` | `generateLicenseReport`, nooit falend |
| License-allowlist-check | `security:check-license` | `checkLicense` - toetst de licenties aan de allowlist; faalt bij een niet-toegestane licentie |
| CVE-uitzonderingen herbeoordelen | - | `backend/cve-exclusions.xml` + de `braces`-uitzondering in `frontend/pnpm-workspace.yaml`; de `braces`-advisory (GHSA-vfj7-8cjw-p6xm) wordt automatisch tegen GitHub's advisory-API gecheckt |

Lokaal uitvoeren zonder op de 1e van de maand te wachten:

```bash
mise run deps:outdated
mise run sonar:issues
mise run security:license-report
mise run security:check-license
node scripts/periodic-maintenance.mjs   # vereist gh CLI + GH_TOKEN, post naar het echte issue
```

## 3. Escalatie: direct handelen bij Critical/High

Vier van de al-bestaande, continue/wekelijkse workflows krijgen een extra stap die bij een
Critical/High-bevinding automatisch een eigen GitHub-issue aanmaakt (label `security` +
`severity:critical`/`severity:high`), in plaats van te wachten op de maandelijkse batch hierboven.
Dit is de reden waarom een vondst na livegang niet onopgemerkt in een rode CI-run kan blijven
liggen.

| Workflow | Bron | Drempel |
|---|---|---|
| `dependency-check.yml` | OWASP Dependency-Check JSON-rapport | severity Critical/High |
| `frontend-vulnerability-scan.yml` | grype JSON-output | severity Critical/High |
| `build-once.yml` (`escalate-sonar`, backend) en `sonarcloud.yml` (`escalate`, frontend en Keycloak-provider), alleen op push naar `main` | SonarCloud API, `types=VULNERABILITY` | severity Blocker/Critical |
| `secret-scan.yml` | gitleaks JSON-rapport (`--redact`, nooit de rauwe secret) | elke bevinding |

Gedeelde logica in [`scripts/escalate-findings.mjs`](https://github.com/pinkroccade/nl-portal/blob/main/scripts/escalate-findings.mjs)
(unit-getest: zie `scripts/escalate-findings.test.mjs`):

- **Dedupliceren**: een dependency-bevinding (dependency-check, grype) is hetzelfde als een
  bestaand issue bij dezelfde CVE-/GHSA-id voor hetzelfde artefact **zonder versie**:
  `grpc-netty-shaded-1.84.1.jar` en `grpc-netty-shaded-1.85.1.jar` tellen als één artefact, zodat
  een versiebump geen nieuwe reeks issues oplevert. Voor SonarCloud en gitleaks blijft de
  Sonar-issue-key of gitleaks-fingerprint in de titel de sleutel. Bestaat er een open issue met
  dezelfde sleutel, dan gebeurt er niets - zo spamt een aanhoudende wekelijkse bevinding niet elke
  week een nieuw issue.
- **Gesloten issue: heropenen met comment**: is het issue met dezelfde sleutel in de afgelopen 90
  dagen gesloten, dan wordt geen nieuw issue aangemaakt maar het bestaande heropend, met een
  comment die de nieuw gemelde versie noemt. Bij meerdere treffers wint een als *completed*
  gesloten issue van een *not planned* (bijvoorbeeld een gesloten duplicaat), daarna het meest
  recent gesloten. Gekozen voor heropenen in plaats van alleen een comment: de scanner meldt de
  bevinding nog, dus ze is niet opgelost, en na heropenen is de volgende run weer een no-op in
  plaats van een wekelijks herhaalde comment. Een geaccepteerd risico leg je daarom vast als
  suppressie in de scanner (dependency-check-suppressie of grype-ignore), niet door het issue te
  sluiten. Een issue dat langer dan 90 dagen dicht is, telt niet meer mee; dan volgt een nieuw
  issue.
- **SonarCloud-drempel**: alleen issue-type Vulnerability op Blocker/Critical-niveau escaleert
  direct; Bug/Code Smell en lagere severities blijven in de maandelijkse `sonar:issues`-triage uit
  §2 - anders te veel ruis op elke push.
- **Bekende vertraging**: SonarCloud's eigen analyse-verwerking loopt soms een paar minuten achter
  op de `escalate`-job (zie ook de operationele les hierover in de architectuurreview van
  2026-10-22). Een gemiste bevinding komt dan bij de eerstvolgende push naar `main` alsnog naar
  boven - geen polling-loop toegevoegd om dit op te lossen, dat woog niet op tegen de complexiteit.

## 4. Bekende openstaande items (eerste regel in het tracking-issue)

- **`braces` GHSA-vfj7-8cjw-p6xm**: nog geen upstream-fix (laatst gecontroleerd 2026-10-22,
  `first_patched_version: null`). De uitzondering in `frontend/pnpm-workspace.yaml` blijft staan;
  `scripts/periodic-maintenance.mjs` checkt dit automatisch elke maand bij GitHub's advisory-API en
  meldt zodra er wél een fix beschikbaar is.

## 5. Eigenaarschap

Momenteel is er één maintainer, die zelf op elk escalatie-issue en de maandelijkse checklist
handelt. Bij livegang in productie wordt dit onderdeel van het team-proces (rotatie/toewijzing) -
dit document gaat daar nu nog niet op vooruitlopen.

## 6. Bronversies nalopen

Periodiek (bij de maandelijkse onderhoudscontrole uit §2, en altijd bij het begin van een nieuw
securitytraject) controleren of de bronversies in het register
[normatieve bronnen](../../compliance/normatieve-bronnen.md) nog actueel zijn: bestaat er een nieuwere
ASVS-versie dan 5.0.0, is een gebruikte RFC vervangen of aangevuld (bijvoorbeeld RFC 8693), en is een
niet zelf gelezen bron intussen wel gelezen? Werk dan versie en "geraadpleegd op" bij en toets de
matrixrijen opnieuw. `mise run compliance:check` bewaakt de consistentie van het register, niet de
actualiteit van de bronnen.
