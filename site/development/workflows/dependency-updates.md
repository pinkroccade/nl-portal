# Workflow: dependencies up-to-date houden

Dit document beschrijft de bestaande, geautomatiseerde aanpak (Renovate) en de aanvullende,
handmatige stappen eromheen. Het vervangt geen tooling — het legt vast wat er al draait en hoe je
er als ontwikkelaar mee werkt.

## 1. Geautomatiseerd: Renovate

`.github/renovate.json` is al geconfigureerd en draait wekelijks (`schedule: "* 18-23 * * 0"`,
zondagavond):

- **Minor/patch/digest-updates** worden gebatcht tot **één PR per week** (`groupName: "all
  non-major dependencies"`) — minimaliseert PR-ruis.
- **Major-updates** krijgen een **eigen, niet-gegroepeerde PR** met de labels `dependencies` en
  `major`, zonder automerge (zie "Besluit: major-updates" hieronder). Ze staan ook op de
  **Dependency Dashboard**-issue (`dependencyDashboard: true`).
- **Major-updates van GitHub Actions** (`matchManagers: ["github-actions"]`) komen samen in één PR per
  week in de groep `ci-actions`, met behoud van de digest-pins (`pinDigests`); zo is een sprong als
  `actions/cache` v4 naar v6 één PR in plaats van een PR per action. Majors van andere pakketten blijven
  een eigen PR.
- **Security-fixes** (`vulnerabilityAlerts`) krijgen het label `security`, worden buiten het weekschema
  en zonder release-age-wachttijd aangemaakt, ook als de fix in een major zit.
- **`minimumReleaseAge: "1 day"`** — een nieuw gepubliceerde versie moet minimaal 1 dag oud zijn
  voordat Renovate hem oppakt (beperkt het risico op een kwaadaardige "day-0"-publicatie); eigen
  scopes (`@gemeente-denhaag/*`, `@utrecht/*`) zijn hiervan uitgezonderd omdat dat eigen/vertrouwde
  packages zijn.
- **Lockfile-maintenance** draait wekelijks mee, zodat transitieve dependencies ook zonder
  directe versiewijziging actueel blijven.

