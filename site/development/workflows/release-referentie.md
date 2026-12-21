# Referentie: releasen

*Diátaxis: referentie.* Workflows, invoer, tags, artefacten en handtekeningen van het releaseproces. Uitleg: [hoe releasen werkt](./release-uitleg.md);
stappen: [een release maken](./release.md).

## Workflows

| Workflow | Start | Doet |
|---|---|---|
| `build-once.yml` | push op `main` (niet bij alleen `site/**`, `docs/**` of `*.md`) | Bouwt één keer, draait de poorten, pusht en ondertekent `<versie>-<sha>` |
| `promote.yml` | handmatig, alleen vanaf `main`, achter de `release`-environment | Retagt een geslaagde build tot release, ondertekent, attesteert en maakt de GitHub Release |

Poorten en volgorde van `build-once.yml`: stage backend en frontend (parallel: compileren, unit- en integratietests, SBOM-bundel), smoke
(quickstart-compose, BFF-login en GraphQL), images (parallel: bouwen, pushen, ondertekenen, SBOM attesteren), summary.

Proefrun van de poorten op een branch: `gh workflow run build-once.yml --ref <branch>` (zonder `-f publish=true` wordt niets gepusht).

## Invoer van `promote.yml`

| Invoer | Standaard | Betekenis |
|---|---|---|
| `build` | leeg: nieuwste geslaagde push-run van `build-once.yml` op `main` | Commit-sha (kort of volledig, minstens 7 tekens) of build-tag `<versie>-<sha>` |
| `version` | de versie uit de build-tag | Release-versie `x.y.z`. De versie in de build-tag volgt uit de tags en de Conventional Commits (`node scripts/versie-uit-tags.mjs volgende`; zolang de laatste tag 0.x is, kies je 1.0.0 hier bewust, tot en met de release van 1.0.0); `version.txt` bestaat niet meer |

## Changelog-bot

`promote.yml` maakt de GitHub Release met de changelog-sectie van de commits tussen de vorige `x.y.z`-tag en de gepromoveerde commit. De job
`changelog` zet dezelfde sectie via een PR (`chore/changelog-<versie>`, titel `chore(release): changelog <versie>`) in `CHANGELOG.md` op `main`
en squash-merget die zodra `ci-required` groen is. Opnieuw starten is veilig: staat de versie al in `CHANGELOG.md`, dan gebeurt er niets. De
GitHub App `NL_PORTAL_APP_*` heeft hiervoor `contents: write` en `pull-requests: write` nodig. Een commit die alleen `CHANGELOG.md` raakt start
`build-once.yml` niet (paths-ignore).

## Tags per image

Voor `ghcr.io/pinkroccade/nl-portal-backend` en `ghcr.io/pinkroccade/nl-portal-frontend`:

| Tag | Gezet door | Beweegt |
|---|---|---|
| `<versie>-<sha>` | `build-once.yml` | nooit |
| `x.y.z` | `promote.yml` | nooit; een andere digest wordt geweigerd |
| `x.y` | `promote.yml` | alleen naar een versie die niet lager is dan de hoogste in die minor |
| `x` | `promote.yml` | alleen naar een versie die niet lager is dan de hoogste in die major |
| `latest` | `promote.yml` | alleen naar een versie die niet lager is dan de hoogste release |

De regel staat in `scripts/promote-tags.mjs` (tests: `scripts/promote-tags.test.mjs`). De hoogste bestaande versie komt uit de git-tags `x.y.z`.
`promote.yml` zet de git-tag vóór het retaggen, zodat die toestand ook klopt als een run halverwege afbreekt.

## Artefacten

| Artefact | Waar | Inhoud | Bewaartermijn |
|---|---|---|---|
| `build-digests` | run van `build-once.yml` | `build-digests.json`: build-tag, commit, digest backend en frontend | standaard 90 dagen van GitHub-artefacten; een oudere build is daarna niet via `promote.yml` te promoveren |
| `backend-reports` | run van `build-once.yml` | `backend-reports.tar`: bron-SBOM en licentierapport van het backend | 90 dagen, gelijk aan `build-digests`; ontbreekt het artefact, dan faalt `promote.yml` |
| GitHub Release | releases van de repository | notes, image-SBOM's per image, backend-SBOM, licentierapport en `referentie.json` | permanent |

`referentie.json` (#1363, [ADR 0039](../adr/0039-locatie-referentie-endpoint.md)) is het bestand `backend/schema/referentie.json` op de gepromoveerde commit, gelezen uit git en alleen toegevoegd: `promote.yml` gebruikt hier geen `--clobber`. De controle (`node scripts/referentie-publicatie.mjs klaarzetten`, lokaal `mise run referentie:klaarzetten`) draait vóór de tag, retag, handtekening en release, zodat een ontbrekend bestand geen halve release achterlaat. Staat het asset al, dan moet het byte-gelijk zijn, anders faalt de promotie. De GitHub-instelling voor onveranderlijke releases staat uit; "nooit overschreven" wordt bewaakt door de workflow en de byte-controle. Optioneel vervolg: eerst een concept-release maken, uploaden en dan publiceren. Het URL-patroon voor de config-viewer staat in de [veldreferentie](../../hosting-en-configuratie/tenantbestand-referentie.md#machineleesbaar-bestand-per-release).

De notes komen uit `CHANGELOG.md` als daar een sectie voor de versie staat, anders genereert GitHub ze.

## Handtekeningen en attestaties

Keyless cosign via GitHub OIDC; issuer `https://token.actions.githubusercontent.com`. Elke digest heeft er twee:

| Gezet door | Certificaat-identiteit |
|---|---|
| Build | `https://github.com/pinkroccade/nl-portal/.github/workflows/_build-app-image.yml@refs/heads/main` |
| Promotie | `https://github.com/pinkroccade/nl-portal/.github/workflows/promote.yml@refs/heads/main` |

Beide digests hebben ook een CycloneDX-SBOM-attestatie (`cosign verify-attestation --type cyclonedx`). Verifieer met `--certificate-identity` en
`--certificate-oidc-issuer`; zie [de how-to](./release.md) voor een compleet commando.

## Eén build per stack (#646)

`_image-build.yml` bouwt per stack één keer (amd64 en arm64, BuildKit-provenance `mode=max`) en pusht dat image op digest, zonder tag. De smoke-poort draait de amd64-variant van die digest; de arm64-variant is niet gesmoked, want de runner heeft geen arm64 en de compose-stack draait er niet onder emulatie. Pas daarna zet `_build-app-image.yml` de tag op dezelfde digest, ondertekent, attesteert en verifieert op de digest (`cosign verify`, `verify-attestation`, en een controle dat de BuildKit-provenance per platform aanwezig is; die provenance zelf is niet apart ondertekend, de handtekening op de index dekt de digest). Een mislukte smoke-poort laat dus wel een ongetagde, ongetekende digest in ghcr achter; `promote.yml` weigert die, omdat de handtekening ontbreekt. De basis-images in de Dockerfiles staan op digest; Renovate (`docker:pinDigests`) houdt ze bij.

## Rechten en geheimen

- `promote.yml` heeft `packages: write` (tags), `id-token: write` (handtekening) en haalt een token van de GitHub App (`NL_PORTAL_APP_*`) met `contents: write` voor de git-tag en de Release.
- De `release`-environment bepaalt wie mag goedkeuren.
- Er is één `promote`-concurrencygroep: promoties lopen na elkaar. Een derde dispatch vervangt een tweede die nog op goedkeuring wacht.
