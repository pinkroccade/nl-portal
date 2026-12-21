# Begin hier: walkthrough voor nieuwe developers

Deze pagina is de leesroute voor een developer die NL Portal voor het eerst opent. Ze beantwoordt in
deze volgorde: wat is het doel, hoe past het in zijn omgeving, welke onderdelen zijn er, welke techniek
en principes gelden, en hoe vind je je weg in de code. Ze herhaalt de architectuurdocumentatie niet maar
verwijst ernaar; lees per onderwerp door waar je meer wilt weten.

De frontend heeft een eigen pagina: [Walkthrough frontend](./walkthrough-frontend.md).

::: info Open punten
Waar een doel of keuze nergens is vastgelegd, staat een **Open punt**. Die zijn bewust niet ingevuld; ze
zijn input voor een gesprek met de architect of product owner. Alle open punten staan onderaan gebundeld.
:::

## 1. Doel en scope in vijf zinnen

1. NL Portal is een open source "Mijn Omgeving" voor overheden: een burger of ondernemer logt veilig in en
   ziet zijn zaken, taken, berichten en eigen gegevens.
2. Het is laag 5 (interactielaag) van [Common Ground](../architectuur/arc42/04-oplossingsstrategie.md): het toont gegevens
   die bij de bron blijven, in plaats van ze zelf te bewaren.
