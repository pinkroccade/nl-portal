# Workflow: security-aanpak

Geïnspireerd op [nullpointer.studio](https://nullpointer.studio/)'s publieke aanpak: een continue
cyclus — **Learn. Break. Defend. Repeat.** — in plaats van een eenmalige audit. Hieronder is die
cyclus vertaald naar concrete, bestaande én nieuwe tooling voor NL Portal. Dit document beschrijft
*werkwijze en aanpak*; het vervangt `SECURITY.md` niet (dat blijft het officiële
kwetsbaarheid-disclosure-beleid).

## De cyclus

### Learn — methodologie boven losse scans

Een scan vertelt je *dat* iets fout is; een methodologie vertelt je *waar te zoeken* en *wat het
betekent*. Voor NL Portal:

- **Controlekader**: [OWASP ASVS](https://owasp.org/www-project-application-security-verification-standard/)
  als checklist. Gezien de verwerking van BRP-gegevens en overheids-identiteit (DigiD/eHerkenning,
  zie `site/architectuur/arc42/08-dwarsdoorsnede-concepten.md`) is **ASVS Level 2** een passend streefniveau —
  niet geverifieerd tegen de volledige checklist in deze review, wel als uitgangspunt vastgelegd.
- **Threat modeling**: STRIDE per trust-boundary uit het C4-model. Zie
  [`site/development/workflows/threat-model-template.md`](./threat-model-template.md) — vul dit in bij elke
  nieuwe externe integratie (sluit aan op `site/development/workflows/spec-driven-development.md`).
- **Domeinkennis**: `GLOSSARY.md` en `site/architectuur/arc42` geven de context die een generieke scanner niet
  heeft (bijv. dat een "verzoek" via Open Object loopt, niet via NL Portal zelf — zie
  `site/architectuur/arc42/06-runtime-zicht.md`).

### Break — waar vandaag al op getest wordt, en de gaten die deze PR dicht

| Control | Scope | Al aanwezig? |
|---|---|---|
| SAST (codekwaliteit + een deel beveiligingsregels) | Backend + frontend | ✅ SonarCloud (`sonarcloud.yml`) |
| Dependency-kwetsbaarheden | **Alleen backend** | ✅ OWASP Dependency-Check (`dependency-check.yml`), ❌ frontend |
| Kwetsbaarheden in de gepushte images (backend en frontend, incl. basisimage en OS-pakketten) | Beide | **✅ nieuw**: image-scan als poort in `build-once.yml` en `promote.yml` (`mise run security:image-scan`, grype op digest; zie [Image-scan als poort](#image-scan-als-poort-648)) |
| Dependency-kwetsbaarheden | Frontend | **✅ nieuw**: `frontend-vulnerability-scan.yml` (grype tegen het SBOM uit `site/development/workflows/sbom.md`) |
| Secret-scanning | Beide | **✅ nieuw**: `secret-scan.yml` (gitleaks, elke push/PR: werkmap en git-historie; bekende historische bevindingen staan in `.gitleaks-baseline.json`) |
| SBOM | Beide | ✅ backend (release-only, zie `site/development/workflows/sbom.md`), **✅ nieuw**: frontend on-demand |
| Dependency-updates | Beide | ✅ Renovate, zie `site/development/workflows/dependency-updates.md` |
| Dependency-integriteit (supply-chain) | **Alleen backend** | **✅ nieuw**: Gradle dependency-verificatie (`backend/gradle/verification-metadata.xml`, sha256 per artefact) - zie `site/development/workflows/dependency-updates.md`, sectie 5 |
| Agentic pentest / DAST op de PR-diff | Beide | **✅ nieuw**: `strix-scan.yml` — zelf-gehost via de [Strix](https://strix.ai) CLI tegen het team's eigen LLM-endpoint (T-Systems LLM Hub), scan-mode `quick`, scope `diff`, `--fail-on high`. Vervangt de gehoste `strix-security`-GitHub App-integratie (die alleen een "setting up"-comment postte); die app moet apart uitgeschakeld worden via GitHub Settings > Integrations, dat is geen CI-wijziging. |

**Concrete bevinding tijdens het schrijven van dit document** (`mise run security:frontend-vuln-scan`,
2026-10-20): de frontend-dependency-tree bevatte op dat moment een **Critical**-kwetsbaarheid
(`shell-quote`, GHSA-pqg4-j6r4-53mv, fix in 1.11.0) en meerdere High-severity kwetsbaarheden
(`@fastify/busboy`, `@graphql-tools/utils`, `brace-expansion`, ...) — **geen van alle zichtbaar
vóór deze PR**, omdat `dependency-check.yml` uitsluitend `backend` scant. Dit is precies het gat
dat `frontend-vulnerability-scan.yml` dicht. Behandel dit als een directe actie, los van deze
documentatie-PR: draai `mise run deps:outdated-frontend` en update de getroffen packages.

**Tweede concrete bevinding** (`mise run security:backend-vuln-scan`, 2026-10-20; die taak is vervangen door `security:image-scan`): de backend
bevatte op dat moment een **Critical**-kwetsbaarheid in `bcprov-jdk18on` (Bouncy Castle,
GHSA-9pwp-9qqc-pr26, fix vanaf 1.85) — een cryptografiebibliotheek, dus hoog risico gezien de
DigiD/eHerkenning-context — plus High-severity kwetsbaarheden in `jackson-databind`/`jackson-core`.
Niet aangetroffen in `backend/cve-exclusions.xml` (dus niet bewust onderdrukt) en kennelijk nog niet
gevangen door de wekelijkse `dependency-check.yml`-run. **Behandel dit als een directe actie**,
separaat van deze documentatie-PR.

Lokaal draaien, zonder op CI te wachten:

```bash
mise run security:secrets-scan          # werkt met .gitleaks.toml als allowlist
mise run security:secrets-scan-history  # scant de historie van HEAD; alleen bevindingen buiten .gitleaks-baseline.json laten falen
mise run security:frontend-vuln-scan    # SBOM + grype, fail-on high
mise run security:image-scan -- <image@sha256:...>   # grype op een gepushte image-digest (de poort van build-once en promote), vereist docker login voor ghcr.io
mise run security:strix-scan   # zelfde agentic DAST-scan als strix-scan.yml; leest de LLM-gegevens uit .env of de omgeving (zie .env.example; de gecommitte strix_config.json verwijst naar die variabelen)
```

### Image-scan als poort (#648)

De poort scant het **gepushte image op digest**, niet de bronnen: dat is wat uitgerold wordt, inclusief basisimage en OS-pakketten.
Eén taak, `mise run security:image-scan -- <image@sha256:...>...` (`mise-tasks/security/image-scan`), doet het werk voor beide
workflows; grype komt dus via mise, niet als kale binary. Ze vervangt `security:backend-vuln-scan`, die geen enkele workflow aanriep.
De bronnen blijven gedekt door `dependency-check.yml` (backend) en `frontend-vulnerability-scan.yml` (frontend, wekelijks).

| Waar | Rol | Gedrag |
|---|---|---|
| `promote.yml`, job `scan` | **Blokkerende poort** | Eigen job vóór `promote`, die erop wacht. Verifieert eerst de handtekening en SBOM-attestatie van beide digests (oorsprong), scant ze dan, en dat vóór de retag, de git-tag en de release. Een kwetsbaarheid die na de build bekend werd, stopt dus de promotie. |
| `build-once.yml`, job `scan` | Vroeg signaal | Scant dezelfde digests parallel aan de smoke-poort. `image-be`/`image-fe` (tag, handtekening, attestatie) wachten erop, dus een rode scan maakt de run niet-groen en `promote.yml` kiest die build niet als "nieuwste groene". De scan draait alleen als er gepubliceerd wordt (push op main of dispatch met `publish=true`). |

Instellingen, in beide gevallen: faalt op **high en critical** met `--only-fixed` (een bevinding zonder beschikbare fix blokkeert niet en
vraagt geen uitzondering), en de taak draait eerst `grype db update` zodat de poort nooit op een oude database
beslist. **Beperking:** alleen het platform van de runner (`linux/amd64`) wordt gescand; de `linux/arm64`-variant van dezelfde digest niet.
Dat is een bekend vervolgpunt (geen aparte code in #648): een tweede scan per platform kan later, de bevindingen verschillen meestal alleen in
architectuurspecifieke OS-pakketten.

**Rechten en volgorde in promote.** De scan staat bewust in een eigen job met alleen `contents: read` en `packages: read`: grype en
zijn database komen van buiten en horen niet in de job die kan pushen, ondertekenen (`id-token: write`) en releasen (GitHub App-token).
Binnen die job gaat de verificatie van de oorsprong vóór de scan. De keerzijde: de job `scan` draait vóór de goedkeuring van de
`release`-environment op `promote`; de database is dus zo vers als het moment waarop de promotie gestart werd, niet het moment van
goedkeuren. Wie lang wacht met goedkeuren, start de promotie opnieuw.

**Een bevinding accepteren.** Dit is de enige plek waar de afspraak staat; `.grype-image.yaml` en `scripts/grype-allowlist-check.mjs`
verwijzen hierheen. Staat de fix nog niet in een release die we kunnen nemen (een basisimage of dependency die nog niet gebumpt is),
voeg dan een uitzondering toe aan `.grype-image.yaml` in een eigen PR met review. Elk item onder `ignore:`, met welke sleutel het ook
begint (`vulnerability`, `package`, ...), heeft een `package:`-sectie (een uitzondering geldt voor één pakket en bij voorkeur één versie,
nooit voor een hele kwetsbaarheid) en direct erboven een eigen commentaarblok met `# Reden:` (waarom het hier niet
uitbuitbaar is, en wat er nog moet gebeuren) en `# Vervalt: JJJJ-MM-DD`, hoogstens 90 dagen vooruit. Grype kent geen vervaldatum;
`scripts/grype-allowlist-check.mjs` (onderdeel van de taak, dus van beide poorten) faalt als een package-sectie, reden of datum ontbreekt,
de datum verder dan 90 dagen ligt of verstreken is. Een verlopen uitzondering stopt dus ook de volgende build en promotie: herzie hem
of verwijder hem. Het maandelijkse `periodic-maintenance.yml` draait dezelfde controle met `--waarschuw=45` en meldt als
`::warning::` elke uitzondering die binnen 45 dagen verloopt, zodat een verloop niet pas de build stukloopt. Een high/critical
bevinding waarvoor een fix bestaat los je op (bump), je accepteert hem niet.

**Bevindingen in het basisimage.** De Dockerfiles pinnen hun basisimage op tag én digest (`docker:pinDigests` in Renovate);
de wekelijkse Renovate-PR ("all non-major dependencies") schuift de digest door. Daartussen verschijnen nieuwe Alpine-fixes
(OpenSSL, curl, nginx, busybox, ...) vóór de upstream-tag opnieuw gebouwd is, en dan faalt de image-scan op main terwijl er niets
te bumpen valt (op 2026-12-02 waren de gepinde digests nog gelijk aan de upstream-tags). Daarom draait het laatste stage van
`backend/Dockerfile` en `frontend/Dockerfile` `apk upgrade --no-cache`: de OS-pakketten zijn bij elke build zo vers als de
Alpine-repository, ongeacht de digest. Een bevinding wordt zo afgehandeld:

1. De scan faalt in `build-once.yml` (of `promote.yml`) op een apk-pakket met fix: bouw opnieuw (de nieuwe build haalt de fix
   binnen); blijft de bevinding staan, dan staat de fix nog niet in de Alpine-repository.
2. Bestaat er een nieuwere upstream-digest van het basisimage, bump die dan met de Renovate-PR (of handmatig).
3. Pas als er nergens een fix te nemen is: uitzondering in `.grype-image.yaml` (reden en vervaldatum, zie hierboven).

**Frontend-image: officieel nginx, zelf unprivileged (#737).** Het frontend-image bouwt op het officiële `nginx:<versie>-alpine<x.y>-slim`
(library/nginx, op tag en digest) en niet meer op `nginxinc/nginx-unprivileged:stable-alpine`. Aanleiding: op 2026-12-02 blokkeerde de
image-scan build-once op nginx 1.30.6 (vijf Critical, nginx2root: CVE-2026-123007, -123633, -123634, -121810, -113425, plus High -118899),
terwijl die tag nog niet naar 1.30.7 was bijgewerkt en `apk upgrade` de nginx-binary niet raakt. De `-slim`-variant heeft geen dynamische
modules (njs, xslt, geoip, image-filter, acme) en geen curl; we gebruiken ze niet. Het image is zelf unprivileged gemaakt, zoals
nginx-unprivileged het doet (`nginx/nginx-unprivileged` op GitHub: `docker-nginx-unprivileged`): gebruiker 101 (numeriek `USER`), een eigen
`nginx-main.conf` zonder `user`-directive met pid en tijdelijke bestanden in `/tmp`, poort 8081 (geen poort onder 1024) en alleen
`/etc/nginx/conf.d` schrijfbaar voor 101 (daar rendert de envsubst-stap de template). De rest van `/etc/nginx` blijft van root. De
chart (`helm/nl-portal`) hoeft hiervoor niet mee te veranderen: `/tmp` en `/etc/nginx/conf.d` zijn al emptyDirs.

- **Renovate** (`.github/renovate.json`): een pakketregel laat voor `nginx` alleen versies met een even minor toe (stable: 1.30, 1.32, ...);
  de mainline-lijn (1.31, ...) wordt niet voorgesteld. Patch- en digestbumps komen mee in de wekelijkse bundel. Een nieuwe stable-minor
  (1.30 naar 1.32) is een minor-update en dus ook een bundel-PR: lees die op het nginx-changelog en controleer `nginx-main.conf`.
- **`apk upgrade --ignore nginx`**: de nginx-binary in het officiële image komt uit het nginx.org-pakket. Een gewone `apk upgrade`
  vervangt hem door het Alpine-pakket met een andere indeling (`/etc/nginx/http.d`), waarna de build breekt (we hebben dat op 1.30.8 gezien: `conf.d` bestond niet meer). Nginx volgt dus de digest van het basisimage (Renovate), de overige OS-pakketten de repository.
- **Bevindingen in nginx zelf** los je op door de digest te bumpen: staat de fix nog niet in het officiële image, dan blijft er alleen
  een uitzondering (stap 3 hierboven). Het alternatief `nginx/nginx-unprivileged` (nieuwe organisatie op Docker Hub) bestaat ook, maar bevat
  de modules en curl die we niet nodig hebben.
- **`apk` is uit de runtime verwijderd** (`/sbin/apk`); de pakketdatabase blijft staan, zodat grype de pakketten blijft zien.
- **Gerenderde config toetsen op de nginx2root-voorwaarden**: `nginx -T` in het gebouwde image toont één `listen 8081` (geen
  `http2`, geen `quic`/`http3`), geen `mail`- of `stream`-blok, geen `resolver` en alleen `proxy_pass` met een vaste host en poort
  (`${NL_PORTAL_BACKEND_UPSTREAM}` wordt bij het opstarten door envsubst ingevuld, dus nginx ziet een letterlijke host). `scripts/nginx-conf.test.mjs`
  bewaakt dit bij elke wijziging van de config. De module-ondersteuning zit nog in de nginx-binary (`--with-http_v2_module`, `--with-mail`,
  `--with-stream`); alleen de config bepaalt dat ze niet aan staan, dus de test bewaakt de config, niet de binary.

Een kwetsbaarheid in een gebundelde Java-dependency (bijvoorbeeld guava, gebundeld in `graphql-java`) lost `apk upgrade` niet op:
die los je op in de Gradle-BOM-overrides (`backend/build.gradle.kts`, `Versions.kt`) met een bijgewerkte
`verification-metadata.xml`.

`keycloak/.grype.yaml` (poort `security:keycloak-vuln-scan`) volgt dezelfde gedachte (reden en herzieningsdatum), maar in een eigen
vorm: elk item heeft `# Reden:` en `# Vervalt: JJJJ-MM-DD` zoals hierboven, en `mise run security:keycloak-vuln-scan` (en `security:keycloak-image-scan` voor
het gepushte image in `build-once.yml`) draait eerst `scripts/grype-allowlist-check.mjs`. Een verlopen uitzondering laat dus de CI-job `keycloak` in `ci.yml` falen
(controlepunt van #524: guava 33.6.0-jre, uiterlijk 2027-01-31 herzien).

### Defend — hardening die niet in een scan-rapport staat

Niet (allemaal) nieuw toegevoegd in deze PR, maar het expliciete "Defend"-tegenwicht bij "Break":

- **Positive security boven blocklists** (nullpointer.studio's principe, hier vertaald): valideer
  input tegen een expliciet schema/whitelist (bijv. GraphQL's eigen typesysteem) in plaats van
  bekende-slechte-patronen te blokkeren. Niet apart geaudit in deze review — een kandidaat voor een
  volgende Learn-stap.
- **Autorisatie op de seam**: de backend is de enige ZGW-cliënt (`site/architectuur/arc42/04-oplossingsstrategie.md`,
  4.2) — dat is zelf al een Defend-maatregel: er is precies één plek waar een autorisatiecontrole
  kan (en moet) staan, niet één per frontend-aanroep.
- **Virusscan vóór opslag** (ClamAV, zie `site/architectuur/arc42/06-runtime-zicht.md`, 6.3) — al aanwezig.
- **`.gitleaks.toml`-allowlist**: de dev-fixtures in `docker-compose/imports/` en
  `backend/*/src/test/` zijn bewust toegankelijk (lokale ontwikkelstack, geen productie-secrets) —
  zie het bestand zelf voor de volledige lijst en motivatie.

### Realm-baseline als policy as code (#489)

De realmafdwinging van de BFF (geen lokale login, geen directe grants, alleen koppelingen) mag niet ongemerkt eroderen. `mise run keycloak:realm-baseline`
(`scripts/check-realm-baseline.mjs`, toets in `scripts/lib/realm-baseline.mjs`) toetst deze invarianten en faalt bij een schending:

- geen lokale gebruikers met credentials (buiten ontwikkeling);
- `directAccessGrantsEnabled=false` op elke client, ook de ingebouwde clients van Keycloak (`admin-cli` staat standaard aan) en uitgeschakelde clients, en een eigen `directGrantFlow` die alleen `deny-access-authenticator` bevat (#488);
- geen wachtwoordauthenticator in de browserflow en in de first-broker-flow van elke koppeling; een ingebouwde flow die niet in het realm staat telt als schending (buiten ontwikkeling; het testinlogmiddel `gebruikersnaam` houdt buiten productie zijn browserflow);
- de identity providers zijn precies de inlogmiddelen met een koppeling (`digid`, `yivi`) uit de tenantconfig;
- registratie uit, geen client met `perf` in de naam, SSO-idle ten hoogste 15 minuten bij DigiD;
- `gebruikersnaam` staat nooit in de tenantconfig van een productietenant.

Zonder argumenten draait de taak op wat de repo heeft: de realms die het template oplevert voor een acceptatie- en een productietenant (met dummy-koppelingsgegevens,
omdat de repo alleen ontwikkeltenants kent) en elke tenant in `docker-compose/imports/tenants`. De CI-job `keycloak` (`ci.yml`) draait hem bij elke wijziging onder `keycloak/`.
De schendende fixture staat in `scripts/lib/realm-baseline-fixtures/`; de tests in `scripts/lib/realm-baseline.test.mjs` en `scripts/check-realm-baseline.test.mjs`.

Tegen een draaiende omgeving bouwt hij het realm uit de admin-API (alleen lezen) en toetst het aan het tenantbestand van die omgeving:

```bash
KEYCLOAK_ADMIN_TOKEN=<kortlevend bearer-token> mise run keycloak:realm-baseline -- --url https://<keycloak> --realm <realmnaam> --tenants <map met tenantbestanden>
```

Het token komt uit de omgeving, nooit uit een bestand of argument in Git; gebruik een serviceaccount met alleen `view-realm`, `view-clients`, `view-users` en `view-identity-providers`.
Een periodieke run (planner of pipeline van de beheerder) is een omgevingskeuze en staat niet in deze repo: hij hoort bij de tenantbestanden van die omgeving.

### Repeat

- Renovate (wekelijks) en de nieuwe `frontend-vulnerability-scan.yml` (wekelijks, zondag 19:00 UTC,
  een uur na `dependency-check.yml`) herhalen de "Break"-stap automatisch.
- `secret-scan.yml` draait op elke push naar `main` en elke PR — geen wekelijkse cadans nodig, de
  kosten zijn verwaarloosbaar (< 2 seconden lokaal gemeten).
- Een nieuwe externe integratie doorloopt opnieuw "Learn" (het threat-model-werkblad) vóórdat hij
  "Break"/"Defend" ingaat — zie `site/development/workflows/spec-driven-development.md`.

## Wat hier bewust niet in staat

- **CodeQL**: aanbevolen als aanvulling op SonarCloud voor beveiligings-specifieke SAST-regels,
  maar **niet als workflow-bestand toegevoegd** — GitHub's eigen "Default setup" voor code scanning
  (Settings → Code security → Code scanning) is een repository-instelling, geen bestand, en botst
  met een handmatig toegevoegde CodeQL-workflow als beide tegelijk actief zijn. Schakel dit in via
  de GitHub-UI in plaats van via deze PR.
- **Penetratietesten**: buiten scope van deze documentatie-PR; `SECURITY.md` beschrijft al hoe een
  extern gevonden kwetsbaarheid gemeld wordt.
