# 30. Koppelingen: één implementatie per gedrag, een uitkomsttype voor afkapping en twee lagen foutcode

## Status

Geaccepteerd op 2026-12-14 (epic [#1136](https://github.com/pinkroccade/nl-portal/issues/1136)). De eigenaar heeft de afwijkingen onder
"Afwijkingen en spanningen" goedgekeurd. Bouwt voort op [ADR 0003](0003-openproduct-failure-policy.md)
(faalbeleid) en [ADR 0028](0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md) (fouttaxonomie in de frontend), en
hoort bij de principes P-16 en P-17 in het [register](../../architectuur/principes.md).

## Context

Alle uitgaande verkeer loopt via `KoppelingClient` in core. De modules die hem gebruiken doen dezelfde dingen op verschillende
manieren: drie vormen van paginering (waarvan twee met een eigen lus en een eigen limiet), zes eigen kopieën van `ResultPage`,
modulestatus die alleen voor `zaken-api` wordt vastgelegd en foutvertaling naar `ResponseStatusException` in een client. Details
staan in #1136. Een inwoner merkt dat als een lijst die stil te kort is, of als een foutmelding die niet klopt ("sessie
verlopen" terwijl de bron faalt).

Het [onderzoek](../research/architectuurprincipes-standaarden-koppelingen.md) toetste de besluiten aan ASVS 5.0.0, BIO2, de
NLGov REST API Design Rules, het NL GOV OAuth-profiel, RFC 9457, WCAG 2.2 en de patroonbronnen (DRY, SOLID, Clean Architecture,
deep modules). Belangrijkste uitkomst: **geen standaard schrijft paginering aan de clientkant voor.** De besluiten steunen daarom
op de ASVS-eisen over beschikbaarheid en falen (15.1.3, 15.2.2, 13.1.3, 13.2.4, 16.5.2, 16.5.3) en op DRY als "kennis op één plek".

## Beslissing

1. **Eén pager in core, als functie en niet als klassenhiërarchie.** Gedrag dat alle koppelingen delen (de paginalus, de limiet,
   de regel "404 op de eerste pagina is `null`, op een latere pagina een fout", de host-binding van een `next`-URL) staat op
   één plek in `core.koppeling`. Een module levert alleen hoe de volgende pagina wordt opgehaald en hoe een pagina eruitziet
   (`Pagina<T>`). Er komt geen basisklasse of `koppeling()`-helper: de eenregelige `register.current(MODULE)` is herhaalde
   syntaxis, geen herhaalde kennis.
2. **De pager geeft een uitkomst, hij werpt niet bij de limiet.** De uitkomst is `Volledig(items)` of `Afgekapt(items, limiet)`.
   De limiet is een eigen veiligheidsgrens van core (standaard 100 pagina's, per aanroep te overschrijven), geen eigenschap van de
   bron. De aanroeper kiest:
   - *alles nodig:* een helper in core zet `Afgekapt` om in een fout van het faalbeleid. De aanroeper vangt zelf niets, dus
     `FaalbeleidRegels.noCatchOfKoppelingException` blijft zonder uitzondering gelden;
   - *bewust de eerste N:* de aanroeper neemt `Afgekapt` over en geeft de inwoner een veld "onvolledig" mee (P-17).
3. **De limiet telt niet als storing van de bron.** Vandaag maakt `paginaLimietBereikt()` een `ANTWOORD_ONBRUIKBAAR` met
   `isStoring = true`; dat vervalt. Een bron die structureel de limiet haalt is een configuratie- of misbruiksignaal voor beheer:
   het gaat naar log en metriek, niet naar de breaker.
4. **Modulestatus in core.** `KoppelingClient` en het register leggen de passieve stand vast per (OIN, module, API); modules
   doen dat niet zelf. Een 4xx van de bron is "bereikbaar". Netwerk, time-out, 5xx, limiet van de breaker en open breaker zijn
   `UNREACHABLE`. Een 401 of 403 van de bron is een eigen stand "toegang geweigerd" en zet de status niet op bereikbaar.
5. **Een bron-401 of -403 is nooit een sessiefout.** Alleen de eigen sessie van de inwoner levert HTTP 401. Een weigering door
   de bron betekent "brongegevens niet beschikbaar" en de sessie is geldig. Daarom verdwijnt `ResponseStatusException` uit
   `..client..` en loopt de vertaling via het faalbeleid (domeinfout, `KoppelingException`, `GeenToegangException`,
   `nietGevondenAlsNull`).
6. **Twee lagen foutcode.** De inwoner krijgt één code (`KOPPELING_FOUT`) voor alles waarbij de bron niet bruikbaar is,
   ook bij een gatewayfout of een geweigerde machine-identiteit. De fijne oorzaak (host-binding, toegang geweigerd, time-out,
   breaker open, gatewayfout) blijft in log en modulestatus met het `correlatieId`, zodat een beheerder snel ziet waar het
   misgaat. De oorzaak komt nooit in het antwoord.
7. **Eén `ResultPage`** in core; de zes kopieën verdwijnen. Waar een module bewust alleen de eerste N leest, volgt dat uit
   besluit 2.
8. **Afdwingen.** Wat bytecode kan zien gaat in ArchUnit: geen eigen `ResultPage`, geen eigen limiet of limietexceptie, geen
   `recordSuccess`/`recordFailure` buiten core, geen `ResponseStatusException` in `..client..`, geen catch van
   `KoppelingException` buiten core. De rest (pagerlogica, de twee lagen foutcode) krijgt tests in core; de diepte van de interface
   blijft een reviewpunt. De regels staan sinds #1145 in `PagineringRegels` (geen eigen `ResultPage`, `next` alleen in core, geen items van een
   afgekapte lijst als volledige lijst) en `ModuleStatusRegels` (`record*` alleen in core), elk met een ratchet-lijst die alleen korter
   mag worden. Sinds #1191 leest een module `ResultPage.results` buiten core niet meer rechtstreeks maar via de helpers `gebruikerPagineert()`
   en `bewustEerstePagina()` (`PagineringRegels.resultsAlleenViaHelper`, ratchet `RESULTS_RATCHET` met reden per klasse, nu leeg). Een aparte regel voor een eigen limiet of limietexceptie is er niet: de enige limietfout is `PAGINA_LIMIET` in core en
   `paginaLimietBereikt` is privé. Of de gekozen helper bij de aanroep past (een vaste eerste pagina op een lijst die de inwoner als volledig ziet), ziet bytecode niet; dat blijft een reviewpunt (P-17).
9. **Een object dat niet bestaat is "niet gevonden", geen storing.** Een aanroeper die `nietGevondenAlsNull` een `null` terugkrijgt
   gooit `NietGevondenException` (core). Dat is dezelfde weigering als een 404 van een bron: GraphQL geeft `GEEN_TOEGANG`, REST een
   404 met `GEEN_TOEGANG`, zodat een inwoner niet kan afleiden of een object bestaat of van een ander is. Het telt niet mee voor de
   modulestatus of de breaker, en een 401 of 403 van de bron is er nooit een (dat blijft `KoppelingException` met soort
   `TOEGANG_GEWEIGERD`). Een taak die niet (meer) open is, is een eigen domeinfout `TaakNietOpenException` (module taak); voor de
   inwoner blijft dat `ONBEKENDE_FOUT` in GraphQL, zoals de vroegere statusfout met 400, en de melding noemt geen taak-ID.
   Een service gooit beide in plaats van een `ResponseStatusException` (uitgevoerd in #1174).

## Afwijkingen en spanningen (ter goedkeuring)

| Punt | Wat | Voorstel |
|---|---|---|
| Geen standaard voor client-paginering | ASVS 5.0.0 en de Design Rules (die alleen aangeboden API's regelen; de paginamodule is een concept) zeggen er niets over | Eigen keuze, onderbouwd met de ASVS-eisen hierboven. Geen afwijking van een standaard |
| REST-foutvorm | `RestFaalbeleid` antwoordt `application/json` met `{code, correlatieId}`; Design Rules 2.2.3 eist `application/problem+json` (RFC 9457) | Doelcontract is problem+json met `code` en `correlatieId` als extension members. Eigen ticket en eigen ADR, vóór de zaken-api-migratie; buiten #1136 |
| Gedragswijziging breaker | De paginalimiet telde als storing en telt dat niet meer (besluit 3) | Bewust, zie hierboven |
| Gedragswijziging frontend | Een bron-401 wordt `KOPPELING_FOUT` in plaats van een 401 die de `errorLink` als verlopen sessie leest; een "eerste N" krijgt een `onvolledig`-veld | Zie "Gevolgen voor de frontend" |
| 4xx van de gateway | Een 4xx kan van de cloud gateway komen terwijl de bron niet bereikt is | Voor de inwoner geen verschil (de bron is niet bruikbaar); voor beheer onderscheiden via oorzaak en log. Hoe de gateway fouten meldt is niet vastgesteld |

## Gevolgen voor de frontend

- Een lijst die nu stil is afgekapt komt straks volledig, met een fout (`KOPPELING_FOUT`) of met een `onvolledig`-veld.
- Een nieuw veld `onvolledig` is een toevoeging aan het schema, geen breaking change; de typen worden opnieuw gegenereerd.
- De frontend heeft één herbruikbare melding nodig (ADR 0028 besluit 4, toegankelijk als statusbericht volgens WCAG 2.2 4.1.3).
  Zonder die melding blijft een bewuste afkapping stil voor de inwoner. Dat werk hoort bij #1116 en is een voorwaarde voor de
  migratie die als eerste een "eerste N" oplevert.
- Een bron-401 leidt niet meer tot "sessie verlopen". Vervolg in #1173: ook `RestFaalbeleid.statusFout` geeft een `ResponseStatusException` met 401 of 403 niet meer door maar levert 502 `KOPPELING_FOUT`; de eigen weigeringen van `BerichtenService` (bericht of bijlage van een ander) zijn nu `GeenToegangException` (403 `GEEN_TOEGANG`) in plaats van een 401 die de frontend als verlopen sessie las. Een bron-401 uit Berichten, Taak en DirectPayment was al een `KoppelingException` (TOEGANG_GEWEIGERD). Uitgezocht in #1141: alleen `ZakenApiClient.uitvoeren` gaf een bron-401 door, als `ResponseStatusException`. Het enige REST-endpoint dat dit bereikte is `GET /api/zakenapi/zaakdocument/{id}/content`: dat gaf HTTP 401, die de frontend als verlopen sessie las. Nu geeft het 502 `KOPPELING_FOUT`. In GraphQL was het `ONBEKENDE_FOUT`, nu `KOPPELING_FOUT`. Een 404 van een zaak of document is nog dezelfde weigering als geen toegang (`GeenToegangException`).

## Overwogen alternatieven

- **Een eigen exceptietype voor de limiet in core.** Afgewezen: `RestFaalbeleid`, de GraphQL-afhandeling en de breaker kennen het
  niet (dan een 500), de ArchUnit-regels over `KoppelingException` dekken het niet, en het geeft twee faalpaden.
- **Een catch van de limiet in `afval`, met een ratchet-uitzondering.** Afgewezen: het versoepelt het beleid van ADR 0003 in
  plaats van het toe te passen.
- **Een basisklasse of delegate voor `koppeling()`.** Afgewezen: een ondiepe laag (interface bijna even groot als de implementatie)
  die overerving oplegt aan clients met een verschillende vorm.
- **Een pager per module.** Afgewezen: haal de pager weg en de lus, de limiet en de 404-regel komen terug in elke module.

## Consequenties

- Een nieuwe koppeling krijgt paginering, limiet, modulestatus en foutvertaling zonder eigen code; de blauwdruk
  `nieuwe-koppeling.md` wordt korter.
- Meer modules krijgen een passieve stand in `ModuleGezondheid`. Controleer dat "nog geen aanroep gedaan" niet als storing leest.
- Meer pagina's ophalen kost aanroepen en tijd; per endpoint wordt beoordeeld of alles nodig is of bewust de eerste N.
  Eén GraphQL-query kan tot 100 bronaanroepen per veld kosten; weeg dat samen met [#214](https://github.com/pinkroccade/nl-portal/issues/214) (ASVS 4.3.1).
- De mutatiegate (80 %) voor core blijft haalbaar zolang de pager één functie met een callback is.

## Nog niet geverifieerd

- Hoe de cloud gateway mTLS- en policyfouten aan de app meldt (status, body). Daardoor ook of ASVS 16.3.4 (TLS-fouten van backends
  loggen) voor de app haalbaar is.
- Of besluiten en catalogi bewust alleen de eerste pagina lezen (te beoordelen per endpoint in de migratietickets).
- Het gedrag van Kotlin `internal` en `inline` in bytecode, dat twee voorgestelde ArchUnit-regels raakt (zie het onderzoek, hoofdstuk 5).
- De bronnen zijn voor een groot deel via een samenvattende fetch-tool gelezen; alleen de ASVS-eisteksten zijn letterlijk uit de
  bron gelezen. Het [onderzoek](../research/architectuurprincipes-standaarden-koppelingen.md) noemt per bron wat is gelezen.