Een uitzondering is Keycloak (`quay.io/keycloak/keycloak`): twee regex-managers lezen versie en digest uit `keycloak/Dockerfile` en
`keycloakVersion` uit `keycloak/provider/gradle.properties`, en minor-, patch- en digestupdates komen in een eigen groep `keycloak` buiten
de bundel (één PR voor alle drie de plekken). Die PR draait de verplichte CI-job `keycloak` (provider-tests, integratietest, versiecontrole,
kwetsbaarhedenscan); zie [keycloak/README.md](https://github.com/pinkroccade/nl-portal/blob/main/keycloak/README.md).

Je hoeft hier niets voor te doen — een Renovate-PR volgt de normale reviewflow uit
`CONTRIBUTING.md` (dependency-bumps zijn expliciet uitgezonderd van de issue-first-eis).

## 2. Major-updates

### Besluit: major-updates

Renovate opent voor elke major een eigen PR (niet gegroepeerd, geen automerge). Zo blijft een major
zichtbaar zonder handwerk: de PR staat in de lijst en op het Dependency Dashboard, en een
security-fix in een major heeft een trigger. Het label `major` onderscheidt ze van de wekelijkse
bundel en het label `security` maakt security-relevante updates herkenbaar
(`gh pr list --label security`). Een major wordt nooit automatisch gemerged: de reviewer beoordeelt
changelog en impact zoals hieronder.

Alternatief dat is afgewezen: een periodieke `deps:outdated`-controle die een issue opent. Dat vraagt een
eigen workflow met schrijfrechten en onderhoud, en dupliceert wat Renovate al kan. De PR-aanpak is de
eenvoudigste die aan de eisen voldoet. Aanname, niet in deze repo geverifieerd: GitHub-kwetsbaarheidsmeldingen
(Dependabot alerts) staan aan; Renovate gebruikt die voor `vulnerabilityAlerts`.

### Beoordelen en handmatige controle

Een major-PR beoordeel je als volgt. `mise run deps:outdated` blijft beschikbaar voor een totaaloverzicht
(ook van wat Renovate nog niet heeft opgepakt). Gebruik:

```bash
mise run deps:outdated
```

Dit draait zowel de backend- als de frontend-check (zie hieronder) en print wat er beschikbaar is.
Beoordeel per major-update:

1. Lees de changelog/release notes van de afhankelijkheid.
2. Schat de impact in (breaking API's? Kotlin/Spring Boot-compatibiliteit? React/TypeScript-versie-
   eisen van `@gemeente-denhaag/*`/`@utrecht/*`?).
3. Is de upgrade te groot voor de Renovate-PR zelf, sluit die dan en open een issue + branch
   (zie `CONTRIBUTING.md`); sluit je hem zonder merge, dan vraagt Renovate er niet opnieuw om voor dezelfde major.
4. Regenereer het SBOM (zie [`site/development/workflows/sbom.md`](./sbom.md)) als onderdeel van die PR, zodat de
   licentie-/kwetsbaarheidsstatus van de nieuwe versie zichtbaar is vóór merge.

`mise run deps:outdated` doet beide kanten in één keer.

### Backend (`deps:outdated-backend`)

De `com.github.ben-manes.versions`-plugin is al toegepast (`backend/build.gradle.kts`). Draai:

```bash
mise run deps:outdated-backend
```

Dat draait `./gradlew dependencyUpdates -Drevision=release`. Rapport komt in
`backend/build/dependencyUpdates/report.txt` (en html). Dit toont alleen wát er beschikbaar is — het
werkt de versies niet bij.

### Frontend (`deps:outdated-frontend`)

```bash
mise run deps:outdated-frontend
```

Dat draait `pnpm outdated -r`, dat alle workspace-packages doorzoekt. `frontend/pnpm-workspace.yaml` heeft al
`minimumReleaseAgeExclude` voor de eigen scopes, consistent met Renovate's uitzondering hierboven —
houd deze twee lijsten synchroon als er een nieuwe vertrouwde scope bijkomt.

## 3. Licenties

`backend` past al de `com.github.jk1.dependency-license-report`-plugin toe. Draai
`mise run security:license-report` (output: `backend/build/reports/dependency-license/index.html`) om te
controleren dat een nieuwe afhankelijkheid geen EUPL-incompatibele licentie meebrengt (zie
`site/architectuur/arc42/02-randvoorwaarden.md`, sectie 2.2). Dit draait automatisch mee in de release-CI
(`_stage-be.yml`), maar is niet verplicht bij elke PR — overweeg het expliciet te checken bij een
nieuwe (niet alleen geüpdatete) afhankelijkheid.

## 5. Dependency-integriteit (supply-chain): Gradle dependency-verificatie

`backend/gradle/verification-metadata.xml` bevat een sha256-checksum per opgehaald artefact
(jar + pom) van elke backend-afhankelijkheid. Gradle detecteert dit bestand automatisch en
weigert vanaf nu een build als een afhankelijkheid een andere checksum heeft dan vastgelegd —
dit beschermt tegen een gecompromitteerde/gemanipuleerde download (bijv. een MITM op een
Maven-repository), los van of de versie zelf kwetsbaar is (dat is `security.md`'s terrein).
Dit lost SonarCloud's `kotlin:S6474`/`text:S8569`-bevindingen op (ontbrekend verificatie-/
lockbestand).

**Belangrijk operationeel gevolg**: een versie-bump introduceert een nieuw artefact waarvan de
checksum nog niet in dit bestand staat — de build faalt dan met een duidelijke
`Dependency verification failed`-foutmelding totdat het bestand is bijgewerkt. Dit raakt de wekelijkse Renovate-PR en elke major-PR (sectie 1 en 2). Na **elke** backend-dependency-bump (Renovate-PR vóór merge,
of een handmatige major-update uit sectie 2):

```bash
mise run security:verify-dependencies
```

Commit de bijgewerkte `backend/gradle/verification-metadata.xml` in dezelfde PR. Dit is bewust een
**handmatige** stap — Renovate's `postUpgradeTasks` zou dit kunnen automatiseren, maar dat vereist
"Allow Scripts" op het Renovate-app-niveau (buiten deze repo's eigen configuratie om) en is hier
niet geverifieerd; een vergeten regeneratie faalt zichtbaar in CI (`_validate-build.yml`), niet
stilzwijgend.

### Versiebereiken en de flagd-keten

Een versiebereik in een POM (bijvoorbeeld `[3.0.0,4.0.0)`) wordt elke build opnieuw opgelost: Gradle vraagt
`maven-metadata.xml` op, die niet te cachen is, en een tijdelijke Maven-fout (429/5xx) laat de hele build falen
(#1211, #1223, #1224). De flagd-keten (`flagd` → `flagd-core` → `flagd-api` → `dev.openfeature.contrib:parent`) bevatte drie
van die bereiken. Ze zijn vastgezet:

- `flagd-core` en `flagd-api`: een strikte `constraints`-regel in `backend/core/build.gradle.kts`, met de versies uit `Versions.kt`.
- `dev.openfeature.contrib:parent`: een constraint werkt niet op een parent-POM (Gradle leest die buiten de
  afhankelijkheidsgraaf), ook `resolutionStrategy` en substitutie niet; gemeten. Daarom staat de parent 1.0.0 in een eigen
  exclusieve repository, `backend/gradle/openfeature-parent-repo` (de POM is byte-gelijk aan Maven Central en wordt door
  `verification-metadata.xml` gecontroleerd). Gradle vindt het bereik daar zonder netwerkaanvraag.

Renovate stelt de drie versies in `Versions.kt` samen voor als groep `openfeature-flagd`. Bij zo'n PR:

1. Controleer in de POM van de nieuwe `flagd-api` welke parent en welk bereik die vraagt; kopieer bij een andere parent-versie de
   POM van Maven Central naar `backend/gradle/openfeature-parent-repo/dev/openfeature/contrib/parent/<versie>/` en pas
   `maven-metadata.xml` ernaast aan.
2. `mise run security:verify-dependencies` (handmatig, zie hierboven) en commit `verification-metadata.xml`.
3. `mise run backend:versiebereiken-check` (ook onderdeel van `mise run lint`).

**Vangnet**: `mise run backend:versiebereiken-check` faalt als de opgeloste graaf van `compileClasspath`, `runtimeClasspath` en
`testRuntimeClasspath` van een backendmodule een dynamische versie (bereik, `+`, `latest.*`) bevat die niet door een strikte
constraint is vastgezet. Het ziet de graaf, niet de parent-POM's: een nieuwe parent met een bereik vangt stap 1 af. Niet gemeten:
buildscript- en pluginclasspaths en `keycloak/provider`.

Alleen de backend heeft dit vandaag — het frontend-equivalent (pnpm's eigen
`pnpm-lock.yaml`-integriteitshashes) bestaat al impliciet via `pnpm-lock.yaml` zelf, dat elke
install al verifieert.

## 6. Wat hier bewust niet in staat

Kwetsbaarheden in een specifieke dependency-versie horen bij het beveiligingsproces
([`site/development/workflows/security.md`](./security.md)), niet hier — dit document gaat over *bijblijven*,
niet over *reageren op een kwetsbaarheid*.
