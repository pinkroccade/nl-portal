# Blauwdruk: een volgende zaakbron aansluiten

Zo sluit je een extra bron aan op een scherm dat al uit een bron leest: bij het zakenscherm een volgende ZGW-zaakbron naast
de hoofdbron en de eerste leesbron (RX-Mission). Het patroon komt uit epic
[#1086](https://github.com/pinkroccade/nl-portal/issues/1086); ticket
[#1106](https://github.com/pinkroccade/nl-portal/issues/1106). De blauwdruk voor een **nieuwe module** met een
eigen bron staat in [nieuwe koppeling](./nieuwe-koppeling.md); deze pagina is het tegenovergestelde geval: de module,
het scherm en de seam bestaan al, er komt een bron bij.

Wat bij het schrijven **niet** is geverifieerd: er is nog geen enkele leesbron tegen een echt systeem gemeten. RX-gedrag
(`ordering`, paginering, `uuid__in`, het rolfilter, `expand`, de werkelijke `API-version`) is niet vastgesteld; zie
[ondersteunde ZGW-versies](../../architectuur/integraties/ondersteunde-zgw-versies.md#wat-is-geverifieerd-en-wat-niet) en de
[retro](./retro-zaakbronnen-1086.md#wat-is-niet-geverifieerd). Daarom bevat deze pagina een eis aan het bewijs per bron
(sectie [Bewijs voor productie](#bewijs-voor-productie)).

## Wat er al is en wat niet

| Al aanwezig (niet opnieuw bouwen) | Per bron nieuw |
|---|---|
| De seam `ZaakBron` en `ZaakReferentie` (bronsleutel + uuid), de samenvoeging, deadlines, `ontbrekendeBronnen` | Een blok onder `modules.zaken.bronnen.<sleutel>` en eigen koppelingen |
| De ondersteuningsmatrix voor `zgwVersie` en de controle van de `API-version`-header | Een matrixregel, alleen als de bron een versie buiten de matrix draait |
| Foutcodes (`KOPPELING_FOUT`, `ZAKEN_PAGINERING_ONGELDIG`), de melding in `useModuleQuery` en `<ModuleList>` | Een bronlabel per taal (`nl`, `en`) in de configuratie |
| Het bereik per bron (`zaaktypenPerBron`), de catalogi-cache, de e2e-opzet | Een mock met vastgelegde antwoorden, testpersonen, e2e-scenario's |
| De analyse van de bestaande module (stap 0), met de zeven voorlopers van [#1086](https://github.com/pinkroccade/nl-portal/issues/1086) als voorbeeld | Per bron alleen de bevindingen die de nieuwe bron raakt |
| Het threat model [zaakbronnen](../../architectuur/integraties/zaakbronnen-threat-model.md) met zijn eisen (ZB-…) | Een toets van elke eis tegen de nieuwe bron, en de verschillen vastgelegd |

Kost een bron wijzigingen in de seam of in `core`, dan is het geen aansluiting meer maar een nieuw ontwerp: ga terug naar
[spec-driven development](./spec-driven-development.md) en het threat model.

## Stappen

### 0. Eerst de bestaande module

Verbeter het fundament vóór je er iets op bouwt. Dat is een stap van de epic, niet van het eerste bronticket.

1. Analyseer de module die je uitbreidt met de skill `improve-codebase-architecture`. Beperk de analyse tot wat de nieuwe functionaliteit raakt.
2. Toets die code met `code-review` aan [CODING_STANDARDS.md](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md): zijn de standaarden goed toegepast, en kan de basis eenvoudiger en consistenter?
3. Geef elke bevinding een uitkomst: een **voorloperticket** onder de epic, of bewust **geaccepteerd** met een reden.
4. Zet de lijst met geaccepteerde bevindingen en hun reden in de epic-body.
5. Start het patroonticket (stap 1 en verder) zodra alle voorlopers zijn gemerged in de integratiebranch ([epic-werkwijze §1](./epic-werkwijze.md#1-tickets-gedeelde-basis-patroonticket-risicoklasse)).

Voorbeeld: epic [#1086](https://github.com/pinkroccade/nl-portal/issues/1086) kreeg zo zeven voorlopers (#1110 t/m #1116); de
[retro](./retro-zaakbronnen-1086.md) noemt het resultaat ("Eerst de basis, dan de bron").

### 1. Besluit en domeintaal

- Is de bron een **leesbron** (de standaard) of de **hoofdbron**? De hoofdbron geldt voor een verwijzing zonder bron
  (bijvoorbeeld een taak met alleen een zaaknummer) en voor `zaaktypen` in het machtigingsbereik. Een volgende bron is een leesbron.
- Kies de **bronsleutel**: functioneel, nooit de productnaam (`vergunningen`, niet `rx`). Kleine letters, cijfers en streepjes, begint met een
  letter, hoogstens 40 tekens. Let op: de sleutel staat in de route `/zaken/<sleutel>/<uuid>`; een sleutel die botst met
  een gereserveerd routesegment (zoals `zaak`) wordt nu nog niet geweigerd ([#1270](https://github.com/pinkroccade/nl-portal/issues/1270)). Kies er dus
  zelf geen.
- Kies het **bronlabel** per taal: wat de inwoner leest. Stem de aanspreekvorm en de term af met de product owner, zoals bij het
  schermontwerp van de eerste bron. Termen staan in `GLOSSARY.md` (zaakbron, hoofdbron, leesbron, zaakreferentie, bronlabel, ontbrekende bron).
  De term *bronsleutel* ontbreekt nog ([#1269](https://github.com/pinkroccade/nl-portal/issues/1269)).

### 2. Threat model bijwerken, vóór de configuratie

Loop het [threat model zaakbronnen](../../architectuur/integraties/zaakbronnen-threat-model.md#stand) per eis na voor deze bron en
noteer waar de bron afwijkt. De eisen die per bron meetellen:

| Eis | Wat moet voor deze bron kloppen |
|---|---|
| ZB-M1, ZB-M2, ZB-M4 | Een leesbron valt nooit terug op de zaaktypen van de hoofdbron; een bereik zonder regel voor de bron toont niets en geeft geen aanroep. |
| ZB-M3, ZB-M5 | Het bereik snijdt het antwoord; `uitgeslotenZaaktypen` geldt alleen voor deze bron. |
| ZB-O1 t/m ZB-O3 | Host-binding: elke URL in een antwoord wijst naar de host van de koppeling. Eigen koppelingen met eigen credentials per bron. |
| ZB-Z4 | Besloten ([#1261](https://github.com/pinkroccade/nl-portal/issues/1261)): de bron is autorisator; het nafilter is gebouwd in #1276 en verwijderd in #1279. Voorwaarde voor een leesbron in productie: bij de acceptatie (#1105) is aangetoond dat de bron het rol- en identiteitsfilter toepast (niet geverifieerd). |
| ZB-Z5, ZB-Z7 | Detail en download zoeken met de identificatie in de body; de documentenroute doet dezelfde toets als het detail. |
| ZB-Z6 | Zaken van een andere `bronorganisatie` vallen weg als `bronorganisatie` is gezet. |
| ZB-D1, ZB-D2 | Deadline per bron (standaard 10 s, hoogstens 30 s); `pageSize` ≤ 50 en `page × pageSize` ≤ 500, per tenant in te stellen met `maxPaginagrootte` en `maxAantal`. Een bron die `ordering` negeert terwijl ze meer zaken heeft, is een ontbrekende bron (`TE_GROOT`). |
| ZB-F1 t/m ZB-F4 | Een bronfout is een ontbrekende bron met een gesloten `reden`; een weigering is altijd `GEEN_TOEGANG`; geen systeemnaam bij de inwoner. |
| ZB-C1 t/m ZB-C4 | De catalogi-cache is per tenant en per bron gescheiden en vluchtig (ADR 0017). |
| ZB-O4 | Een niet-ondersteunde `zgwVersie` weigert het opstarten. |

Doelbinding blijft een tenantvraag: het BSN of KvK-nummer gaat naar elke bron van de tenant. Wil een gemeente dat niet, dan is dat een
besluit vóór de aansluiting, niet erna.

### 3. Versie en matrix

1. Vraag de leverancier welke ZGW-versie per component (ZRC, ZTC, DRC) wordt aangeboden. Dat is **geen** aanname die je uit de
   documentatie van de leverancier mag overnemen; meet de `API-version` bij de acceptatie.
2. Staat de versie in `ZgwVersieMatrix` (nu alleen `1.5`), dan is er niets te bouwen. Anders volg je het
   [stappenplan nieuwe versie ondersteunen](../../architectuur/integraties/ondersteunde-zgw-versies.md#stappenplan-een-nieuwe-versie-ondersteunen)
   (OpenAPI-diff, contracttest, adapter alleen bij een echt contractverschil, matrix, schema, docs).

### 4. Configuratie

Alles staat in het tenantbestand; zie [Zaken (`zaken`)](../../hosting-en-configuratie/tenantbestand-flag-en-secret-store.md#zaken-zaken)
voor alle velden en de opstartweigeringen. Samengevat:

1. Drie koppelingen onder `koppelingen` (zaken, catalogi, documenten), elk met eigen URL, authenticatie en geheim; optioneel een
   vierde voor besluiten. Het geheim staat in de secret store, nooit in de bron.
2. Een blok `modules.zaken.bronnen.<sleutel>` met `label` (`nl` verplicht, `en` optioneel), `zgwVersie`, `koppelingen`, en waar nodig `deadline`,
   `cacheTtl`, `uitgeslotenZaaktypen`, `bronorganisatie` en `nnpKvkQueryIdentificatoren`.
3. `modules.zaken.hoofdbron` is bij meer dan één bron verplicht en blijft de bestaande hoofdbron.
4. `zaaktypenPerBron.<sleutel>` in de bereiken van `modules.machtigingsbereik`. Een bereik zonder regel voor de bron toont daaruit niets
   (deny-by-default). Of een tenant zonder machtigingsbereik de nieuwe bron wel toont, is niet nagelopen: toets dat bij de aansluiting.
5. De koppelingsnamen zelf komen alleen onder `koppelingen`; een onbekende eigenschap in een bron weigert het laden.
6. Host-binding: de host van `koppelingen.catalogi` moet gelijk zijn aan de host van de zaaktype-URL's die de bron teruggeeft
   (uit de overdracht van #1097; controleer bij de acceptatie of dat voor de nieuwe bron geldt).
7. Werk `docker-compose/imports/tenants/00000099000000000001.yaml` en het golden bestand
   `backend/core/src/test/resources/tenantbestand-pariteit/echt/compose-bosrand.json` mee als de voorbeeldtenant verandert
   (`TenantFileParityTest` en `tenantbestand-pariteit.test.mjs` bewaken dat).

Geen nieuwe code in de seam nodig? Dan is de backend-wijziging voor deze stap nul. Een bron zonder code is het bewijs dat het patroon werkt.

### 5. Mock en fixtures

Een mock vóór de acceptatie, zoals voor de eerste bron ([#1101](https://github.com/pinkroccade/nl-portal/issues/1101)):

- Een container met een **gepind image** (tag en digest) onder een eigen compose-profiel (nu `zaakbron`, poort 1081, een MockServer met
  `docker-compose/imports/zaakbron-mock/expectations.json`). Voeg het profiel toe aan `dev:diensten` in `mise.toml` en aan `compose.demo.yaml`.
- Vastgelegde antwoorden in de vorm van de standaard, met de waarschuwing dat ze **niet van de echte bron komen** (header
  `X-Fixture-Herkomst`). Alleen verzonnen, fictieve BSN's.
- **Een scenario per testpersoon**, zodat je niet hoeft te herstarten: normaal, normaal met zaken in beide bronnen, fout (503
  als `problem+json`), traag (voorbij de deadline) en leeg. Dekt ZB-F1, ZB-M3 (zaak buiten het filter), ZB-Z6 (andere
  `bronorganisatie`) en ZB-Z4 (zaak zonder passende rol).
- Testpersonen in `keycloak/realm-template/ontwikkeling/digid-sim.json` en de BRP-testdata, met een tabel in `docker-compose/README.md`.
- Schrijf in de README op wat de mock **niet** nabootst. De bestaande mock geeft altijd één pagina, negeert `ordering`, `pageSize` en `expand`,
  en beslist de rolcontrole niet per BSN; een groene e2e bewijst dus de vorm, niet het gedrag van de bron.

### 6. Tests

| Laag | Wat | Taak |
|---|---|---|
| Backend | `MockWebServer`-tests per bron: antwoord, fout, traag, buiten het bereik, andere host, uitsluiting. De bestaande `ZaakBronnenTest` en `ZakenLijstTest` zijn de voorbeelden. | `mise run backend:test` |
| Backend | `ZaakQueryIT` met een falende bron (nog niet aanwezig, zie [#1262](https://github.com/pinkroccade/nl-portal/issues/1262)). Een IT draait niet op de PR, zie hieronder. | `mise run backend:integration-test` (Docker) |
| Frontend | De lijst, de melding bij een ontbrekende bron en het detail met bron bestaan al; alleen een nieuw label of een nieuwe route-uitzondering vraagt een test. | `mise run frontend:test` |
| Keten | Een scenario in `frontend/packages/e2e/tests/zaakbronnen.spec.ts` per nieuwe bron of nieuw gedrag; de e2e draait op de mock. | `mise run e2e:test` |
| Echte bron | Handmatige acceptatie, zie [Bewijs voor productie](#bewijs-voor-productie). | – |

**Let op de CI** (zie de [retro](./retro-zaakbronnen-1086.md#wat-kostte-tijd)): zet de integratiebranch van de epic in
`on.pull_request.branches` van `.github/workflows/ci.yml` (epic-werkwijze §2). In #1086 stond hij er niet in; een ticket-PR naar de
integratiebranch kreeg alleen een deel van de checks. Draai bij elke backend-wijziging zelf `mise run backend:test` en voor de
configuratie `mise run arch-check`; de integratietests lopen niet vanzelf mee.

### 7. Documentatie en registers

Loop de [registratiechecklist](./nieuwe-koppeling.md#registratiechecklist) na voor wat een extra bron raakt; een bron voegt geen module toe, dus
veel punten vervallen. Wat wel bijgewerkt moet worden:

- [ ] `site/hosting-en-configuratie/tenantbestand-flag-en-secret-store.md` en de [deployment guide](../../hosting-en-configuratie/deployment-guide.md#zaken-en-zaakbronnen) als er een veld of voorbeeld bijkomt.
- [ ] Het [threat model](../../architectuur/integraties/zaakbronnen-threat-model.md): de stand per eis voor deze bron, de verschillen met de mock.
- [ ] [Ondersteunde ZGW-versies](../../architectuur/integraties/ondersteunde-zgw-versies.md) als de matrix verandert, en het onderdeel "Wat is geverifieerd".
- [ ] likec4 (`site/likec4`): de leesbron en haar IDP als extern systeem; valideer met `mise run likec4:validate`.
- [ ] `docs/capabilities.yaml`, `docs/tenancy-baseline.yaml` en `mise run docs:capabilities` als de capability verandert.
- [ ] Het verwerkingsregister: de verwerkingsinvoer van zaken blijft een open punt voor de eigenaar (het threat model noemt dat de invoer in #1104 niet is bijgewerkt).
- [ ] `docker-compose/README.md` (mock, testpersonen) en de [e2e-pagina](./e2e-tenants.md).

### 8. Zet de bron niet aan zonder bewijs

De bron staat in het tenantbestand van een gemeente pas aan als de punten hieronder bewezen zijn.

## Bewijs voor productie

Per bron, per gemeente, met een testpersoon die zaken in die bron heeft. Elk punt krijgt een regel in het threat model: gemeten, door wie, wanneer.
Wat niet te meten is, blijft als onvolledigheid zichtbaar voor de inwoner (nooit stil afkappen, principe P-17).

| Bewijs | Waarom | Stand voor RX |
|---|---|---|
| **Rolfilter**: de bron geeft alleen zaken waarin de ingelogde inwoner een rol heeft, óf er is een nafilter op rollen (ZB-Z4) | Het enige tegenwicht tegen een bron die een filter negeert; zonder dit kan een inwoner een zaak van een ander zien | Besloten, [#1261](https://github.com/pinkroccade/nl-portal/issues/1261): geen nafilter; aantonen bij de acceptatie |
| **Ordering en paginering**: `ordering=-startdatum` wordt gevolgd, `next` behoudt de parameters, de paginagrootte is bekend | Zonder dit kan een zaak zonder melding van de lijst ontbreken | Niet geverifieerd, [#1262](https://github.com/pinkroccade/nl-portal/issues/1262) |
| **`uuid__in` op `_zoek`** | Het detail van een leesbron zoekt zo; negeert de bron het filter, dan weigert het detail (fail closed) | Niet geverifieerd |
| **`API-version` en matrix** | De matrix is een aanname tot een echte header is gezien | Niet geverifieerd |
| **Scheiding per organisatie** | Geeft de client-credential alleen zaken van deze gemeente? (ZB-Z6) | Niet geverifieerd |
| **Rol-omschrijving en KvK** | Welke `omschrijvingGeneriek` RX vastlegt, en of er bedrijfszaken zijn (`kvkNummer` of `annIdentificatie`) | Niet geverifieerd |
| **Deadline en limieten** met k6 (`PERF_SEED_ZAKEN=25`) | 10 s, 50 en 500 zijn beginwaarden, nu instelbaar (deadline per bron, limieten per tenant) | Niet gemeten tegen een bron; een lokale k6-meting op de mock is niet gedaan (#1262) |
| **Een falende en een trage bron** | Een bronfout is nooit "geen zaken" | Door de mock en de e2e bewezen; niet tegen een echte bron |
| **Geen persoonsgegevens in log en melding** | ZB-F2, ZB-O5 | In code en test; bij de acceptatie in de logs nagaan |

Verschillen tussen de mock en de echte bron leg je vast in het threat model, zoals de acceptatie-ticket al voorschrijft
([#1105](https://github.com/pinkroccade/nl-portal/issues/1105)).

## Wat je kunt uitbesteden

Volgens [uitbesteden](./uitbesteden.md): de mock, de fixtures en de e2e-scenario's op een goedgekeurd ontwerp en een bestaande taak als test.
Niet: het threat model, de keuze van het bereik, de bewijsmetingen en de acceptatie. Een bron zonder seam-wijziging is meestal een
klein epic (configuratie, mock, e2e, docs, acceptatie); geef het toch een eigen threat-modelronde.
