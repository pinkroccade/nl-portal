# NL Portal Pink Edition

**Één Mijn-omgeving voor meerdere gemeenten. Open source, gebouwd op Common Ground.**

![Licentie EUPL 1.2](https://img.shields.io/badge/Licentie-EUPL%201.2-blue)
[![OWASP ASVS 5.0](https://img.shields.io/badge/OWASP%20ASVS-5.0-blue)](./site/compliance/asvs-5-verificatierapport-bff.md)
[![WCAG 2.2 AA](https://img.shields.io/badge/WCAG-2.2%20AA-blue)](./site/gebruik-en-inrichting/eigen-vormgeving.md#contrast)
[![NL Design System](https://img.shields.io/badge/NL%20Design%20System-ja-blue)](./site/gebruik-en-inrichting/eigen-vormgeving.md)

| SonarCloud | Reliability | Security |
|---|---|---|
| Frontend | [![Reliability](https://sonarcloud.io/api/project_badges/measure?project=pinkroccade_nl-portal-frontend&metric=reliability_rating)](https://sonarcloud.io/summary/new_code?id=pinkroccade_nl-portal-frontend) | [![Security](https://sonarcloud.io/api/project_badges/measure?project=pinkroccade_nl-portal-frontend&metric=security_rating)](https://sonarcloud.io/summary/new_code?id=pinkroccade_nl-portal-frontend) |
| Backend | [![Reliability](https://sonarcloud.io/api/project_badges/measure?project=pinkroccade_nl-portal-backend&metric=reliability_rating)](https://sonarcloud.io/summary/new_code?id=pinkroccade_nl-portal-backend) | [![Security](https://sonarcloud.io/api/project_badges/measure?project=pinkroccade_nl-portal-backend&metric=security_rating)](https://sonarcloud.io/summary/new_code?id=pinkroccade_nl-portal-backend) |

## Waarom Pink Edition

Elke gemeente heeft een Mijn-omgeving nodig waar inwoners en ondernemers hun zaken, taken, berichten en
gegevens zien. Als elke gemeente die zelf bouwt of inkoopt, betaalt Nederland dezelfde oplossing honderden keren.

NL Portal Pink Edition is **één portaal dat meerdere gemeenten tegelijk bedient**, logisch gescheiden per gemeente.
Dat maakt het geschikt voor samenwerkende gemeenten en voor shared service centers die voor meerdere gemeenten
draaien. Elke gemeente (tenant, geïdentificeerd met een OIN) krijgt een eigen domein, een eigen inlogvoorziening,
een eigen sleutelpaar en een eigen set modules. Een sessie van de ene gemeente werkt niet bij de andere.

Het portaal doet zelf geen zaakafhandeling. Het toont wat in de bronsystemen van de gemeente staat en volgt daarbij
de standaarden van Common Ground en de VNG-API's voor Zaakgericht Werken.

De demo in deze repository laat dat zien: twee fictieve gemeenten, De Bosrand en Het Wijde Veld, op één stack met
elk eigen demodata en eigen modules.

```mermaid
flowchart LR
    subgraph Runtime["Eén NL Portal-runtime"]
        direction TB
        B["Backend en frontend"]
    end
    G1["Gemeente A<br/>eigen domein, realm,<br/>sleutelpaar, modules"] --> B
    G2["Gemeente B<br/>eigen domein, realm,<br/>sleutelpaar, modules"] --> B
    G3["Gemeente C ..."] --> B
    B --> S1["Bronsystemen gemeente A"]
    B --> S2["Bronsystemen gemeente B"]
    B --> S3["Bronsystemen gemeente C"]
```

### Herkomst en ambitie

NL Portal Pink Edition bouwt voort op NL Portal van Ritense, vanaf versie 4.1.0. Pink heeft een eigen lijn genomen
om gemeenten te helpen versnellen met een MijnGemeente Inwonerportaal. Onze ambitie blijft één NL Portal voor alle
overheden. Vanaf `1.0.0` volgt NL Portal zuivere SemVer: een breaking change vraagt een major-versie, en een publiek
onderdeel (de Helm-values en de REST-API) wordt eerst als deprecated gemarkeerd en verdwijnt pas na minstens één
minor-release ([ADR 0036](./site/development/adr/0036-compatibiliteitsbelofte-vanaf-1-0.md)). De 0.x-versies zijn historie.

## Kwaliteit die je kunt nalopen

| Kwaliteit | Wat dat concreet betekent | Meer informatie |
|---|---|---|
| **Multi-tenant en gescheiden** | Een sessie, login of token van de ene gemeente werkt niet bij de andere. Tests bewijzen dat. | [Gedeelde runtime](./site/development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) |
| **Veilig inloggen** | De browser krijgt alleen een `HttpOnly`-cookie en nooit een token (Backend for Frontend). Inloggen met DigiD. | [Authenticatie](./site/architectuur/authentication-en-authorization.md) |
| **Gekaderd door ASVS 5.0** | Per eis vastgelegd met status, bewijs en open punten, ook de punten die nog niet voldoen. | [ASVS-rapport](./site/compliance/asvs-5-verificatierapport-bff.md) |
| **Toegankelijk** | Het thema haalt WCAG 2.2 niveau AA voor kleurcontrast. Automatische controles (lint en axe) draaien bij elke wijziging. | [Eigen vormgeving](./site/gebruik-en-inrichting/eigen-vormgeving.md) |
| **Open standaarden** | ZGW-API's, Common Ground en NL Design System in plaats van maatwerkkoppelingen. | [Architectuur](./site/architectuur/index.md) |
| **Transparant over security** | SBOM, kwetsbaarhedenscans en de actuele security-status zijn openbaar. | [Compliance](./site/compliance/index.md) |
| **Testkwaliteit** | Mutation testing: we breken de code bewust op kleine plekken en controleren of de tests dat opmerken. Minstens 80% van die kunstmatige fouten moet gevangen worden. Dat zegt meer dan alleen testdekking. | [Kwaliteitseisen](./site/architectuur/arc42/10-kwaliteitseisen.md) |
| **Open source** | De code is open onder de EUPL 1.2. Doorontwikkeling en hosting kosten geld; die afspraken horen bij de afnemer. | [LICENSE.MD](./LICENSE.MD) |

## Modules en ecosysteem

Elke module is per gemeente aan of uit te zetten met een feature flag. Een gemeente die een module niet aan heeft,
krijgt hem niet te zien.

| Module (backend) | Voor de inwoner | Bron of standaard |
|---|---|---|
| `zgw:zaken` en `zgw:zaken-api` | Mijn zaken, status en track and trace | [Open Zaak](https://openzaak.org/), Zaken API |
| `zgw:documenten-api` | Documenten bij een zaak bekijken en uploaden | Documenten API (onder meer Open Zaak), optioneel ClamAV-virusscan |
| `zgw:catalogi-api` | Zaaktypen en statussen | Catalogi API |
| `zgw:besluiten` | Besluiten bij een zaak | Besluiten API |
| `zgw:taak` | Mijn taken: een taak van een medewerker die de inwoner moet afhandelen | Objects API ([Open Object](https://github.com/maykinmedia/objects-api)), Taak V2 |
| `zgw:berichten` | Mijn berichten | Objects API, Open Notificaties |
| `zgw:openklant` | Contactgegevens en klantcontacten | [Open Klant](https://github.com/maykinmedia/open-klant) (Klantinteracties API) |
| `zgw:openproduct` | Mijn producten | [Open Product](https://github.com/maykinmedia/open-product) |
| `zgw:verificatie` | Verificatie van gegevens | Verificatie-API |
| `haalcentraal-brp` | Mijn gegevens (BRP) en inwoners op het adres | [Haal Centraal BRP Bevragen](https://haalcentraal.pleio.nl/) |
| `kvk` | Gegevens voor ondernemers | KVK-API |
| `form` | Formulieren, met single sign-on | [Open Formulieren](https://open-formulieren.readthedocs.io/) |
| `machtigingsbereik` | Namens een ander handelen | Machtigingen |
| `payment-direct` | Betalen als onderdeel van een taak | Nog niet voor productie |
| `portal-authentication`, `bff-authentication` | Inloggen en sessies | [Keycloak](https://www.keycloak.org/), DigiD, eHerkenning |

Deze lijst volgt de modules in `backend/`. De uitleg per module staat in
[Gebruik en inrichting](./site/gebruik-en-inrichting/index.md).

```mermaid
flowchart TB
    Burger["Inwoner of ondernemer"] --> FE["Frontend<br/>NL Design System"]
    FE --> BFF["Backend for Frontend<br/>sessiecookie, geen token in de browser"]
    BFF <--> KC["Keycloak"]
    KC <--> DigiD["DigiD / eHerkenning"]
    BFF --> Redis[("Sessiestore<br/>Redis")]
    BFF --> Mod["Modules per gemeente<br/>(feature flags)"]
    Mod --> ZGW["Open Zaak<br/>Zaken, Documenten, Catalogi, Besluiten"]
    Mod --> OBJ["Open Object<br/>Taken en berichten"]
    Mod --> OK["Open Klant"]
    Mod --> OP["Open Product"]
    Mod --> BRP["Haal Centraal BRP"]
    Mod --> KVK["KVK"]
    OBJ -. notificeert .-> ON["Open Notificaties"]
```

## Mijn-service-interactiepatronen

| Patroon | Wat de inwoner ervaart | Hoe het werkt |
|---|---|---|
| **Mijn zaken** | Lopende en afgesloten zaken met status en documenten | Het portaal leest uit Open Zaak op basis van BSN of KVK-nummer |
| **Mijn taken (externe taak)** | Een verzoek van de gemeente om iets aan te leveren of af te handelen | Een medewerker legt een taak vast in Open Object, de inwoner ziet hem en handelt hem af, eventueel in de backoffice |
| **Mijn berichten** | Berichten van de gemeente | Berichten via Open Object en Open Notificaties |
| **Mijn gegevens** | Persoons- en adresgegevens uit de BRP | Haal Centraal, na DigiD-login |
| **Mijn producten** | Producten en diensten van de gemeente | Open Product |
| **Verzoek indienen** | Een aanvraag starten, vaak via een formulier | Het verzoek gaat als gestandaardiseerde JSON naar Open Object, notificaties zetten de afhandeling in gang |

```mermaid
sequenceDiagram
    actor I as Inwoner
    participant P as NL Portal
    participant F as Formulier of backoffice
    participant O as Open Object
    participant N as Open Notificaties
    participant Z as Zaaksysteem
    I->>P: Dient een verzoek in
    P->>F: Formulier (Open Formulieren)
    F->>O: Verzoek als object
    O->>N: Notificatie
    N->>Z: Start de zaak
    Z->>O: Externe taak voor de inwoner
    O-->>P: Taak zichtbaar
    I->>P: Handelt de taak af
    P->>O: Antwoord vastleggen
```

Meer: [Verzoek](./site/architectuur/patronen/verzoek.md) en
[Externe taak](./site/architectuur/patronen/externe-taak.md).

## Snel starten: een demo met demodata

Vereist: Docker met Compose 2.24 of hoger, Git en [mise](https://mise.jdx.dev/). Mise draait de projecttaken en
installeert de tools die daarvoor nodig zijn.

**1. Installeer mise** (eenmalig, zie [de installatiehandleiding](https://mise.jdx.dev/installing-mise.html)):

```shell
winget install jdx.mise              # Windows
brew install mise                    # macOS
curl https://mise.run | sh           # Linux
```

Open daarna een nieuwe terminal, zodat `mise` op je pad staat.

**2. Haal de code op en maak de lokale omgeving aan** (willekeurige secrets, realm en sleutelpaar):

```shell
git clone https://github.com/pinkroccade/nl-portal.git
cd nl-portal
mise trust
mise run dev:setup
```

**3. Kies de gepubliceerde images.** Zet in `docker-compose/.env` de versie die je wilt draaien:

```shell
NL_PORTAL_BACKEND_IMAGE=ghcr.io/pinkroccade/nl-portal-backend:1.0.0
NL_PORTAL_FRONTEND_IMAGE=ghcr.io/pinkroccade/nl-portal-frontend:1.0.0
```

Keycloak draait het standaard upstream-image op een vaste versie en digest (zie `docker-compose/compose.yaml`); er is geen eigen Keycloak-image meer ([ADR 0034](./site/development/adr/0034-upstream-keycloak-zonder-eigen-image.md)).

**4. Start de demo.** De eerste keer duurt het een paar minuten, omdat de demodata wordt geladen:

```shell
cd docker-compose
docker compose -f compose.yaml -f compose.demo.yaml up -d
```

**5. Probeer het uit.** Open <http://localhost:3000> en log in als `burger` / `burger`, of kies de DigiD-simulator.
Voor de tweede gemeente open je <http://hetwijdeveld.localhost:3000>. Alle demogebruikers, poorten en profielen staan in
[docker-compose/README.md](./docker-compose/README.md).

## Security, compliance en verwerkersinformatie

De [compliance-sectie](https://pinkroccade.github.io/nl-portal/compliance/) bundelt:

- de actuele [security-status](https://pinkroccade.github.io/nl-portal/compliance/security-status) uit de laatste securityscan;
- het [register van normatieve bronnen](./site/compliance/normatieve-bronnen.md) (ASVS, RFC's, 5-lagenmodel);
- het [ASVS 5.0-verificatierapport](./site/compliance/asvs-5-verificatierapport-bff.md) van de gedeelde runtime met BFF.

Een kwetsbaarheid meld je privé volgens het [securitybeleid](./SECURITY.md).

## Ontwikkelen en bijdragen

| Map | Inhoud |
|---|---|
| `backend/` | Kotlin/Spring Boot-modules en de backendapplicatie, één Gradle-build. Zie [backend/README.md](./backend/README.md). |
| `frontend/` | pnpm-workspace met de `@nl-portal/*`-bibliotheken en de frontendapplicatie. Zie [frontend/README.md](./frontend/README.md). |
| `docker-compose/` | Lokale stack (Keycloak, ZGW-componenten, mocks) en demodata. Zie [docker-compose/README.md](./docker-compose/README.md). |
| `performance/` | k6-performancetests. Zie [performance/README.md](./performance/README.md). |
| `site/` | Documentatiesite (VitePress): architectuur, gebruik, hosting en development. Zie [site/index.md](./site/index.md). |

Zelf bouwen en draaien kan op twee manieren: de dev-variant (`docker-compose/compose.dev.yaml`) of vanuit de bronnen met
`mise run dev:setup`, `mise run dev:diensten`, `./gradlew :app:bootRun` in `backend/` en `pnpm dev` in `frontend/`.
Voor uitrollen, zie [Hosting en configuratie](./site/hosting-en-configuratie/index.md).

Branchmodel, commitconventies en werkwijze staan in [CONTRIBUTING.md](./CONTRIBUTING.md). Lees ook de
[gedragscode](./CODE_OF_CONDUCT.md).

## Documentatie

Alle documentatie staat in één VitePress-site onder [`site/`](./site), gepubliceerd op
<https://pinkroccade.github.io/nl-portal/> (`mise run docs:dev` voor een lokale preview):
[Architectuur](./site/architectuur/index.md), [Gebruik en inrichting](./site/gebruik-en-inrichting/index.md),
[Hosting en configuratie](./site/hosting-en-configuratie/index.md) en [Development](./site/development/index.md).

## Licentie

Gelicenseerd onder de EUPL 1.2, zie [LICENSE.MD](./LICENSE.MD).
