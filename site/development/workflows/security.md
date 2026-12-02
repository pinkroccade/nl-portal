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

**Tweede concrete bevinding** (`mise run security:backend-vuln-scan`, 2026-10-20): de backend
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
| `promote.yml`, job `promote` | **Blokkerende poort** | Scant de backend- en frontend-digest vóór de retag, de git-tag en de release. Een kwetsbaarheid die na de build bekend werd, stopt dus de promotie. |
| `build-once.yml`, job `scan` | Vroeg signaal | Scant dezelfde digests parallel aan de smoke-poort. `image-be`/`image-fe` (tag, handtekening, attestatie) wachten erop, dus een rode scan maakt de run niet-groen en `promote.yml` kiest die build niet als "nieuwste groene". De scan draait alleen als er gepubliceerd wordt (push op main of dispatch met `publish=true`). |

Instellingen, in beide gevallen: faalt op **high en critical** met `--only-fixed` (een bevinding zonder beschikbare fix blokkeert niet en
vraagt geen uitzondering), en de taak draait eerst `grype db update` zodat de poort nooit op een oude database
beslist. Alleen het platform van de runner (`linux/amd64`) wordt gescand; de `linux/arm64`-variant van dezelfde digest niet.

**Een bevinding accepteren.** Staat de fix nog niet in een release die we kunnen nemen (een basisimage of dependency die nog niet gebumpt
is), voeg dan een uitzondering toe aan `.grype-image.yaml` in een eigen PR met review. Elke uitzondering heeft direct erboven een
commentaarblok met `# Reden:` (waarom het hier niet uitbuitbaar is, en wat er nog moet gebeuren) en `# Vervalt: JJJJ-MM-DD` (liefst binnen
drie maanden). Grype kent geen vervaldatum; `scripts/grype-allowlist-check.mjs` (onderdeel van de taak, dus van beide poorten) faalt als een
reden of datum ontbreekt of de datum verstreken is. Een verlopen uitzondering stopt dus ook de volgende build en promotie: herzie
hem of verwijder hem. Het voorbeeld met dezelfde opzet voor het eigen Keycloak-image is `keycloak/.grype.yaml`. Een high/critical
bevinding waarvoor een fix bestaat los je op (bump), je accepteert hem niet.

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