3. Het doet zelf geen zaakafhandeling, formulierbouw, content of notificaties.
4. Het motto is "create once, use 340 times": één product voor alle overheden, dus configureerbaar en
   gebouwd op standaarden (ZGW-API's) in plaats van maatwerkkoppelingen.
5. De kwaliteitsdoelen, in volgorde van prioriteit: vertrouwd, herbruikbaar, interoperabel, onderhoudbaar,
   toegankelijk, testbaar. Zie [arc42 hoofdstuk 1](../architectuur/arc42/01-inleiding-en-doelen.md).

## 2. Context: waar praat het mee

- **Inwoner of ondernemer** in de browser, ingelogd via DigiD (en later eHerkenning, Yivi) bij Keycloak als
  OIDC-broker.
- **Bronsystemen**: de ZGW-API's (zaken, catalogi, documenten, besluiten, taken, berichten en OpenKlant),
  Haal Centraal BRP, KVK/Handelsregister, OpenProduct en een betaalprovider. Een tenant heeft een of meer
  zaakbronnen (`modules.zaken.bronnen`); de zaken van alle bronnen staan in één lijst. Welke implementatie een
  gemeente gebruikt (bijvoorbeeld Open Zaak) is configuratie, geen code.
- **Redis** voor vluchtige state, zoals de inlogsessie. Er is bewust geen database
  ([ADR 0013](./adr/0013-stateless-backend-zonder-database.md), [ADR 0017](./adr/0017-vluchtige-state-toegestaan.md)).

Zie [arc42 hoofdstuk 3](../architectuur/arc42/03-context-en-scope.md) en het
[C4-model](../architectuur/c4-model.md) (`mise run likec4:start` voor de interactieve versie).

## 3. Componenten

Twee containers, één monorepo:

| Onderdeel | Wat | Waar |
|---|---|---|
| Backend | Kotlin/Spring Boot, GraphQL naar de frontend, REST-clients naar bronnen, BFF voor inloggen | `backend/` |
| Frontend | React/TypeScript, pnpm-workspace met `@nl-portal/*`-packages en twee apps | `frontend/` ([eigen pagina](./walkthrough-frontend.md)) |
| Lokale stack | Keycloak, ZGW-componenten en demodata in Docker Compose | `docker-compose/` |
| Documentatie | Deze VitePress-site | `site/` |

**Backend-modules** (`backend/settings.gradle.kts`; het volledige overzicht staat in
[arc42 hoofdstuk 5](../architectuur/arc42/05-bouwblokkenzicht.md)):

- `core`: gedeelde bouwstenen, configuratie, beveiligingsbasis, feature flags. Elke module hangt hierop.
- `graphql`: het externe contract naar de frontend.
- `zgw/*`: één module per ZGW-bron (`zaken`, `zaken-api`, `catalogi-api`, `documenten-api`, `besluiten`,
  `taak`, `berichten`, `openklant`, `openproduct`, ...).
- `bff-authentication`: de BFF-login (ADR 0022); alleen `app` neemt hem op.
- `portal-authentication`: het identiteitsmodel dat alle modules lezen. `machtigingsbereik`: de afbakening van types per machtiging.
- `haalcentraal-brp`, `kvk`, `payment-direct`, `product`, `form`: overige bronnen en functies.
- `app` is het te leveren geheel; de dev-omgeving is dezelfde app met een dev-flagbestand.
- `configuratie-referentie`: KSP-processor die de KDoc van de configuratieklassen leest en `backend/schema/referentie.json` schrijft (ADR 0038); alleen buildtijd, niet in de runtime van `core`.
- `architecture-test`: de regels die de structuur bewaken (zie "Principes").

Een module heeft doorgaans twee kanten: een `*-api`-module met client, domein en service naar de bron, en een
module met de GraphQL-ingang. Voorbeeld in de slice hieronder: `zaken-api` (praat met de bronnen, via de
`ZaakBron`-seam) en `zaken` (biedt de GraphQL-query).

## 4. Techniek

| Gebied | Keuze | Meer weten |
|---|---|---|
| Taal en runtime | Kotlin, Java 25, Spring Boot (WebFlux, coroutines: `suspend fun`) | [backend/README.md](https://github.com/pinkroccade/nl-portal/blob/main/backend/README.md) |
| Contract naar frontend | GraphQL (Spring for GraphQL: `@Controller`, `@QueryMapping`, `@SchemaMapping`) | [arc42 4.4](../architectuur/arc42/04-oplossingsstrategie.md) |
| Authenticatie | Backend als enige OIDC-client (BFF), sessie in Redis, cookies, CSRF. `/graphql` is permitAll: de `PortalAuthentication`-parameter op een resolver is de authenticatiecontrole (bewaakt door `AuthenticatieParameterRegels`) | [arc42 8.1](../architectuur/arc42/08-dwarsdoorsnede-concepten.md), [ADR 0022](./adr/0022-backend-for-frontend-als-authenticatiepatroon.md) |
| Feature flags | OpenFeature | [ADR 0014](./adr/0014-feature-flags-via-openfeature.md) |
| Multi-tenant | Gedeelde runtime met cellen, configuratie via bestanden | [ADR 0021](./adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md), [ADR 0016](./adr/0016-stateless-configuratie-en-thema-via-bestanden.md) |
| Build en taken | Gradle voor de backend, pnpm voor de frontend, `mise run <taak>` voor alles | [AGENTS.md](https://github.com/pinkroccade/nl-portal/blob/main/AGENTS.md) |
| Kwaliteit | ktlint/Spotless, ESLint, Sonar, mutation testing op `backend/core`, SBOM en kwetsbaarheidsscans | [arc42 8.5 en 8.6](../architectuur/arc42/08-dwarsdoorsnede-concepten.md), [ADR 0005](./adr/0005-build-test-gates.md) |

## 5. Principes

De architectuur wordt aan vijftien genummerde principes (P-01 t/m P-15) getoetst; elk principe heeft een
bron en een controle. Zie het [principeregister](../architectuur/principes.md) en
[ADR 0023](./adr/0023-architectuurprincipes-en-toetsing.md). De vijf die je het eerst tegenkomt:

- **Gegevens blijven bij de bron** (P-06) en **alleen de gegevens die nodig zijn** (P-05): geen eigen kopie
  van zaakdata, geen persistente opslag. De enige uitzondering is de vluchtige catalogus-cache, die alleen
  catalogusobjecten bewaart (zie [arc42 8.10](../architectuur/arc42/08-dwarsdoorsnede-concepten.md#zaakbronnen-samenvoegen-en-foutgedrag)).
- **Tokens en geheimen verlaten de server niet** (P-02): de browser heeft alleen cookies, nooit een token.
- **De kern hangt niet af van een module** (P-08) en **onbereikbaar wie geen recht heeft** (P-07): lagen
  (kern, gedeelde infrastructuur, functionaliteit, applicatie) en per module aan of uit te zetten.
- **Open standaarden** (P-09), **toegankelijk volgens WCAG 2.2 AA** (P-11).
- **Elke bewering in de documentatie is getest of gegenereerd** (P-13).

De principes zijn geen tekst alleen: de ArchUnit-regels in `backend/architecture-test` laten de build falen
als de laagindeling, HTTP-client-regels of identiteitsregels worden geschonden. Draai ze met
`mise run arch-check`.

Taal: de domeintaal staat in [GLOSSARY.md](https://github.com/pinkroccade/nl-portal/blob/main/GLOSSARY.md).
Documentatie, commitberichten en ADR's schrijf je in het Nederlands.

## 6. De codebase navigeren

### Waar zoek je wat

| Je zoekt... | Kijk in |
|---|---|
| Wat de portal kan (per functie, met ingang en status) | [arc42 5.5](../architectuur/arc42/05-bouwblokkenzicht.md), gegenereerd uit `docs/capabilities.yaml` |
| Een GraphQL-query of -mutatie | `@QueryMapping`/`@SchemaMapping` in de `*Query`/`*Mutation`-klassen van een `zgw/*`-module |
| Hoe een bron wordt aangeroepen | de `*-api`-module: `client/`, `service/`, `domain/` |
| Regels over structuur en lagen | `backend/architecture-test` |
| Waarom een keuze is gemaakt | [ADR's](./adr/index.md), daarna arc42 hoofdstuk 4 en 9 |
| Wat een term betekent | [GLOSSARY.md](https://github.com/pinkroccade/nl-portal/blob/main/GLOSSARY.md) |
| Welke taken er zijn | `mise tasks` |

### Voorbeeldslice: het zaken-overzicht

Volg één functie van scherm tot bron:

1. **Frontend:** `CasesPage` (`frontend/packages/user-interface/src/pages/CasesPage.tsx`) toont alleen; de hook
   `useZakenLijst` (`frontend/packages/user-interface/src/hooks/useZakenLijst.ts`) roept
   `useModuleQuery("zaken", GetZakenDocument, ...)` aan, één keer voor open en één keer voor afgesloten zaken.
2. **Query:** de definitie staat in `frontend/packages/api/src/queries/get-zaken.ts`; de typed hooks en het
   fragment `ZaakLijstItem` worden gegenereerd (`pnpm codegen`).
3. **Contract:** op de backend vangt `ZaakQuery.getZaken` (`backend/zgw/zaken/.../graphql/ZaakQuery.kt`) dit
   op, met de ingelogde `PortalAuthentication` als argument. De klasse draagt `@ModuleEndpoint("zaken")`:
   een module kan per tenant uit staan (permissie-flag, fail-closed; zie het
   [module-gate-patroon](./workflows/module-gate-patroon.md) en
   [ADR 0026](./adr/0026-least-functionality-in-een-gedeelde-runtime.md), *Geaccepteerd*).
4. **Samenvoegen en bronaanroep:** `ZaakQuery.getZaken` geeft het verzoek door aan `ZakenLijst`
   (`backend/zgw/zaken-api/.../service/ZakenLijst.kt`). Die vraagt elke bron van de tenant om zaken via `ZaakBronnen.alle()`
   (`.../service/ZaakBronnen.kt`), de hoofdbron eerst. Elke bron is een `ZaakBron`; de ZGW-implementatie `ZgwZaakBron.zakenTot`
   (`.../service/ZgwZaakBron.kt`) bouwt het zoekverzoek en vraagt de Zaken API van die bron, binnen de deadline van die bron.
   Wat de inwoner van een bron mag zien, bepaalt `ZaakToegang` (`.../service/ZaakToegang.kt`): bereik, gevraagde zaaktypen,
   uitgesloten zaaktypen en bronorganisatie, per bron. Een bron die faalt, komt in `ontbrekendeBronnen`; de rest van de lijst
   blijft staan. De bronnen en hun instellingen komen uit `modules.zaken` (`ZakenConfiguratie` in `.../client/ZakenConfiguratie.kt`).
5. **Aanvullende velden:** velden als `status`, `documenten`, `zaaktype`, `resultaat`, `statussen` en `besluiten` zijn
   `@SchemaMapping`-methoden op `ZaakQuery` die pas draaien als de frontend ze opvraagt. Ze gaan naar de bron van de
   ouder-zaak (`zaakBronnen.vanBron(zaak)`). Het veld `bron` geeft de sleutel en het bronlabel in de taal van de
   aanvraag, nooit de systeemnaam. Catalogusobjecten gaan via `CatalogusCache` (`.../service/CatalogusCache.kt`).
6. **Detail en download:** `getZaak(id, bron)` en de route `/zakenapi/zaakdocument/<bron>/<id>/content` lossen de bron op
   via `ZaakBronnen.bronOfHoofdbron`; zonder bron geldt de hoofdbron. Een onbekende bronsleutel en een zaak zonder toegang geven
   dezelfde weigering (`GEEN_TOEGANG`), en de bron wordt dan niet aangeroepen.
7. **Test:** `ZaakQueryIT` (integratie) en `ZakenModuleGateIT` (module aan/uit) in `backend/zgw/zaken/src/test`. De
   samenvoeging en de toegang per bron testen `ZakenLijstTest`, `ZaakBronnenTest` en `ZaakToegangTest` in
   `backend/zgw/zaken-api/src/test`.

Een nieuwe functie die een ZGW-bron raakt, volgt vandaag dit patroon: kopieer de vorm van een vergelijkbare
module ([arc42 8.2](../architectuur/arc42/08-dwarsdoorsnede-concepten.md)). Alle modules gebruiken één gedeelde
koppelingsclient (`KoppelingClient` in `core.koppeling`, [arc42 8.9](../architectuur/arc42/08-dwarsdoorsnede-concepten.md#89-tenantscheiding-en-configuratiemodel)).
De pager, de paginalimiet, de modulestatus en de foutvorm zitten in core: een nieuwe bron bouwt die niet na
([ADR 0030](./adr/0030-koppelingen-een-implementatie-per-gedrag.md), *Geaccepteerd*; de blauwdruk staat in
[nieuwe koppeling](./workflows/nieuwe-koppeling.md#wat-core-voor-je-doet)).

### Een tweede ingang: structuur lezen met tooling

- `mise run likec4:start`: de C4-diagrammen.
- `mise run docs:dev`: deze site lokaal.
- `mise run arch-check`: laat zien welke regels de structuur bewaken en wat ze afdwingen.

## 7. Lokaal draaien en testen

```shell
mise run dev:diensten            # Keycloak en ZGW-componenten in Docker, zonder app-containers
mise run build                   # backend en frontend bouwen
mise run test                    # unit tests, ArchUnit inbegrepen
mise run lint                    # ktlint, ESLint, Stylelint, typecheck, Prettier, workflows
```

Daarna backend (`./gradlew :app:bootRun` in `backend/`) en frontend (`pnpm dev` in `frontend/`) uit je IDE.
Integratietests (`mise run backend:integration-test`) vragen Docker. De volledige werkwijze, branchregels en
de definitie van "klaar" staan in [AGENTS.md](https://github.com/pinkroccade/nl-portal/blob/main/AGENTS.md)
en [CONTRIBUTING.md](https://github.com/pinkroccade/nl-portal/blob/main/CONTRIBUTING.md). Nieuwe
functionaliteit begint bij [spec-driven development](./workflows/spec-driven-development.md).

## Open punten

Doelen of keuzes die nergens zijn vastgelegd en die je in een gesprek met de architect of product owner wilt
afstemmen voordat je erop bouwt:

1. **Rolverdeling `zaken` en `zaken-api`:** de splitsing in een GraphQL-module en een bronmodule volgt een
   patroon, maar het doel (bijvoorbeeld losse uitschakelbaarheid per module) is niet als principe
   vastgelegd. Is de splitsing bedoeld voor elke ZGW-bron?
2. **Consolidatie van de ZGW-clients:** [ADR 0002](./adr/0002-zgw-client-consolidation.md) staat op *In
   uitvoering*, maar welke modules al zijn omgezet staat niet op één plek. Waar volg je de voortgang?
3. **Foutafhandeling van GraphQL:** arc42 8.3 meldt dat een gedeeld foutpatroon (foutcodes, vertaalbare
   meldingen) niet is geverifieerd.
4. **Gemeentespecifieke uitbreiding:** hoe een gemeente eigen functionaliteit toevoegt zonder de kern te
   forken, is niet als route beschreven.
