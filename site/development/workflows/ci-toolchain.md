# CI-toolchain: tools, cache en ratelimits

Hoe de CI aan zijn tools komt, en welke afspraken voorkomen dat een job struikelt over een download in
plaats van over de code.

## Het probleem dat deze opzet oplost

Tot [#703](https://github.com/pinkroccade/nl-portal/issues/703) stonden alle tools in de globale
`[tools]` van `mise.toml`. Elke job die `mise run` of `mise exec` draaide, resolvete daardoor de hele
set — ook de tools die die job niet gebruikt. De downloads gingen bovendien ongeauthenticeerd naar
github.com, want het token van `mise-action` gold alleen binnen die ene stap. Op gedeelde runner-IP's
leverde dat ratelimits op, en een foutpagina in plaats van een tarball leest mise als een checksum- of
handtekeningfout. Gevolg: een job die alleen node nodig had, viel om op `helm-docs`.

## De afspraken

**1. Een tool hoort bij een taak, niet bij de repo.** In `mise.toml` staan onder `[tools]` alleen `pnpm`
en `java`: wat vrijwel elke taak nodig heeft. De rest declareert de taak die hem gebruikt:

```toml
[vars]
gitleaks = "8.30.1"

[tasks."security:secrets-scan"]
tools = { gitleaks = "{{vars.gitleaks}}" }
run = "gitleaks detect ..."
```

Een bestandstaak onder `mise-tasks/` doet hetzelfde in zijn kop:

```bash
#MISE tools={ helm = "{{vars.helm}}", kubeconform = "{{vars.kubeconform}}" }
```

De versie staat één keer in `[vars]`, zodat hij niet uiteenloopt tussen taken die dezelfde tool
gebruiken. Voeg je een tool toe, zet hem dan in `[vars]` en op de taak — niet in `[tools]`.

De prijs is bewust betaald: een tool toevoegen of verplaatsen raakt nu `[vars]` én elke taak die hem
gebruikt (`tools = { k6 = … }` staat zeven keer, `grype` vier keer). Dat is meer plaatsen dan één
globale lijst, maar het is wat de blast radius van een kapotte upstream-release tot één domein beperkt.

**2. Een CI-stap roept een taak aan, geen binary.** `run: gitleaks detect ...` werkt alleen als die tool
globaal geïnstalleerd staat, en dwingt dus precies af wat we kwijt wilden. Elke stap draait
`mise run <taak>`; bestaat er geen taak, maak er een.

**3. Elke workflow zet mise op via `.github/actions/setup-mise`.** Die composite-action wikkelt
`jdx/mise-action` met de instellingen die ertoe doen:

| Instelling | Waarom |
|---|---|
| `persist_github_token: true` | Zonder dit geldt het token alleen in de mise-stap zelf, en halen latere `mise run`-stappen hun tools anoniem op. Dit is de ratelimit-oorzaak. |
| `cache_save_post: true` | Taken installeren hun eigen tools, dus pas na afloop van de job staat vast wat nodig was. Zonder dit bewaart de cache alleen wat `install_args` installeerde. |
| `cache_*_retry_budget: 60s` | GitHub beantwoordt cachverkeer onder druk met een 429; wachten is goedkoper dan opnieuw downloaden. |

Geef `install: false` mee als de job alleen taken draait en vooraf geen tool nodig heeft, en
`install_args: "java"` of `"pnpm"` als hij die wel direct gebruikt (Gradle, pnpm). `cache: false` hoort
bij workflows die publiceren of ondertekenen.

**4. `mise.lock` legt álle tools vast en een taakaanroep raakt hem niet aan.** `lockfile = true` pint
download-URL en checksum per platform; `locked = true` (beide in `[settings]` van `mise.toml`) zorgt dat
mise de lock nooit zelf aanvult. De lock dekt `[tools]` én elke tool die een taak declareert, voor
`linux-x64`, `macos-arm64` en `windows-x64`:

```shell
mise lock -p linux-x64,windows-x64,macos-arm64
```

Draai dit na elke versiebump in `[tools]` of `[vars]`, en na elke nieuwe tool op een taak, en commit
`mise.lock`. `mise run mise:lock-check` (CI, job `mise-shell-consistent`) faalt als de lock niet meer
klopt; staat alles erin, dan is die controle een lokale vergelijking zonder netwerk.

Waarom beide instellingen? Zonder `locked = true` vult mise de lock bij **elke** aanroep aan met elke
tool die in een taak staat, voor alle platformen in de lock. Een job die `mise run frontend:build`
draaide downloadde dan Windows- en macOS-artefacten van syft, grype en zizmor, puur voor provenance-
verificatie; een HTTP 500 op `syft_…_windows_amd64.zip` legde zo de frontendjob plat (PR #717, #718).
Mét `locked = true` haalt een taak alleen de tools op die ze zelf declareert, alleen voor het eigen
platform. Staat een gedeclareerde tool niet (of in een andere versie) in de lock, dan faalt alleen
die taak, met `No lockfile URL found … Run mise lock`.

Gevolg: een platform buiten de drie hierboven (bijvoorbeeld `linux-arm64`) heeft geen lock-regels en
faalt in `locked`-modus. Voeg het toe aan het `-p`-lijstje en aan `mise:lock-check` als het nodig is.

Een taakaanroep in CI krijgt geen eigen retry-lus: `setup-mise` herhaalt `mise install` omdat daar
alleen de installatie gebeurt, maar een taak opnieuw draaien herhaalt ook zijn werk (build, scan, push).
Dankzij `locked` downloadt een taak nog maar één artefact, voor één platform; een storing daar raakt
alleen de job die die tool gebruikt, en een herstart van die job lost hem op.

**5. Netwerkfouten worden opnieuw geprobeerd, niet rood.** `backend/gradle.properties` zet de
retry- en timeout-instellingen van Gradle's dependency-resolutie; `frontend/.npmrc` doet hetzelfde voor
pnpm. De pnpm-store wordt gecachet via `.github/actions/cache-pnpm-store`, direct na de mise-stap en
vóór `pnpm install`.

## Verouderde action-runtimes

`mise run workflows:lint` draait naast actionlint en zizmor ook `scripts/check-actions-runtime.mjs`. Die haalt van elke
gepinde action (workflows én composite-actions onder `.github/actions`) de `action.yml` op via de GitHub-API en faalt
op `using: node20` of ouder, zodat een runtime-deprecation in CI opvalt vóór GitHub de runtime uitzet. Het token komt uit
`GITHUB_TOKEN`/`GH_TOKEN` of `gh auth token`; een netwerk- of API-fout laat de taak falen, nooit stil slagen.

## Als een job toch op een download valt

1. Lees de log: staat er een checksum- of cosign-fout, dan is de download beschadigd (meestal een
   foutpagina). Controleer of de stap via `setup-mise` draait en of een latere stap het token heeft.
2. Staat er `no checksum entry found` of een stabiele mismatch, dan is de upstream-release vervangen.
   Dat is geen ratelimit: bump de versie in `[vars]` en draai `mise lock -p linux-x64,windows-x64,macos-arm64` (punt 4).
3. Raakt het alleen één domein (helm, security, perf), dan doet de scoping zijn werk — de rest van CI
   blijft groen en je kunt de bump rustig doen.
4. Staat er `Plugin [id: ...] was not found ... could not resolve plugin artifact`, dan haalt Gradle een
   plugin-marker bij de Plugin Portal en antwoordt die met een 303 naar Maven Central, dat gedeelde
   runner-IP's afknijpt (#1413). Zet zo'n marker dan in `pluginManagement` in `backend/settings.gradle.kts` op de
   mirror (uitzondering in de `excludeModuleByRegex`), mits de mirror dezelfde bytes levert als in
   `verification-metadata.xml`. Controleer dat met `curl` en `sha256sum` op de `.pom`. Een herstart
   (`gh run rerun --failed`) lost een enkele keer op, maar is geen oplossing.

## Welk image test de kind-installatie?

De CI-job `helm-chart-install` (`mise run helm:kind-install`) draait alleen op een PR die `helm/` of de
bijbehorende taken raakt, en test het image uit dezelfde run
([#647](https://github.com/pinkroccade/nl-portal/issues/647), ADR 0019): niet de `appVersion`, de laatst
uitgebrachte release. Per stack (backend en frontend apart) geldt:

| Situatie | Image dat op kind draait |
|---|---|
| De PR raakt `backend/` (of `frontend/`) | Het image van die PR: `helm-image-*` bouwt het uit de PR met dezelfde `_stage-*`- en `_image-build.yml`-workflows als build-once (zonder tests, zonder push) en de installatie laadt het als archief van één platform met `kind load image-archive` (`pullPolicy: Never`). |
| De PR raakt die stack niet, zoals een chart-only PR | Er is geen nieuw image. De installatie gebruikt de tag `<versie>-<sha>` van de laatste groene `build-once`-run op `main` (uit het artefact `build-digests`), na controle dat de tag nog naar de gebouwde digest wijst. Dat is het image waar de chart bij een merge mee samenkomt. |
| Er is nog geen groene `build-once`-run op `main` (alleen rond de invoering) | De job waarschuwt (`::warning::`) en laat de chart de `appVersion` nemen. |

Dezelfde `helm-image-*-build`-jobs leveren ook de images voor de job `keycloak-stack` (de smoke-stack met BFF-login en GraphQL, `_smoke-stack.yml` met
`prebuilt: true`; #524). Die draait bij een wijziging onder `keycloak/` of `docker-compose/` en dwingt daarvoor de bouw af van beide images, ook zonder
chartwijziging. De job `e2e-tenants` (de Playwright-suite, zie [E2E-suite](./e2e-tenants.md)) hergebruikt dezelfde images en dezelfde workflow met `e2e: true`;
hij draait ook bij een backendwijziging en, in de merge queue, bij een frontendwijziging (uitvoer `e2e` van de job `changes`), en dwingt dan ook de bouw van beide images af.
Keycloak wordt in die jobs opgehaald als het standaard upstream-image op vaste versie en digest (`smoke:images`); er is geen eigen image om te bouwen of te toetsen.
De job `keycloak` (realm-baseline, integratietest, scan) draait bij elke wijziging onder `keycloak/`. De filters `keycloak` en `stack` in `ci.yml`
bevatten ook wat die jobs draaien buiten `keycloak/`: `scripts/dev-setup.mjs` en `scripts/lib/{realm,clientsleutel,tenantbestand,brp-demo}.mjs` (realm en
tenants die de integratie-, login- en e2e-tests genereren) en de workflowbestanden zelf (`ci.yml`, `_smoke-stack.yml`, `_image-build.yml`).
Voeg je een script toe dat deze taken importeren, zet het dan ook in die filters.

**Keycloak in `build-once.yml`.** Er is geen Keycloak-keten meer: het standaard upstream-image (ADR 0034) wordt niet gebouwd, gepubliceerd of
ondertekend door deze workflow. De smoke-stack draait het op de vaste versie en digest uit `docker-compose/compose.yaml`; een kwetsbaarheid
daarin vangt de CI-job `keycloak` (ci.yml) en het periodieke onderhoud.

Een handmatige run van een gewijzigde workflow is `build-once.yml` met `workflow_dispatch` (`publish` standaard uit: alleen de poorten); het
De CI-job `keycloak` dekt het Keycloak-pad op de PR. `smoke.yml` bestaat niet meer: `_smoke-stack.yml` is een
herbruikbare workflow en wordt via `ci.yml` (PR) en `build-once.yml` (dispatch en main) gedraaid.

Op `main` draait `helm-chart-install` niet: `build-once` test het image daar met de smoke-poort op de
digest die daarna wordt gepubliceerd, en een chartwijziging is al op de PR getest tegen de laatste
`main`-build. De chart zet het image uitsluitend via `backend.image.tag|digest` en `frontend.image.tag|digest`;
de task doet dat via `--set`, dus zonder chart-release. Lokaal: zet `KIND_BACKEND_IMAGE` en
`KIND_FRONTEND_IMAGE` (`registry/repository:tag`, uit de lokale Docker of op te halen) om een eigen build te
testen; zonder die variabelen installeert de task de `appVersion`, wat niets bewijst over de huidige commit.

## Backend-integratietests in een eigen job

`validate` splitst de backend in twee parallelle jobs (#758), zodat de integratietests (`integrationTest`,
Docker Compose) niet meer achter de unit-tests en lint staan:

- `build-be`: `mise run backend:check-unit` (`./gradlew build -x integrationTest`: compileren, unit-tests, lint),
  daarna SonarCloud en de samenvatting van laagwijzigingen.
- `build-be-integratie`: `mise run backend:integration-test` (`./gradlew integrationTest --continue`). Dit is een
  extra runner per run; `ci-required` blijft de uitkomst van beide via `validate` bewaken.

SonarCloud heeft geen integratiedata nodig: `jacocoTestReport` leest alleen `build/jacoco/test.exec` (de
unit-tests), dus de dekkingspoort is hetzelfde als toen `build` ook `integrationTest` draaide. De build van
`build-once` (`_stage-be.yml`) draait nog het volledige `build`.

## Waar de backend-buildtijd heen gaat

`validate / build-be` en `validate / build-be-integratie` (`_validate-build.yml`) en de backendbuild van
`build-once` (`_stage-be.yml`) draaien Gradle met `--profile` en vatten daarna met
`mise run backend:meting` samen waar de tijd blijft: per Gradle-taak (uit het profielrapport) en per
testklasse (uit de JUnit-XML). De samenvatting staat op de jobsamenvatting; het artefact
`backend-buildmeting-unit` en `backend-buildmeting-integratie` (validate) of `backend-buildmeting`
(`_stage-be.yml`; 14 dagen) bevat het volledige profielrapport (HTML), `meting.md` en
`testklassen.csv`. De stap draait ook na een falende build en blokkeert niets.

Lokaal: `mise run backend:meet` draait `./gradlew build --profile` en toont dezelfde samenvatting; heb je al
een build gedraaid, dan volstaat `mise run backend:meting`. Let op: de duren van taken overlappen
(Gradle draait modules parallel), dus de som van de taken is geen wall-time. Lokaal meten op een machine met
meer cores geeft een andere verdeling dan de CI-runner (4 cores); vergelijk daarom voor/na op dezelfde plek.

## Login-limiet achter een echte ingress

De CI-job `ingress-limiet` (`mise run bff:ingress-limiet`, [#811](https://github.com/pinkroccade/nl-portal/issues/811)) toetst de herkomst-IP van de
login-limiet (`HerkomstIp`, `InlogStartLimiet`) achter een echte ingresscontroller op kind, in een matrix van twee varianten: ingress-nginx (standaard) en Istio met Gateway API (`INGRESS_VARIANT=istio`; `Gateway` met `gatewayClassName: istio` en een `HTTPRoute`, istiod via `istioctl install --set profile=minimal`). Hij draait bij een wijziging in `backend/bff-authentication`,
de tenancy-code van `backend/core` of de taak zelf. De taak zet een kind-cluster op met de gekozen controller en een echo-upstream, laat twee client-pods
(elk een eigen pod-IP) de ingress aanroepen en legt vast wat de upstream ziet: het verbindingsadres van de ingress en de `X-Forwarded-For` per client.
`IngressHerkomstTest` voert die waarnemingen door `HerkomstIp` en `InlogStartLimiet` met het ingress-IP als vertrouwde proxy (zoals `backend.trustedProxies`
dat zet) en bewijst dat twee clients twee herkomsten en twee tellers krijgen, dat dezelfde clients zonder vertrouwde proxy op het ingress-IP samenvallen,
en dat een door de client meegestuurde `X-Forwarded-For` niet telt. De taak legt per variant vast wat de ingress daarmee doet en laat anders falen. ingress-nginx overschrijft hem (dat is gedrag van de ingress zelf: `HerkomstIp` krijgt daar niets vervalsts te zien); Istio voegt het echte client-adres rechts toe (`203.0.113.99,10.244.0.9`), en `HerkomstIp` neemt het rechtste niet-vertrouwde adres. De Istio-variant laat `numTrustedProxies` op 0: staat er in productie een loadbalancer of proxy voor de gateway die zelf `X-Forwarded-For` toevoegt, dan hoort die waarde mee te tellen (gatewayTopology in meshConfig of de pod-annotatie `proxy.istio.io/config`), en blijft de verbinding via de loadbalancer buiten deze toets.

De clients zitten bewust in het cluster: een client buiten kind komt via de node-NAT (docker-bridge, kube-proxy) binnen en toont dan één bron-IP voor
iedereen. Maskeert het cluster het bron-IP toch, dan faalt de taak met die melding in plaats van een schijnbewijs te leveren. Buiten de taak slaat
`IngressHerkomstTest` zichzelf over (geen `NLPORTAL_INGRESS_WAARNEMINGEN`), dus `mise run backend:test` heeft er geen Docker voor nodig. De taak zelf kan niet stil slagen: ze zet `NLPORTAL_INGRESS_VERPLICHT=true` (een ontbrekende omgeving laat de test falen) en leest na afloop het testrapport, waarin precies 4 tests zonder skipped, failures of errors moeten staan. De versies van
ingress-nginx, de Gateway API-CRD's, `whoami` en `curl` (en `istioctl` in `mise.toml`) staan als standaardwaarde in de taak en zijn met omgevingsvariabelen te overschrijven.
