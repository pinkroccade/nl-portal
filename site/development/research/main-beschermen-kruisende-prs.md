# main beschermen tegen kruisende PR's: merge queue of "branch moet up-to-date zijn"

Geraadpleegd op: 2026-12-03. Onderzoek voor [#764](https://github.com/pinkroccade/nl-portal/issues/764), onderdeel van epic [#754](https://github.com/pinkroccade/nl-portal/issues/754) (CI sneller, actueel, betrouwbaar). De repo-instelling is aan de beheerders: dit onderzoek zelf wijzigt geen instelling en geen workflow. De PR die het meebrengt (ADR 0027) wijzigt wel `ci.yml`, alleen als voorbereiding op een queue.

> **Bijgewerkt na samenvoegen met `main` (2026-12-03).** Sinds de meting staan `keycloak`, `keycloak-stack` en `e2e-tenants` (ex-`smoke.yml`) in `ci.yml` en in `ci-required`, en is de backendbuild opgesplitst (#758). De cijfers over 15,7 minuten hieronder zijn van vóór die wijzigingen; zie "Nieuwe meting na #758 en de stackjobs". Waar de tekst `smoke.yml` noemt, bedoelt hij de situatie van vóór die wijziging.

Bronnen (alleen primair; per bewering in de tekst herhaald):

- **Q** = GitHub Docs, "Managing a merge queue": [docs.github.com/.../managing-a-merge-queue](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/configuring-pull-request-merges/managing-a-merge-queue). De bronmarkdown (voor de tekst die de renderer niet toonde, zoals de beschikbaarheid): [github/docs, managing-a-merge-queue.md](https://github.com/github/docs/blob/main/content/repositories/configuring-branches-and-merges-in-your-repository/configuring-pull-request-merges/managing-a-merge-queue.md), met de herbruikbare tekstblokken [gated-features/merge-queue.md](https://github.com/github/docs/blob/main/data/reusables/gated-features/merge-queue.md) en [pull_requests/merge-queue-overview.md](https://github.com/github/docs/blob/main/data/reusables/pull_requests/merge-queue-overview.md).
- **M** = GitHub Docs, "Merging a pull request with a merge queue": [docs.github.com/.../merging-a-pull-request-with-a-merge-queue](https://docs.github.com/en/pull-requests/collaborating-with-pull-requests/incorporating-changes-from-a-pull-request/merging-a-pull-request-with-a-merge-queue).
- **P** = GitHub Docs, "About protected branches": [docs.github.com/.../about-protected-branches](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-protected-branches/about-protected-branches).
- **E** = GitHub Docs, "Events that trigger workflows", sectie `merge_group`: [docs.github.com/.../events-that-trigger-workflows](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows).
- **T** = GitHub Docs, "Troubleshooting required status checks": [docs.github.com/.../troubleshooting-required-status-checks](https://docs.github.com/en/pull-requests/collaborating-with-pull-requests/collaborating-on-repositories-with-code-quality-features/troubleshooting-required-status-checks).
- **A** = GitHub Docs, "Automatically merging a pull request": [docs.github.com/.../automatically-merging-a-pull-request](https://docs.github.com/en/pull-requests/collaborating-with-pull-requests/incorporating-changes-from-a-pull-request/automatically-merging-a-pull-request).
- **F** = README van `dorny/paths-filter` op de in `ci.yml` gepinde commit `ceb8a2b8` (v4.0.3): [github.com/dorny/paths-filter](https://github.com/dorny/paths-filter/blob/ceb8a2b8f2d89434be7ff52d3de7ec3738c5cc9d/README.md).
- **C** = broncode van de GitHub CLI, `pkg/cmd/pr/merge/merge.go`: [github.com/cli/cli](https://github.com/cli/cli/blob/trunk/pkg/cmd/pr/merge/merge.go).

## Samenvatting

- **Het probleem is bevestigd en tijdgevoelig.** [#744](https://github.com/pinkroccade/nl-portal/pull/744) en [#745](https://github.com/pinkroccade/nl-portal/pull/745) zijn op 2026-12-02 binnen 23 seconden na elkaar gemerged (18:59:08 en 18:59:31 UTC), twee PR's die binnen een minuut van elkaar zijn aangemaakt. De repo staat nu op "niets doen": de verplichte check `ci-required` staat **niet** op "branch moet up-to-date zijn" (`strict: false`) en er is geen merge queue.
- **Alleen één check is verplicht: `ci-required`.** Dat is de aggregatiejob in `ci.yml`. Wat die niet afdekt (SonarCloud, secret-scan, build-once) beschermt `main` dus ook niet tegen kruisende PR's.
- **Gemeten kritiek pad: de backendbuild.** Mediaan 15,7 minuten, p90 18,4 minuten (muurkloktijd van `ci.yml` op PR's met backendwijzigingen). Alle andere PR's zijn in mediaan 1 tot 2 minuten groen.
- **Strict (b)** is in te stellen zonder codewijziging, maar serialiseert: elke merge maakt alle wachtende PR's `BEHIND`, en elke PR moet na het bijwerken de volle CI opnieuw doorlopen. `mise run pr:merge` stopt bij `BEHIND`, dus de werkwijze moet ook aangepast worden.
- **Merge queue (c)** is voor deze repo beschikbaar (publieke repo in een organisatie) en test elke PR op de combinatie met `main` en de PR's die voor hem staan, zonder dat een auteur zijn branch hoeft bij te werken. Het vraagt wel een codewijziging in `ci.yml`: zonder `merge_group`-trigger rapporteert `ci-required` niet en faalt elke merge. Er zit een concrete valkuil in `chart-docs-touched` (zie "Wat merge_group vraagt van deze workflows").
- **Aanbeveling:** zie "Aanbeveling" onderaan (optie c, in twee stappen).

## Wat er nu is (geverifieerd)

Gelezen met `gh api` (alleen lezen), op 2026-12-03:

| Wat | Waarde |
|---|---|
| Repo | `pinkroccade/nl-portal`, publiek, eigenaar is een Organization, organisatieplan `free` |
| Branch protection op `main` | klassieke regel; verplichte check: `ci-required` (bron: GitHub Actions); `strict: false` |
| Verplichte reviews op `main` | geen (`required_pull_request_reviews` is leeg) |
| `enforce_admins` op `main` | uit: beheerders kunnen de regel omzeilen |
| Ruleset voor `release/*.x` | `release-lines-require-ci`, actief, eist `ci-required`, `strict_required_status_checks_policy: false` |
| Ruleset die `main` raakt | geen |
| Repo-instelling auto-merge | uit (`allow_auto_merge: false`); squash-merge staat aan |
| Merge queue | niet aanwezig voor `main` |

Niet te achterhalen met mijn rechten: de bypass-lijst van de ruleset en wie als beheerder de regel mag omzeilen. De `gh api`-aanroepen op de branch-protection en de rulesets gaven wel antwoord, dus voor de bovenstaande waarden is niets afgeleid.

### Welke workflows en checks

Alleen `ci-required` is verplicht. De job heeft `if: always()` en vouwt de uitkomst van `validate` (backend en frontend), `test-scripts`, `java-version-consistent`, `mise-shell-consistent`, `copyright-headers`, `capabilities-docs-fresh`, `compliance-register-consistent`, `docs-site`, `workflows-lint`, `helm-chart`, `helm-chart-version`, `helm-chart-install` en `chart-docs-touched` samen. Een overgeslagen job telt als groen: de job faalt alleen bij `failure` of `cancelled`. Dat is het "path-gated" patroon dat GitHub zelf aanbeveelt: een voorwaarde op jobniveau rapporteert "Success" (T), terwijl een workflow die op `paths` is overgeslagen "Pending" blijft staan en de merge blokkeert (T). De opzet met één aggregatiejob omzeilt dat probleem al.

| Workflow | Trigger | Verplicht? |
|---|---|---|
| `ci.yml` (CI) | `pull_request` naar alleen `main` (`release/*.x` staat er niet in); `concurrency` per ref met `cancel-in-progress: true` (in deze PR: alleen voor `pull_request`); paths-filter in een `changes`-job (`dorny/paths-filter`) | ja, via `ci-required` |
| `smoke.yml` | bestaat niet meer op `main`: vervangen door de jobs `keycloak`, `keycloak-stack` en `e2e-tenants` in `ci.yml` (via `_smoke-stack.yml`), die wel in `ci-required` zitten | nu ja |
| `secret-scan.yml` | `push` naar `main`, `pull_request`, `workflow_dispatch` | nee |
| `sonarcloud.yml` | `pull_request`, `push` naar `main`, `workflow_dispatch` | nee |
| `build-once.yml` en de `build-and-publish-*`-workflows | push op `main`, PR en release (niet per workflow uitgespit) | nee |
| `dependency-check.yml`, `frontend-vulnerability-scan.yml` | `schedule` (wekelijks), `workflow_dispatch` | nee |

Niet per workflow nagelezen: `build-once.yml`, `mutation-testing.yml`, `performance.yml`, `strix-scan.yml`, `periodic-maintenance.yml`, `publish-*`, `promote.yml`, `release-cut.yml`. Geen daarvan staat in de verplichte checks, en `ci-required` verwijst er niet naar.

### Hoe `mise run pr:merge` zich gedraagt

`mise-tasks/pr/merge` pollt elke 30 seconden. Bij `mergeStateStatus == CLEAN` en minstens één geregistreerde check roept hij `gh pr merge <nr> --squash` aan en meldt "gemerged". Bij `DIRTY` of `BEHIND` stopt hij met een foutmelding. Beide gedragingen botsen met de opties hieronder (zie per optie).

## Wat GitHub zegt (bronnen)

### Merge queue

- **Beschikbaarheid:** "Pull request merge queues are available in any public repository owned by an organization, or in private repositories owned by organizations using GitHub Enterprise Cloud" (broncode van Q, `gated-features/merge-queue.md`). Deze repo is publiek en van een organisatie. Een apart abonnement is dus niet nodig. (Dat de pagina zelf deze zin in de gerenderde versie niet toonde, is een beperking van mijn ophaalmethode, niet van de bron.)
- **Aanzetten:** een repo-admin zet "Require merge queue" aan in de branch protection van de basisbranch (Q). Branch protection met een wildcard in het branchpatroon ondersteunt dat niet (Q). Het bestaande `release/*.x` staat in een ruleset, niet in een klassieke regel; of dat dezelfde beperking heeft, staat niet in de pagina. Houd de queue daarom voorlopig tot `main` beperkt.
- **Instellingen (Q):** merge method (merge, rebase of squash); build concurrency 1 tot 100 (maximaal aantal gelijktijdige `merge_group`-events, "throttling the total amount of concurrent CI builds"); "Only merge non-failing pull requests"; status check timeout; merge limits (maximum en minimum 1 tot 100, plus wachttijd voor het minimum). Merge limits combineren geen builds, ze bepalen alleen hoeveel groepen tegelijk naar de basisbranch gaan (Q). De pagina noemt geen standaardwaarden of grenzen voor de timeout.
- **Werking (Q):** elke toegevoegde PR krijgt een tijdelijke branch met het voorvoegsel `main/pr-N`, die de laatste `main`, de PR's ervoor in de queue en deze PR bevat. De queue merget zodra de verplichte checks op die tijdelijke branch slagen, in volgorde (first in, first out). Faalt een PR, dan verwijdert de queue hem en bouwt de tijdelijke branches van de PR's erachter opnieuw (Q, sectie "Failing CI"). Een PR wordt ook verwijderd bij een conflict, een time-out of een niet op te lossen beveiligingsfout (Q en M).
- **Zelfde doel als strict:** de queue geeft "the same benefits as the Require branches to be up to date before merging branch protection", maar "does not require a pull request author to update their pull request branch" (Q, `merge-queue-overview.md`; P zegt hetzelfde).
- **Voorrang geven kost herbouw:** een PR "naar de top" zetten herbouwt alle lopende groepen (Q). Niet als gewoonte gebruiken.
- **Toevoegen (M):** een PR moet eerst alle verplichte controles voor toevoegen halen. Dan voegt een gebruiker met schrijfrechten hem toe ("Merge when ready"). Is dat nog niet mogelijk, dan zet GitHub auto-merge aan en voegt hem toe zodra het kan, "even if Allow auto-merge is disabled for the repository" (M; A zegt hetzelfde). De bestaande instelling "auto-merge uit" blokkeert de queue dus niet.
- **CLI (M, C):** `gh pr merge` voegt de PR bij een queue-branch toe als de checks slagen en zet anders auto-merge aan (M). De broncode zegt: bij een branch die een queue eist, is geen merge-strategie nodig, en `--admin` omzeilt de queue (C). De CLI kan niemand uit de queue halen of de queue tonen (M).
- **Beheerders-omzeiling (M):** een admin kan met "Merge without waiting for requirements to be met (bypass branch protections)" direct mergen, als de instellingen dat toestaan. Zolang `enforce_admins` uit staat, blijft dat gat bij elke optie bestaan.

### merge_group-event

- Het event heeft één activiteitstype, `checks_requested`; `GITHUB_SHA` en `GITHUB_REF` verwijzen naar de merge group (E).
- Een workflow die een verplichte check rapporteert, "must" ook `merge_group` als trigger krijgen: "Otherwise, the required status check isn't reported and the merge fails". Het event staat los van `pull_request` en `push` (Q, E).
- `branches` en `branches-ignore` kun je op `merge_group` zetten (E).
- Over `paths`, `concurrency` of verplichte workflows op organisatieniveau in combinatie met `merge_group` zeggen de pagina's niets. Dat is dus **niet** uit de bron te halen en moet in een proef worden vastgesteld.
- `dorny/paths-filter` ondersteunt `merge_group`: "The `base` and `ref` input parameters default to commit hashes from the event" (F). Welke basiscommit dat precies is (de laatste `main` of de vorige entry in de queue) staat niet in die README; zie de open vragen.

### Strict ("Require branches to be up to date before merging")

- Aan: de branch moet bij de basisbranch up-to-date zijn voor het mergen; "More builds may be required, as you'll need to bring the head branch up to date" (P). Uit (de huidige stand): minder builds, maar "Status checks may fail after you merge your branch if there are incompatible changes with the base branch" (P). Dat is precies wat bij #744 en #745 gebeurde.

## Wat merge_group vraagt van deze workflows

Dit is een inventaris op basis van de huidige `ci.yml` en `_validate-build.yml`, niet getest.

1. **Trigger toevoegen** in `ci.yml`: `merge_group` met `types: [checks_requested]` en `branches: [main]`. Zonder dat meldt `ci-required` zich nooit en geen enkele PR komt door de queue (Q, E).
2. **`concurrency` aanpassen.** De groep is <span v-pre>`ci-${{ github.workflow }}-${{ github.ref }}`</span> met `cancel-in-progress: true`. Bij een merge group is `github.ref` de ref van de merge group (E); elke entry heeft dus een eigen groep. Of de queue bij herbouwen dezelfde ref hergebruikt en een lopende run dan annuleert, staat niet in de documentatie. Een geannuleerde run telt als falen en haalt de entry uit de queue. Voorstel (te toetsen): <span v-pre>`cancel-in-progress: ${{ github.event_name == 'pull_request' }}`</span>, zodat een queue-run nooit door een nieuwe wordt geannuleerd.
3. **Jobs die alleen op een PR zin hebben, moeten op `merge_group` overslaan.** In `merge_group` is `github.event.pull_request` leeg:
   - `chart-docs-touched` leest het label `docs-not-needed` via `gh pr view "${PR_NUMBER}"`. Met een lege `PR_NUMBER` faalt die stap, en omdat de job in de `needs` van `ci-required` zit, faalt dan `ci-required`: de queue-entry wordt verwijderd. Dit gebeurt alleen als het `helm`-filter aanslaat, dus het zou pas bij een chartwijziging in de queue opduiken. Dat is de gevaarlijkste vondst. Voeg `github.event_name == 'pull_request'` aan de `if` toe.
   - `fast-track-label` en `helm-manifest-diff` en `module-layers-comment` schrijven op een PR (label of comment). Op `merge_group` hebben ze geen PR. `fast-track-label` heeft `if: always()` en zit niet in `ci-required`; hij zou rood worden zonder de queue te blokkeren, maar dat is ruis. Zet ook hier een `pull_request`-voorwaarde op.
   - `copyright-headers` heeft die voorwaarde al (`github.event_name == 'pull_request'`) en wordt op `merge_group` overgeslagen. Dat telt als groen. Of dat gewenst is, is een bewuste keuze: de controle draait al op de PR zelf.
   - In `_validate-build.yml` staat `SONAR` aan op `github.event.pull_request.head.repo.full_name == github.repository`; op `merge_group` is dat leeg, dus de SonarCloud-stap blijft uit. De Sonar-poort (`sonarqube-quality-gate-action`) hangt aan `steps.sonar.outcome == 'success'` (`_validate-build.yml`) en slaat dus mee over. De SonarCloud-controle telt op `merge_group` daardoor stil als groen; dat valt onder "alles buiten `ci-required`".
4. **Paths-filter (`changes`).** `dorny/paths-filter` ondersteunt `merge_group` (F). Gevolg voor de dekking: staat de PR met `backend/**` voor jouw PR in de queue en raakt jouw PR alleen de docs, dan kan het filter op `backend` uit staan, terwijl de combinatie juist backend raakt. Dat is hetzelfde gat in het klein als bij #744 en #745, alleen nu bij de combinatie van twee PR's. Opties: (i) filteren op het verschil tegen `main` via de `base`-input, zodat de groep alle wijzigingen van de PR's ervoor meetelt (voorstel, te toetsen), (ii) in `merge_group` alle filters op waar zetten (volle CI, +15,7 minuten voor elke entry).
5. **Niet verplichte workflows** (`secret-scan`, `sonarcloud`) draaien niet op `merge_group`. Dat is goed zolang ze niet verplicht zijn; ze dekken de combinatie dan ook niet af. Wordt er een verplicht, dan krijgt die ook de trigger nodig. De stackjobs `keycloak`, `keycloak-stack` en `e2e-tenants` zijn wel verplicht; ze gebruiken de images uit artefacten van `helm-image-*-build` en geen PR-context (nagelezen in `ci.yml` en de `_smoke-stack.yml`, `_stage-*.yml` en `_image-build.yml` waar ze naar verwijzen), maar ze zijn nog niet op `merge_group` gedraaid.
6. **Branch `release/*.x`** blijft buiten beschouwing: de ruleset daarvoor draait zonder queue. Let op: `ci.yml` draait alleen op `main`, terwijl die ruleset `ci-required` op `release/*.x` eist; die check kan daar dus niet groen worden. Dat is een bestaand punt, buiten dit ticket.
7. **De naam van de verplichte check blijft `ci-required`.** De branch-protectionregel hoeft dus niet te veranderen, behalve het aanzetten van "Require merge queue".

## Gemeten doorlooptijd

Gemeten op 2026-12-03 met `gh run list` en `gh api repos/.../actions/runs/<id>/jobs` (alleen lezen). Tijden in minuten.

**Wat ik gemeten heb:**

- Per workflow: de laatste 300 runs van `ci.yml`, `secret-scan.yml` en `sonarcloud.yml` (CI 2026-11-11 tot 2026-12-03), 104 van `build-once.yml` en 46 van `smoke.yml`. De duur is `updatedAt - startedAt` van een afgeronde run.
- Per job in `ci.yml`: de 60 meest recente geslaagde `pull_request`-runs. Voor de muurkloktijd per run: eerste jobstart tot laatste jobeinde. De wachttijd voor een runner staat daar niet in.
- Daarbij gesplitst naar wat de PR raakte: 21 runs met backend (35%), 13 met alleen frontend, 26 zonder een van beide.

**Per workflow (alle afgeronde runs, event/uitkomst):**

| Workflow | Event en uitkomst | n | Mediaan | p90 |
|---|---|---|---|---|
| CI | `pull_request`, geslaagd | 251 | 2,1 | 15,3 |
| CI | `pull_request`, gefaald | 33 | 4,2 | 12,1 |
| CI | `pull_request`, geannuleerd (nieuwe push) | 15 | 7,0 | 9,2 |
| SonarCloud | `pull_request`, geslaagd | 182 | 0,3 | 11,3 |
| Secret scan | `pull_request`, geslaagd | 191 | 0,5 | 0,6 |
| Smoke | `pull_request`, geslaagd | 31 | 4,1 | 4,6 |
| Build once | `pull_request`, geslaagd | 19 | 17,9 | 29,7 |
| Build once | `push` (main), geslaagd | 45 | 19,7 | 35,2 |

De bimodale verdeling van CI (mediaan 2,1 tegenover p90 15,3) komt doordat docs-, helm- en script-PR's snel zijn en backend-PR's niet.

**CI per soort PR (muurklok, 60 geslaagde PR-runs):**

| PR raakt | n | Mediaan | p90 |
|---|---|---|---|
| backend (`validate / build-be`) | 21 | 15,7 | 18,4 |
| alleen frontend (`validate / build-fe`) | 13 | 2,1 | 2,7 |
| geen van beide (docs, helm, scripts, workflows) | 26 | 1,0 | 2,1 |

### Nieuwe meting na #758 en de stackjobs

Gemeten op 2026-12-03 op de vier recente geslaagde `pull_request`-runs van `ci.yml` waarin ook de stackjobs draaiden (n = 4, dus een indicatie, geen verdeling):

| | Duur |
|---|---|
| CI muurklok per run | 7,1 tot 10,0 minuten |
| `validate / build-be` | 380 tot 559 s (6,3 tot 9,3 minuten) |
| `validate / build-be-integratie` | 253 tot 313 s |
| `keycloak-stack / smoke` | 145 tot 162 s |
| `e2e-tenants / smoke` | 241 tot 275 s |
| `keycloak` | 203 tot 268 s |

De backendbuild is dus niet meer 15,7 minuten, maar ongeveer 6 tot 9 minuten, met de stackjobs daarna in een run van 7 tot 10 minuten. De rekenvoorbeelden hieronder (15,7 / 31,4 / 47,1 minuten) schalen evenredig: bij ongeveer 10 minuten per run zijn drie gelijktijdige backend-PR's bij strict klaar na ongeveer 10, 20 en 30 minuten, bij een queue na ongeveer 10. De verhouding (lineair bij strict, parallel bij een queue) blijft gelijk. Voorstel voor de timeout (40 minuten) is daarmee ruim; de waarde wordt na de proef bepaald. Niet gemeten: runs met alleen frontend of docs na de samenvoeging, en de wachttijd op runners.

**Langste kritieke pad (vóór #758):** `validate / build-be`: mediaan 15,2, p90 18,0 (alleen die job, 21 runs). Daarna `helm-chart-install` (mediaan 1,5, p90 1,9) en `validate / build-fe` (mediaan 1,8). Alle andere jobs in `ci-required` zijn onder een minuut.

**PR-aantallen.** De laatste 200 gemergde PR's lopen van 2026-11-08 tot 2026-12-02 (19 dagen met merges): mediaan 9 PR's per dag met merges, piek 34 op 2026-12-02. (Het gaat om alle gemergde PR's, ook die van bots; het aandeel dat ook backend raakt is niet gemeten per gemergde PR, maar volgt hierboven uit CI-runs: ongeveer 35%.)

**Wat ik niet heb gemeten (onbekend is niet nul):**

- De wachttijd op een runner en de beschikbare gelijktijdigheid. De muurkloktijd hierboven begint bij de eerste jobstart. Het limiet aan gelijktijdige jobs bij een organisatie op het gratis plan is niet nagelezen.
- Runs op `main` van `ci.yml` (die workflow draait niet op `push`). Voor `main` is alleen `build-once.yml` en `sonarcloud.yml` gemeten, en die zijn niet verplicht.
- De tijd die een PR in review of in "wachten tot een mens op merge drukt" doorbrengt. De mediane levensduur van de laatste 200 PR's is volgens `createdAt` tot `mergedAt` 0,3 uur, maar dat is vertekend door PR's van agents en bots en zegt niets over mensen.
- Of runs worden herhaald door flaky tests: de gefaalde CI-runs (33 van 299 afgeronde) zijn niet op oorzaak uitgesplitst.
- Het effect van `merge_group` op de huidige jobs: er is nog geen enkele queue-run om te meten.

## Vergelijking van de opties

Rekenwaarden: backend-PR 15,7 minuten (p90 18,4), overige PR's 1 tot 2 minuten (mediaan 1,0 tot 2,1), 35% van de PR's raakt backend, 9 PR's per dag gemiddeld en 34 op een piekdag. De rekenvoorbeelden zijn schattingen op die metingen, geen meting van de opties zelf.

### (a) Niets doen

- **Kosten:** geen. De doorlooptijd per PR blijft de eigen CI-tijd (mediaan 2,1, backend 15,7).
- **Restrisico bij het #744/#745-scenario:** volledig. De twee PR's werden binnen 23 seconden na elkaar gemerged; geen enkele controle kon ze samen zien. Elk paar PR's dat tegelijk groen is en samen iets breekt, komt op `main`. Pas de volgende run (of het volgende mens) merkt het.

### (b) "Branch moet up-to-date zijn" (strict)

- **Instellen:** een vinkje in de branch protection, geen codewijziging (P). De queue-workflowwijzigingen hoeven niet.
- **Kosten in doorlooptijd:** elke merge maakt alle wachtende PR's `BEHIND` (P). Elke PR moet worden bijgewerkt en daarna de volle verplichte CI opnieuw doorlopen, en dat gebeurt per PR na elkaar. Rekenvoorbeeld op de gemeten waarden:
  - Drie backend-PR's zijn tegelijk klaar: de eerste is na 15,7 minuten gemerged, de tweede na 31,4, de derde na 47,1 (p90: 18,4, 36,8 en 55,2). Zonder strict zijn alle drie na 15,7 minuten gemerged.
  - Een piekdag als 2026-12-02 (34 PR's, ruim 35% daarvan backend, dus ongeveer 12): als ze in één stroom klaarstaan, is de laatste backend-PR na 12 × 15,7 = 188 minuten (ruim 3 uur) gemerged, zonder de handmatige stappen mee te tellen.
  - Voor een PR die alleen docs raakt (1 tot 2 minuten) is de herstart ook goedkoop, maar hij staat net zo goed in dezelfde rij van "bijwerken, wachten, mergen".
- **Werkwijze:** `mise run pr:merge` stopt nu bij `BEHIND`. Het script moet dus `gh pr update-branch` kunnen aanroepen en opnieuw wachten; anders moet de auteur dat met de hand doen. Elke update trekt een nieuwe volle CI-run, dus extra runnerminuten voor elke PR die moet wachten.
- **Restrisico bij #744/#745:** dat specifieke scenario is dicht: de tweede PR is na de merge van de eerste `BEHIND`, moet bijgewerkt en opnieuw getest worden, en `TenantFileParityTest` had dan gefaald vóór de merge. Rest: (i) beheerders omzeilen de regel (`enforce_admins` uit), (ii) alles wat niet in `ci-required` zit, (iii) de tijd tussen groene check en merge-klik (klein, want de PR is `CLEAN`), (iv) het patroon met path-gated jobs: een PR die geen scripts raakt, test de scripts niet, ook nadat hij is bijgewerkt.

### (c) Merge queue

- **Instellen en bouwen:** "Require merge queue" in de branch protection van `main` (Q) plus de workflowwijzigingen uit "Wat merge_group vraagt van deze workflows". `ci-required` blijft de verplichte check.
- **Kosten in doorlooptijd (per PR):** nadat de PR zelf groen is, draait de verplichte CI nog één keer op de merge group. Dat is +15,7 minuten voor een backend-PR (p90 +18,4) en +1 tot 2 minuten voor de overige PR's, en +een volle CI-run in runnerminuten voor elke PR. Het verschil met (b): die extra tijd staat niet in serie met andere PR's. Bij voldoende build concurrency bouwen de groepen parallel en cumulatief (de tweede groep bevat de eerste, Q) en mergen ze in volgorde.
  - Drie backend-PR's tegelijk klaar: alle drie zijn na ongeveer 15,7 minuten na het toevoegen gemerged (bij build concurrency 3 of hoger), tegen 15,7, 31,4 en 47,1 bij (b).
  - Piekdag 2026-12-02: de doorstroming wordt niet door één rij gebonden, maar door de runnercapaciteit en door de build concurrency. Het aantal gelijktijdige jobs op een organisatie op het gratis plan is niet nagelezen; dat bepaalt of een hoge build concurrency in de praktijk lukt. Per gemergde PR komt een run bij: bij 9 PR's per dag met 35% backend is dat ongeveer 9 × 0,35 × 15,7 = 49 extra runnerminuten per dag (alleen backend, schatting).
  - Faalt een groep, dan bouwt de queue de PR's erachter opnieuw (Q): de vertraging is dan nog eens één CI-tijd voor die PR's.
- **Werkwijze:** `mise run pr:merge` roept na `CLEAN` `gh pr merge <nr> --squash` aan en meldt "gemerged". Met een queue is dat een toevoeging aan de queue, geen merge (M, C). Het script moet daarna blijven pollen tot `state == MERGED` en melden als de PR uit de queue is gehaald. Of `--squash` is toegestaan op een queue-branch (de CLI zegt dat er geen strategie nodig is, C) is niet getest; de merge method staat dan op de queue ingesteld (squash, zoals nu). BEHIND-stop uit het script verdwijnt (bij `strict: false` is een PR nooit `BEHIND`).
- **Restrisico bij #744/#745:** het scenario is dicht: de tweede PR wordt getest op `main` plus de eerste (Q), en `TenantFileParityTest` zou falen vóór de merge. Rest: (i) beheerders omzeilen (`enforce_admins` uit, bypass-optie in de UI, `--admin`), (ii) alles buiten `ci-required`, (iii) het paths-filter in `merge_group`: raakt een PR alleen docs en de PR ervoor `backend/**`, dan kan de combinatie ongetest blijven tenzij het filter tegen `main` meet of alles aanstaat (zie punt 4 hierboven), (iv) de nieuwe faalmogelijkheid dat een foute `merge_group`-configuratie (bijvoorbeeld `chart-docs-touched`) de queue vastzet; die valt bij een proef met één wegwerp-PR te vangen.

### Vergelijking in één blik

| | (a) niets | (b) strict | (c) merge queue |
|---|---|---|---|
| Dekt #744/#745 | nee | ja | ja |
| Aanpassing repo | geen | 1 vinkje | queue aanzetten plus `ci.yml`-wijzigingen |
| Extra wachttijd per PR | 0 | 1 volle CI per merge die eraan voorafgaat, in serie | +1 CI-tijd (15,7 backend, 1 tot 2 overig), parallel |
| Drie backend-PR's tegelijk | 15,7 | 47,1 | ongeveer 15,7 (+15,7 per PR zelf voor de groep) |
| `pr:merge` | ongewijzigd | moet `update-branch` doen | moet op `MERGED` pollen |
| Extra runnerminuten | 0 | ja, bij elke herstart | ja, een CI-run per PR |
| Restrisico | hoog | admin-bypass, niet-verplichte checks, filter | idem, plus filter in `merge_group` |

## Aanbeveling

*(Dit is een aanbeveling van het onderzoek; het besluit en de instelling zijn aan de beheerders.)*

1. **Kies merge queue (c) voor `main`, in twee stappen.**
   - **Stap 1: de workflows voorbereiden** zonder de instelling aan te raken. Voeg `merge_group` toe aan `ci.yml`, zet `cancel-in-progress` alleen aan voor `pull_request`, laat `chart-docs-touched` en `fast-track-label` op `merge_group` overslaan (`helm-manifest-diff` en `module-layers-comment` slaan daar al over, omdat hun voorwaarde `github.event.pull_request.head.repo.full_name == github.repository` op `merge_group` onwaar is), laat `ci-required` falen als `changes` niet slaagt, en zet het paths-filter in `merge_group` tegen `main` (zodat de combinatie meetelt). Dit is veilig voor de huidige PR-flow en kan als gewone PR mee.
   - **Stap 2: de beheerders zetten "Require merge queue" aan** met merge method squash, "Only merge non-failing pull requests" aan, build concurrency 3 (te verhogen als de runnercapaciteit het toestaat), minimum 1 en maximum 5 PR's per groep, en een status check timeout van minstens 40 minuten (ruim twee keer het p90 van de backendbuild; de waarde is een voorstel). Pas `mise run pr:merge` aan op het pollen tot `MERGED`.
2. **Waarom (c) en niet (b):** in beide opties is het #744/#745-scenario dicht, maar (b) serialiseert. Bij een mediaan van 9 PR's per dag, pieken van 34 en een backendbuild van ongeveer 16 minuten wordt de wachttijd bij (b) lineair in het aantal PR's die tegelijk klaar zijn; bij (c) niet. Daarbij komt dat PR's in deze repo vaak in parallelle sessies ontstaan (#744 en #745 binnen één minuut aangemaakt), precies het patroon waarin (b) leidt tot een rij herstarts.
3. **Wat (c) niet oplost, en daarom apart vastleggen:** de beheerder-bypass (`enforce_admins` uit) en alles wat niet in `ci-required` zit. Ook als de queue aanstaat, beschermt hij alleen tegen wat `ci-required` kan zien.
4. **Vastleggen als ADR** zodra de beheerders kiezen: dit besluit is moeilijk terug te draaien (het verandert hoe iedereen mergt, inclusief `pr:merge` en agents), niet vanzelfsprekend zonder context en het gevolg van een echte afweging (wachttijd tegen dekking). Het past in de criteria uit `site/development/adr/index.md`. Schrijf het via `domain-modeling`.
5. **Tijdelijke tussenstap (alleen als de beheerders dat willen en stap 1 nog niet is gemerged):** zet strict aan en accepteer de wachttijd, of leg vast dat PR's die elkaars bestanden raken (tenantbestanden, parser, demodata) niet tegelijk worden gemerged. Dat is geen oplossing, alleen overbrugging.

## Open vragen voor de beheerders

1. **Wil je merge queue op `main`** en akkoord met de bijkomende wachttijd (+15,7 minuten op een backend-PR, +1 tot 2 minuten overig) en een CI-run extra per PR?
2. **Wat is het limiet aan gelijktijdige jobs** voor de organisatie op het gratis plan, en hoeveel gelijktijdige builds mogen er lopen? Dit bepaalt de build concurrency; niet nagelezen.
3. **Mag `enforce_admins` aan** (of blijft de omzeiling bewust bestaan, bijvoorbeeld voor hotfixes)? Zonder dat blijft de bypass bij elke optie bestaan.
4. **Mag `ci-required` breder** (bijvoorbeeld een geslaagde `build-once`; de stackjobs zitten er inmiddels al in)? Wat niet verplicht is, dekt de combinatie niet.
5. **Moet de queue ook voor `release/*.x`?** Die staan in een ruleset met een wildcard; of daar een queue op kan, is uit de bron niet vast te stellen (Q beperkt dit voor klassieke regels met een wildcard).
6. **Moet een queue-groep alle jobs draaien (zonder paths-filter), of volstaat het filter tegen `main`?** Volledig geeft de meeste dekking (alle PR's wachten dan ook rond 15,7 minuten), filter tegen `main` is goedkoper.
7. **Mag er een wegwerp-PR met een bewust brekende combinatie** als proef, met een kopie van #744/#745, om `merge_group`, `concurrency` en `paths-filter` te toetsen voordat de instelling blijft staan?
8. **Moeten de reviews op `main` (nu `null`) verplicht worden?** CONTRIBUTING.md zegt dat een maintainer reviewt, maar de branch protection dwingt dat nu niet af. Buiten de scope van dit ticket, maar relevant voor de queue.

## Wat niet is geverifieerd

- Het gedrag van `concurrency` met `cancel-in-progress` en van `paths-filter` op `merge_group` in deze repo (geen enkele queue-run bestaat; de documentatie zegt er niets over, E, Q).
- Welke basiscommit `dorny/paths-filter` gebruikt in `merge_group` (README zegt alleen "commit hashes from the event", F; volgens de broncode is dat `merge_group.base_sha..head_sha`, en of `base_sha` de tip van `main` of de vorige queue-entry is, is niet vastgesteld). Daarom meet `ci.yml` in een groep tegen `main`.
- De naam van de tijdelijke queue-branch: de tekst noemt `main/pr-N`, maar de werkelijke ref is waarschijnlijk `gh-readonly-queue/main/pr-N-<sha>`. Niet gecontroleerd; geen invloed op de werking.
- Of `gh pr merge --squash` op een queue-branch werkt of een fout geeft (de CLI-broncode zegt dat geen strategie nodig is, C; niet uitgeprobeerd, want dat zou de PR echt mergen).
- Of een queue op `release/*.x` (ruleset met wildcard) kan (Q noemt de beperking voor klassieke regels).
- De bypass-lijst van de ruleset en de limieten van het gratis plan op gelijktijdige jobs.
- De tijd die runners wachten voordat een job start, en de doorlooptijd van `ci.yml` op `main` (draait niet op `push`).
- Of een geslaagde `merge_group`-run elke verplichte job in `ci-required` evenveel dekt als de PR-run: de job-voor-job-inventaris hierboven is gelezen, niet uitgevoerd.
