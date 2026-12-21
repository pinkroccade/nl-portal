# Blauwdruk: een nieuwe koppeling bouwen

Zo bouw je een nieuwe module met een externe bron (een leverancier-API, een register) in NL Portal. De blauwdruk komt uit epic
[#616](https://github.com/pinkroccade/nl-portal/issues/616), de module `afval` (Diftar): die is de **referentie-implementatie**. Er is
geen generator en geen abstractie voor; je kopieert de vorm van `afval` en past hem aan. Ticket
[#937](https://github.com/pinkroccade/nl-portal/issues/937).

Sluit je alleen een extra bron aan op een scherm dat al een bron heeft (zoals een volgende zaakbron), gebruik dan [een volgende zaakbron aansluiten](./tweede-bron-op-bestaand-scherm.md) in plaats van deze pagina.

Lees eerst [spec-driven development](./spec-driven-development.md) (de werkwijze), [de epic-werkwijze](./epic-werkwijze.md) (hoe tickets
via een integratiebranch naar `main` gaan) en [het module-flag-patroon](./module-gate-patroon.md). Deze pagina vult aan met wat bij een
nieuwe koppeling erbij komt: de registratiechecklist, de opbouw per laag, de tests, het toggle-patroon en de verdeling over de tickets.

::: tip Referentie
`afval` bestaat uit de backendmodule [`backend/afval`](https://github.com/pinkroccade/nl-portal/tree/main/backend/afval), de pagina
`AfvalPage` in `frontend/packages/user-interface`, de uitleg [Afval (Diftar)](../../architectuur/integraties/afval.md), het
[threat model](../../architectuur/integraties/afval-threat-model.md) en de [verwerkingsinvoer](../../compliance/verwerkingsregister/afval.md).
Zoek op de naam `afval` om elk registratiepunt hieronder terug te vinden.
:::

## De opbouw: vier lagen

Elke laag heeft één taak en één soort test. Een laag kent alleen de laag eronder.

| Laag | Wat erin zit | Voorbeeld in `afval` | Test |
|---|---|---|---|
| Client | Eén klasse per bron-API op `KoppelingClient` uit `core/koppeling`: URL, authenticatie en de vertaling van het antwoord naar eigen typen. Paginering, limiet, modulestatus en foutvorm komen uit core en bouw je niet na (zie [Wat core voor je doet](#wat-core-voor-je-doet)). Geen beleid. | `DiftarClient` | Unit met `MockWebServer`: antwoorden, de vorm van een pagina, fouten, host-binding van `next`-links |
| Service | Het beleid en de beveiligingsregels: welke gegevens, voor wie, welke periode. Hier staat wat de bron zelf niet afdwingt. Geen HTTP, geen GraphQL. | `AfvalService` | Unit (TDD) met testdoubles voor de client; elke weigering heeft een eigen test |
| GraphQL | Een dunne `@Controller` met `@ModuleEndpoint("<module>")`: argumenten in, service aanroepen, vaste fouten terug. | `AfvalQuery` | Unit voor de mapping; integratietest (`*IT`) op de applicatiegrens met flag aan, uit en een tweede tenant |
| Pagina | Eén pagina in `frontend/packages/user-interface`, een query in `packages/api`, vertalingen, route en menu-item. Bestaande componenten en design-tokens. | `AfvalPage`, `get-afval-verbruik.ts` | Vitest met axe; Playwright tegen de mock |

Vaste regels die uit `afval` kwamen:

- **Beveiliging zit in de service, niet in de bron.** Controleert de bron niet voor wie ze antwoordt, dan bestaat de regel alleen in de service.
  De query heeft dan geen argument voor adres, BSN of id; die komen uit de sessie of uit een andere bron (bij `afval`: de BRP).
- **Geen persoonsgegevens in logs, `toString` en foutmeldingen.** Een weigering heeft een vaste melding en een vaste code (`BekendeFout`).
- **Een fout van de bron is nooit een lege lijst.** Het is `KOPPELING_FOUT` voor de inwoner; de fijne oorzaak staat in de log en de modulestatus.
- **Een lijst die stil te kort kan zijn, is nooit een volledige lijst** (P-17). Een afgekapte lijst is een fout of een bewust gemarkeerd deel.
- **Fail-closed.** Zonder tenant, zonder koppeling of bij een flag die niet te evalueren is, weigert de module.
- **De app bewaart niets** tenzij het threat model en het verwerkingsregister dat benoemen.

## Wat core voor je doet

Gedrag dat elke koppeling deelt, staat één keer in `core/koppeling` (P-16, [ADR 0030](../adr/0030-koppelingen-een-implementatie-per-gedrag.md)).
Een module kiest en configureert dat gedrag; hij bouwt het niet na. Bouw dus geen eigen paginalus, geen eigen limiet, geen eigen
`ResultPage` en geen eigen foutbody.

### Paginering

- **Alles nodig:** `KoppelingClient.getAllPages` (of de extensie `getAllPages<T>`). Die gooit bij een afgekapte lijst een fout van het
  faalbeleid (soort `PAGINA_LIMIET`); de aanroeper vangt die fout niet.
- **Bewust de eerste N:** `getPagesTotGrens` of `pagesTotGrensOfNull` geeft een `BegrensdeLijst`: `Volledig(items)` of
  `Afgekapt(items, limiet)`. Een `Afgekapt` lees je nooit als volledige lijst. Neem hij over, dan krijgt de inwoner een melding
  "onvolledig" (P-17). `DiftarClient` vertaalt een `Afgekapt` naar `DiftarUitkomst.Afgekapt`.
- **Een bron die alleen op het adres zoekt:** `pagesTotGrensOfNull` geeft `null` als de bron de lijst niet kent (een 404 of een leeg
  antwoord op de eerste pagina). Op een latere pagina is dat een fout: de lijst verdween halverwege.
- **De pager** (`KoppelingClient.pagesTotGrens`) roept je callback per pagina aan. Je levert de vorm van een pagina (`Pagina<T>`,
  of `ResultPage<T>` voor de ZGW-vorm) en hoe de volgende pagina wordt opgehaald. Een `next`-URL volg je via de client; de
  host-binding is dan al afgedwongen.
- **De limiet** is een veiligheidsgrens van core: standaard `MAX_PAGINAS` (100 pagina's). Per aanroep mag je een lagere grens
  meegeven (`maxPaginas`; `afval` gebruikt 10). Een bereikte limiet is geen storing van de bron: hij telt niet voor de
  circuit breaker en legt geen modulestatus vast.

### Modulestatus

- Je roept `recordSuccess` of `recordFailure` nooit zelf aan. `KoppelingClient` legt elke aanroep vast, onder de sleutel
  (OIN, module, koppelingsnaam). De module is de eerste parameter van `KoppelingRegister.current(module)`.
- `KoppelingRegister.current` legt `NOT_CONFIGURED` vast als de koppeling van de tenant ontbreekt.
- Een 4xx van de bron (behalve 401 en 403) is *bereikbaar*. Een 401 of 403 is `TOEGANG_GEWEIGERD`. Netwerk, time-out, 5xx, een
  onbruikbaar antwoord en een open circuit breaker zijn `UNREACHABLE`.
- Het beheer leest de stand op het beheerendpoint; zie [beheer modulestatus](../../hosting-en-configuratie/beheer-modulestatus.md).
  Een module zonder enige aanroep heeft de stand `UNKNOWN`; dat is geen storing.

### Twee lagen foutcode

- **De inwoner** krijgt één code, `KOPPELING_FOUT`, voor alles waarbij de bron niet bruikbaar is. Dat geldt ook voor een
  gatewayfout en een geweigerde machine-identiteit. In GraphQL is dat `extensions.code`; in REST een 502 met dezelfde code.
- **De beheerder** vindt de fijne oorzaak in de log en in de modulestatus, via het `correlatieId`. De soorten staan in
  `KoppelingFoutsoort` (bijvoorbeeld `TOEGANG_GEWEIGERD`, `TIMEOUT`, `HOST_BINDING`, `PAGINA_LIMIET`, `CIRCUIT_OPEN`).
  De oorzaak komt nooit in het antwoord en nooit in de browser.

### Een bron-401 of -403 is geen sessiefout

Alleen de eigen sessie van de inwoner levert HTTP 401. Een weigering door de bron (401 of 403 op de machine-identiteit van de
koppeling) geeft een `KoppelingException` van soort `TOEGANG_GEWEIGERD`, en de inwoner krijgt `KOPPELING_FOUT`. Een 401 van de
bron mag nooit de frontend bereiken als "sessie verlopen". Een `ResponseStatusException` met 401 in een client is dus geen
optie. ([ADR 0030](../adr/0030-koppelingen-een-implementatie-per-gedrag.md), besluit 5.)

### REST-fouten als problem+json

Een REST-fout is `application/problem+json` volgens RFC 9457, met `code` en `correlatieId` als extension members
([ADR 0031](../adr/0031-rest-fouten-als-problem-json.md), *Geaccepteerd*). Erf van `RestFaalbeleid` en geef geen eigen foutbody:
`RestProbleem.probleem(...)` bouwt het antwoord. `RestFaalbeleidTest` in `core` toetst het contract.

### De aanroeper vangt nooit een KoppelingException

Een `KoppelingException` vangt alleen core, in de hulpfuncties van het faalbeleid (`nietGevondenAlsNull`,
`lijstZonderMislukteBronnen`). Een service of controller laat hem doorlopen naar de foutafhandelaar.

### Wat bytecode afdwingt

| Regel | Bewaakt |
|---|---|
| `HttpClientRules.noOwnWebClient` | Geen eigen `WebClient` buiten `core.koppeling` |
| `HttpClientRules.noStoredKoppelingClient` | Een `KoppelingClient` wordt niet in een veld bewaard |
| `PagineringRegels.geenEigenResultPage` | Geen tweede `ResultPage` buiten core |
| `PagineringRegels.nextAlleenInCore` | Een `next`-link wordt alleen in core gelezen |
| `PagineringRegels.geenItemsVanAfgekapteLijst` | De items van een `Afgekapt` worden niet als volledige lijst gelezen |
| `PagineringRegels.resultsAlleenViaHelper` | `ResultPage.results` buiten core alleen via `gebruikerPagineert()` of `bewustEerstePagina()` (bewust één pagina) |
| `ModuleStatusRegels.alleenCoreLegtStatusVast` | `record*` op het modulestatusregister alleen in core |
| `KoppelingBronnenTest` (`KoppelingBronnen`) | Elke modulenaam in `register.current(module, ..)` staat in `ModuleFlag.bronnen`, en elke bron daar wordt vastgelegd; een niet te herleiden eerste argument faalt |
| `FaalbeleidRegels.noCatchOfKoppelingException` | Geen catch van `KoppelingException` buiten core |
| `FaalbeleidRegels.noResponseStatusExceptionInServices` | Geen `ResponseStatusException` in een service |

Elke regel met een ratchet-lijst mag alleen korter worden; een nieuwe overtreder faalt de build. Wat bytecode niet ziet, blijft
een reviewpunt: of een interface diep genoeg is, en of een gekozen `gebruikerPagineert()` of `bewustEerstePagina()` bij de aanroep past (P-17). Het
koppelingsgedrag staat ook in [principes P-16 en P-17](../../architectuur/principes.md).

## Het toggle-patroon

Twee soorten flags, zoals in [ADR 0020](../adr/0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md):

| Soort | Sleutel | Waarvoor | Standaard |
|---|---|---|---|
| `permission` | `permission.<module>.enabled` | De module per tenant aan- of uitzetten. Eén `ModuleFlag` met `requires` (vereiste modules), `koppelingen` en eventueel `moduleConfiguratie`. | uit |
| `ops` | `ops.<module>.<gedrag>` | Een gedragsverschil per leverancier of een noodrem, bijvoorbeeld `ops.afval.zoeken-op-verblijfsobject` (zoeken op adresvelden of op het verblijfsobject-id). | uit |

- Een `ops`-toggle kiest tussen twee uitkomsten en heeft **geen stille terugval**: ontbreekt wat de gekozen route nodig heeft, dan volgt een weigering.
- Evalueer de toggle één keer per aanroep, met de context van de tenant van het request. Kan hij niet worden geëvalueerd, dan staat hij uit.
- Zet geen `@ConditionalOnProperty` op de autoconfiguratie: de beans van de module zijn er altijd, de gate beslist.

## Registratiechecklist

Een nieuwe module is pas klaar als ze op al deze plaatsen staat. Een deel faalt de build of een test als je het vergeet (genoteerd als *bewaakt*);
de rest zie je alleen bij de review, dus loop de lijst af. De volgorde volgt het skelet-ticket; de rest komt bij het ticket dat de laag bouwt.

### Backend

- [ ] **Gradle.** `backend/settings.gradle.kts` (`include`), `backend/app/build.gradle.kts` (`implementation(project(":<module>"))`),
  en `backend/<module>/build.gradle.kts` met `gradle.properties`. Een module op `KoppelingClient` volgt de bestaande modules.
- [ ] **Autoconfiguratie.** `<Module>AutoConfiguration` en de regel in `META-INF/spring/…AutoConfiguration.imports`. Heeft de module een
  eigen `modules.<naam>`-configuratie: ook de `TenantModuleConfiguratie` in `META-INF/services/`.
- [ ] **`ModuleFlag`.** `<MODULE>_MODULE` met `requires`, `koppelingen`, `moduleConfiguratie` en `bronnen`: de modulenamen waaronder je koppelingen hun status vastleggen (het eerste argument van `register.current(module, ..)`), want de frontend leest de gezondheid van de module alleen via die bronnen. Een module zonder koppeling met een bron zegt dat met `zonderBronnen = true`. Als bean geregistreerd. *Bewaakt* door de autoconfiguratietest van de module (schrijf die als eerste test), de `ModuleGate`-regels, het opstarten (`ModuleFlagControle`: lege `bronnen` zonder `zonderBronnen` laat de app niet starten) en `KoppelingBronnenTest` in `arch-check` (een vergeten of dode bron faalt de build). Gebruik in `register.current` een `const val` of een tekst als eerste argument; de test leest de bronbestanden en kan een berekende naam niet herleiden.
- [ ] **`ModuleLayers`.** Een `ModuleMapping` in `backend/architecture-test/…/ModuleLayers.kt` met laag (`FEATURE`) en één zin over wat de module doet.
  *Bewaakt* door ArchUnit (`mise run arch-check`).
- [ ] **`TestBeans`.** Definieer in de tests van de module geen eigen `TenantDirectory`, `GeheimenBron` of `VasteTenantWebFilter`; gebruik de
  testfixtures van `core` (`TestTenants`, `EenTenantTestConfiguratie`, `ModuleFlagBestand`). Een overtreder komt niet op `BEKENDE_OVERTREDERS`
  (`TestBeans.kt`). *Bewaakt.*
- [ ] **Flags.** `permission.<module>.enabled` (en elke `ops.*`) in `backend/core/src/main/resources/feature-flags/default.flagd.json` (uit),
  en in de flagbestanden van compose: `docker-compose/imports/flags/nl-portal.flagd.json`, `nl-portal.dev.flagd.json` en `nl-portal.demo.flagd.json`.
- [ ] **Tenantbestand.** `koppelingen.<naam>` in de voorbeeldtenant (`docker-compose/imports/tenants/…yaml`) en, voor een eigen `modules.<naam>`, het
  JSON-schema `backend/schema/tenant.schema.json` met `additionalProperties: false`. Schrijf de KDoc van de configuratieklasse:
  `/** … */` direct boven elk constructorveld, geen `@property` in de klasse-KDoc. De standaardwaarde schrijf je alleen in de code (`val x: Duration = …`): de generator leest haar uit de klasse en zet haar in
  de referentie, het schema en de tabel (ADR 0038 besluit 2). Geen standaard af te leiden (`null`, een nest, afhankelijk van een ander veld, `@NietErfbaar`)? Dan
  zegt de KDoc wat weglaten geeft. Houd de klasse bouwbaar met alleen de verplichte velden en haal een standaard niet uit de omgeving. Draai daarna `mise run backend:tenant-schema` (die draait eerst `backend:referentie`) en
  commit `backend/schema/referentie.json` en `backend/schema/tenant.schema.json`. Draai `mise run docs:referentie` en commit de bijgewerkte tabel in
  [de veldreferentie](../../hosting-en-configuratie/tenantbestand-referentie.md); `docs:referentie-check` en de scripts-test (`scripts:test`) falen in CI anders. Bewerk die
  pagina niet met de hand. De pariteitstest onder `backend/core/src/test/resources/tenantbestand-pariteit/` houdt het schema en de
  bestanden gelijk.
- [ ] **Foutcodes.** Een enum die `BekendeFout` implementeert en de regel in `backend/architecture-test/src/test/resources/foutcodes.snapshot`;
  de frontend krijgt dezelfde codes in `fout-taxonomie.ts`. *Bewaakt* door `Foutcodes`/`FoutcodesProofTest` (ADR 0028).
- [ ] **GraphQL-schema.** `backend/<module>/src/main/resources/graphql/schema.graphqls`, en de testkopie onder `src/test/resources/graphql/` als de
  module een eigen `*IT` heeft. Draai daarna de frontendcodegen (`mise run frontend:codegen`); `frontend:codegen-check` zit in `mise run lint` en faalt bij verouderde gegenereerde bestanden.
- [ ] **CI.** Draait de epic op een integratiebranch: zet die in `on.pull_request.branches` van `.github/workflows/ci.yml` en haal hem weg vóór
  de merge naar `main` (zie de [epic-werkwijze](./epic-werkwijze.md#2-branches-en-de-ci-poort)).

### Een bestaande module uitbreiden

- [ ] Begin met stap 0 "Eerst de bestaande module": analyse en voorlopers vóór de nieuwe code, zie [een volgende zaakbron aansluiten](./tweede-bron-op-bestaand-scherm.md#0-eerst-de-bestaande-module).
- [ ] Heeft de koppeling gegevens van een andere module nodig (afval: het woonadres uit `haalcentraal-brp`), breid dan de service van die module uit
  met een eigen typen en een eigen test, in plaats van de bron zelf te bevragen. Zo blijft één module eigenaar van één bron.

### Frontend

- [ ] **Query** in `frontend/packages/api/src/queries/`, geëxporteerd in `src/index.ts`; gegenereerde typen via de codegen.
- [ ] **Pad, route en menu.** `frontend/packages/app/src/constants/paths.ts`, `routes.tsx` (met `ModuleGate module="<module>"`) en `menu-items.tsx` met
  `module: "<module>"`. Een pagina die alleen voor een burger is, krijgt `alleenBurger`. De frontend volgt `modules.<module>.enabled` uit
  `GET /api/public/frontend`.
- [ ] **Vertalingen.** `nl-nl.ts` en `en-gb.ts` in `packages/localization`, inclusief de broodkruimel (`breadcrumb.<module>`).
- [ ] **Testinrichting.** `providers/TestProvider.tsx`, `setupTests.ts` en de mock-data en -pagina onder `tests/mock/`, allemaal in `frontend/packages/user-interface/src/`. Werk het
  bundelbudget (`frontend/bundelbudget.json`) bij als de pagina het overschrijdt.
- [ ] **Foutmeldingen** volgens [ADR 0028](../adr/0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md) en de Skill `frontend-slice`.

### Architectuur en documentatie

- [ ] **`docs/capabilities.yaml`**: een capability met `modules`, `bewijs` en de GraphQL-operaties. Draai daarna `mise run docs:capabilities`; dat
  genereert de tabel in arc42 hoofdstuk 5 en `site/likec4/capabilities.generated.c4`. Staat het pad van de module nog niet in
  `scripts/generate-capabilities-docs.mjs`, voeg het daar toe. `mise run docs:capabilities-check` bewaakt dit.
- [ ] **`docs/tenancy-baseline.yaml`**: een regel voor de module (omvang, risico, toelichting, signalen).
- [ ] **likec4**: `site/likec4/components.c4` en `model.c4` voor de module en de externe bron; valideer met `mise run likec4:validate`.
  De PlantUML-modulekaart `site/architectuur/img/plantuml/modules.puml` (en de gegenereerde `.svg`) hoort erbij; raakt de module de frontend, dan ook `frontend.puml`.
- [ ] **arc42**: hoofdstuk 5 (bouwblok in de lijst) en hoofdstuk 8 (foutcodes, flags) in `site/architectuur/arc42/`.
- [ ] **[`feature-flags.md`](../../hosting-en-configuratie/feature-flags.md)**: de afhankelijkheid in de tabel van `requires` en de toelichting per module; de flagtabel zelf komt uit de `metadata` in `default.flagd.json` (`mise run docs:flags`).
- [ ] **GLOSSARY.md**: de domeintermen, vóór de code (via `domain-modeling`).
- [ ] **Integratiepagina** in `site/architectuur/integraties/<module>.md` voor de informatieadviseur, met de keten, de gegevens per bron en de fouten.
- [ ] **Threat model** `site/architectuur/integraties/<module>-threat-model.md` volgens het [werkblad](./threat-model-template.md), vóór het skelet.
- [ ] **Verwerkingsregister**: `site/compliance/verwerkingsregister/<module>.md` en de regel in `verwerkingsregister/index.md` (alleen bij persoonsgegevens, en dan altijd); controleer ook de verwijzing in `site/compliance/index.md`.
- [ ] **ADR** alleen als de module een besluit neemt dat moeilijk terug te draaien is (zie het [ADR-index](../adr/index.md)).
- [ ] **[Walkthrough](../walkthrough.md)** en `site/architectuur/patronen/index.md` als de module daar een regel verdient.

### Lokaal, compose en mock

- [ ] **Mock** van de bron als container in `docker-compose/compose.yaml` onder een eigen profiel (bij afval `afval`), met een gepind image
  (tag en digest). Het profiel hoort ook bij `dev:diensten` in `mise.toml` en bij `compose.demo.yaml`.
- [ ] **Testpersonen** die op de gegevens van de mock passen (bij afval de BRP-testpersonen in
  `docker-compose/imports/haalcentraal/personen-test-data.json`), met een tabel in `docker-compose/README.md`: wie, welk scenario, welk adres.
- [ ] **E2E**: Playwright-test in `frontend/packages/e2e/tests/`, extra mount en profielen in `docker-compose/compose.e2e.yaml`, en een
  inlogfunctie als de testpersonen dat nodig hebben. Zie [E2E-suite](./e2e-tenants.md). Nieuwe inlogpersonen komen in
  `keycloak/realm-template/ontwikkeling/digid-sim.json`. Let op: de e2e voor afval is ticket #934 en stond bij het schrijven nog in een open PR; neem de
  paden over uit die PR (`docker-compose/compose.e2e.yaml`, `frontend/packages/e2e/tests/afval.spec.ts`) zodra hij is gemerged.

### Verbruikers buiten de module

De checklist hierboven noemt de plekken van de module zelf. Een koppeling wordt ook gelezen door plekken buiten de module;
die vangt de checklist niet vanzelf. Loop ook deze lijst af. De gaten komen uit epic [#616](https://github.com/pinkroccade/nl-portal/issues/616).

- [ ] **Foutcode.** Een code uit `backend/architecture-test/src/test/resources/foutcodes.snapshot` heeft een uitkomst in `FOUTCODE_UITKOMST`
  in `frontend/packages/api/src/contexts/fout-taxonomie.ts`. Een code zonder uitkomst valt stil terug op `onverwacht`;
  `fout-taxonomie.test.ts` bewaakt dat elke code uit het snapshot erin staat. De meldingen in `frontend/packages/localization/src/i18n/messages/nl-nl.ts`
  en `en-gb.ts` bewaakt `sleutelpariteit.test.ts` op sleutels en lege teksten; dat een tekst in de juiste taal staat, controleert de review.
- [ ] **Koppeling in het compose-tenantbestand.** De voorbeeldtenant `docker-compose/imports/tenants/00000099000000000001.yaml` heeft een golden
  bestand, `backend/core/src/test/resources/tenantbestand-pariteit/echt/compose-bosrand.json`. Werk dat mee; `TenantFileParityTest` (Kotlin)
  en `scripts/lib/tenantbestand-pariteit.test.mjs` vergelijken beide de waarden. *Bewaakt.*
- [ ] **Modulekaart als SVG.** `mise run arch:diagram` schrijft de PlantUML-bestanden (`site/architectuur/img/plantuml/modules.puml`);
  `mise run arch:diagram:render` maakt daar de SVG van, en dat vraagt Docker. Draai dat op een machine met Docker en commit de `.svg` mee.
- [ ] **Copyright-kop.** Een nieuw bronbestand krijgt de PinkRoccade-kop volgens [ADR 0015](../adr/0015-copyright-headers-pink-edition.md).
  `mise run copyright:fix` zet hem neer; `copyright:check`, onderdeel van `mise run lint`, faalt zonder kop. *Bewaakt.*

`mise-tasks/agent/fanout.json` bewaakt deze lijst voor uitbesteed werk (uit [#1050](https://github.com/pinkroccade/nl-portal/issues/1050),
nog niet gemerged). Een nieuwe verbruiker hoort daar ook in.

## Testaanpak per laag

| Laag | Soort test | Taak | Let op |
|---|---|---|---|
| Client | Unit met `MockWebServer` | `mise run backend:test` | Ook de fouten van de bron en een `next`-link naar een andere host |
| Service | Unit, TDD (`tdd`) | `mise run backend:test` | Een test per weigering en per beveiligingsregel; geen persoonsgegevens in de melding |
| GraphQL | `*IT` op de applicatiegrens | `mise run backend:integration-test` (Docker) | Flag aan, uit, een uitgeschakelde afhankelijkheid en een tweede tenant |
| Architectuur | ArchUnit | `mise run arch-check` | Laag, `@ModuleEndpoint`, testbeans, foutcodes |
| Mutatie | Pitest | `mise run backend:pitest-diff`, daarna `backend:pitest-changed` | Alleen als `backend/core` is gewijzigd |
| Pagina | Vitest met axe | `mise run frontend:test` | Toegankelijkheid hoort in dezelfde test als het gedrag |
| Keten | Playwright tegen de mock | `mise run e2e:test` | De mock bewijst de vorm van het antwoord, niet het gedrag van de echte leverancier |
| Echte leverancier | Handmatige smoketest | acceptatieticket | Staat apart in het plan (bij afval #938 onder #617) |

Voor de pagina, naast het gedrag en de axe-test:

- Tabelkoppen krijgen `head: true` (anders renderen ze als `td`; WCAG 1.3.1). Een gedeelde tabelcomponent die dat zet bestaat nog niet; tot die er is, controleert de test op `th`/`columnheader`.
- Een brede tabel krijgt een benoemd scrollgebied (WCAG 1.3.1 en 1.4.10; [#1013](https://github.com/pinkroccade/nl-portal/issues/1013)).
- Een axe-test vangt dit niet: controleer het met een test die de koppen en het scrollgebied zoekt, en in de review.

Voor een wijziging die de beveiliging raakt: ook `mise run security:*` (zie [security](./security.md)).

## De ticketreeks

Een epic voor een nieuwe koppeling heeft vaste tickets. Kopieer deze lijst in de epic en pas de namen aan. Volg de [epic-werkwijze](./epic-werkwijze.md)
voor integratiebranch, draft-PR's en risicoklassen. Elke ticket-PR is gereviewd voordat hij naar de integratiebranch gaat ([route per ticket](./epic-werkwijze.md#3-route-per-ticket)).

```markdown
## Doel
<wat de inwoner of medewerker straks kan, één alinea; de spec van de bron is leidend>

## Kern van het ontwerp
- Welke gegevens, van wie, waaruit afgeleid (nooit een argument voor adres, BSN of id als de bron niet autoriseert)
- Featuretoggles: `permission.<module>.enabled` en welke `ops.*`
- Wie krijgt het niet (bedrijf, gemachtigde) en welke code geeft dat
- Besluiten die al vaststaan, met link

## Teksten
Vóór de bouw van de pagina afgestemd met de product owner. Een domeinterm die nog niet in `GLOSSARY.md` staat, werk je eerst bij met
`domain-modeling`.

| Onderwerp | Afspraak |
|---|---|
| Aanspreekvorm | je/jouw of u/uw; één keuze voor de hele pagina en de meldingen. Bij afval: je/jouw, na een mockup met u |
| Inwonerterm tegenover domeinterm | Wat de inwoner op het scherm leest tegenover wat het domein heet (bij afval: afvalsoort tegenover fractie) |
| Taal | `nl-nl` en `en-gb` zijn elk volledig in één taal; de sleutelpariteit controleert dat niet, de review wel |

## Tickets
| Ticket | Uitvoerder | Blokkeert op |
|---|---|---|
| Domeintaal (GLOSSARY) | Claude | – |
| Schermontwerp en teksten afstemmen | Claude + product owner | Domeintaal |
| Threat model | Opus | Domeintaal |
| Moduleskelet en registratie | uitbesteden | Domeintaal |
| Client | uitbesteden | Skelet |
| Service (security) | uitbesteden, werkpakket Opus | Threat model, Client |
| GraphQL-queries | uitbesteden | Service |
| Mock in compose | uitbesteden | Skelet |
| Pagina | uitbesteden | Schermontwerp, GraphQL |
| Playwright-e2e | uitbesteden | Mock, Pagina |
| Docs voor de informatieadviseur | uitbesteden, review Opus | Domeintaal, GraphQL, Register |
| Onderdeel verwerkingsregister | uitbesteden | – |
| Docs en registers bijwerken (deze checklist nalopen) | Claude | e2e, docs |
| Acceptatie bij de leverancier | mens | e2e |

Buiten de epic: gemachtigden, verwerkingslog en andere modules in het register krijgen elk een eigen ticket.
```

Wat per ticket vooraf vaststaat:

- **Domeintaal** eerst: de code en de docs gebruiken dezelfde woorden vanaf het begin.
- **Schermontwerp** vóór de pagina; een pagina wordt niet ontworpen terwijl ze gebouwd wordt. De teksten (aanspreekvorm, termen, taal)
  staan in dat ticket, niet in de pagina. Reden: bij afval kwamen drie nazorgtickets over precies die drie punten
  ([#1015](https://github.com/pinkroccade/nl-portal/issues/1015), [#1017](https://github.com/pinkroccade/nl-portal/issues/1017),
  [#1038](https://github.com/pinkroccade/nl-portal/issues/1038)).
- **Threat model** vóór het skelet voor elke nieuwe externe integratie ([spec-driven](./spec-driven-development.md#2-nieuwe-externe-integratie-doorloop-eerst-learn)).
  De regels voor het werkpakket van de service komen uit het threat model. De twee koppelingsvragen in het werkblad
  (doelbinding per gemeente; elke fout een eigen foutcode) beantwoord je ook in het threat model.
- **Skelet** legt alle registratie uit de checklist vast, zodat de volgende tickets alleen code toevoegen.
- **Docs en registers** komen in één ticket aan het eind, met deze checklist als controle.

## Wat je kunt uitbesteden

Volg [uitbesteden](./uitbesteden.md): één module of samenhangende set bestanden, een bestaande mise-taak als test, geen ontwerp- of securitybesluit,
bestanden vooraf te noemen. Bij een nieuwe koppeling betekent dat:

| Uitbesteedbaar (werkpakket) | Regie (Claude of mens) |
|---|---|
| Moduleskelet en registratie, zodra de checklist en de naam vaststaan | Domeintaal, schermontwerp, threat model |
| Client op een vastgelegde spec | De service met de beveiligingsregels: het besluit zit in het threat model, de uitvoering kan worden uitbesteed, het werkpakket schrijft Opus |
| GraphQL-queries en foutcodes | Elke wijziging in `core` die meer modules raakt |
| Mock in compose, pagina op een goedgekeurd ontwerp, e2e | Acceptatie bij de leverancier, privacybeoordeling van het register |
| Documentatie voor de informatieadviseur (met review) | Keuze van de toggles en de rechtenregel (burger, bedrijf, gemachtigde) |

Opus reviewt elke diff die uit een uitbesteding komt.

## Werkwijze in het kort

1. Maak de epic uit het sjabloon hierboven; leg de besluiten in de body vast.
2. Schrijf domeintaal en threat model; stem het scherm en de teksten af.
3. Bouw het skelet met de volledige registratiechecklist; daarna client, service, GraphQL en mock.
4. Bouw de pagina en de e2e tegen de mock.
5. Loop de checklist een laatste keer na (`mise run build`, `test`, `lint`, `arch-check`, `docs:capabilities-check`, `likec4:validate`, `docs:test`).
6. Laat de leverancier de echte API accepteren; leg verschillen met de mock vast in het threat model.
