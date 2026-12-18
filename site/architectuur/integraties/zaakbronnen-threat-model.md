# Threat model zaakbronnen

Threat model voor het tonen van zaken uit meer dan één zaakbron in het zakenscherm, opgesteld vóór de bouw van de
`ZaakBron`-seam. Ingevuld volgens het [threat-model-werkblad](../../development/workflows/threat-model-template.md) voor
ticket [#1095](https://github.com/pinkroccade/nl-portal/issues/1095), onderdeel van epic
[#1086](https://github.com/pinkroccade/nl-portal/issues/1086). De besluiten uit de grill staan in de epic-body en worden
hier niet herhaald, alleen getoetst.

De termen zaakbron, hoofdbron, leesbron, zaakreferentie, bronlabel en ontbrekende bron volgen het glossarium (#1093).

Gelezen op de integratiebranch `feat/zaakbronnen-1086` (stand 2026-12-11): de klassen die hieronder als "aanwezig"
staan, met bestand en regel. Wat niet in de code of documentatie te vinden was, staat onder
[Nog niet geverifieerd](#nog-niet-geverifieerd). Niets is uitgevoerd: de bevindingen over huidig gedrag komen uit het
lezen van de code, niet uit een test.

## Stand per eis {#stand}

Stand op 2026-12-17, na alle PR's tot en met #1267. Gebouwd in epic #1086: de `ZaakBron`-seam en de configuratie
`modules.zaken.bronnen` met `zaaktypenPerBron` (#1097), de versiematrix (#1098), het samenvoegen en de foutafhandeling
(#1099), het detail met bronsleutel (#1100), de mock (#1101), de frontend (#1102), de e2e (#1103) en de catalogi-cache
en het batchen (#1113). De eisen hieronder zijn niet gewijzigd; deze tabel zet de stand erbij.

De "Aanwezig"-regels in de secties 1 tot en met 5 beschrijven de code van 2026-12-11, vóór de bouw, en zijn bewust
niet bijgewerkt. `ZaakToegang`, `ZgwZaakBron` en `ZakenLijst` hebben die klassen vervangen; `ZakenApiService.kt` bestaat
niet meer. Lees voor de huidige stand deze tabel en de genoemde tests.

| Eis | Stand op 2026-12-17 | Bewaakt door (test) |
|---|---|---|
| ZB-M1 | gebouwd | `BereikTest` ("een leesbron valt nooit terug op de zaaktypen van de hoofdbron"); `ZaakBronnenTest` ("een leesbron krijgt alleen de zaaktypen van zaaktypenPerBron") |
| ZB-M2 | gebouwd | `ZakenApiAutoConfigurationTest` (bereik voor een onbekende bron weigert het opstarten); `MachtigingsbereikTenantConfiguratieTest` (ongeldige UUID) |
| ZB-M3 | gebouwd in de seam | `ZaakToegangTest` ("het bereik en de gevraagde zaaktypen worden doorsneden"); `ZaakBronnenTest` ("een zaak van een ander zaaktype valt weg"). Het bestaande gebrek op `main` is daarmee niet apart opgelost; zie restrisico 7 |
| ZB-M4 | gebouwd (#1099): geen aanroep bij een leeg bereik en zo'n bron is geen ontbrekende bron | `ZaakBronnenTest` ("een leesbron zonder zaaktypen in het bereik geeft een lege pagina zonder aanroep"); `ZakenApiTenantTest` ("een bedrijf met een leeg bereik ... de bron wordt niet bevraagd"); `ZakenLijstTest` ("een bron zonder zaaktypen in het bereik wordt niet aangeroepen en is geen ontbrekende bron") |
| ZB-M5 | gebouwd en bewaakt | uitsluiting per bron in `ZaakToegang` en `ZakenConfiguratie`; `ZaakBronnenTest` toetst met twee bronnen dat de uitsluiting alleen de eigen bron raakt |
| ZB-O1 | gebouwd voor de status-URL | `ZaakBronnenTest` ("een URL uit een antwoord naar een andere host wordt niet gevolgd", HOST_BINDING zonder aanroep). Een zaaktype-URL op een andere host heeft geen eigen test |
| ZB-O2 | gebouwd en bewaakt: een koppeling per ZGW-component, elk met eigen credentials | `ZaakBronnenTokenTest` ("elke aanvraag van de leesbron draagt alleen het token van de koppeling van de component waar ze aankomt": zes servers met elk een eigen `client_id`, zaken, catalogi en documenten van beide bronnen; geen aanvraag draagt de claim van een andere koppeling); `ZakenApiTenantTest` ("elke tenant gebruikt de credentials van zijn eigen koppeling") dekt de tenant |
| ZB-O3 | gebouwd | `ZakenTenantConfiguratieTest` ("een bron die naar een niet-bestaande koppeling verwijst weigert het laden"; "een onbekende eigenschap, ook een credential, in de bron weigert het laden") |
| ZB-Z1 | gebouwd in de code (`ZaakReferentie` zonder identiteit, geen tweede ingang) | de ArchUnit-regel `AuthenticatieParameterRegels` is voor de seam niet apart nagelopen |
| ZB-Z2 | gebouwd (#1100): `getZaak(id, bron)` en de downloadroute `/zakenapi/zaakdocument/{bron}/{id}/content` lossen de sleutel op via `ZaakBronnen.bronOfHoofdbron` | `ZaakBronnenTest` ("een onbekende sleutel weigert zonder enige aanroep"; "een sleutel van een andere tenant geldt niet") |
| ZB-Z3 | gebouwd (#1097, #1100): de vervolgresolvers in `ZaakQuery` nemen de bron van de ouder-zaak; het detail met bronsleutel gaat naar die bron | `ZaakBronnenTest` ("de bron van een zaak komt van de seam en kan niet door het antwoord worden vervalst"; "een URL ... naar een andere host ... HOST_BINDING") |
| ZB-Z6 | gebouwd | `ZaakBronnenTest` ("een zaak van een andere bronorganisatie of zonder valt weg") |
| ZB-D1 | gebouwd (#1099): deadline hoogstens 30 seconden, standaard 10 seconden; na de deadline wordt de aanroep geannuleerd en is de bron een ontbrekende bron met `TE_TRAAG`. De standaard van 10 seconden is een eerste waarde: de k6-meting tegen RX ontbreekt nog | validatie in `ZakenTenantConfiguratie`; `ZakenLijstTest` ("een leesbron die na de deadline antwoordt is een trage bron en de lijst wacht niet") |
| ZB-D2 | gebouwd (#1099, #1291): `pageSize` ≤ 50 (anders `ZAKEN_PAGINERING_ONGELDIG`) en de gelezen selectie ≤ `maxAantal` (500), vóór elke aanroep; een pagina voorbij `maxAantal` is geen fout maar `afgekapt`, een pagina helemaal voorbij de grens vraagt geen bron | `ZakenLijstTest` (grenzen, geen aanvraag bij welke bron ook, hoofdbron zonder tweede bron voorbij `maxAantal`); `ZaakQueryIT` |
| ZB-F1 | gebouwd (#1099, #1291): een mislukte bron staat in `ZaakPage.ontbrekendeBronnen`; een lijst die mogelijk meer heeft dan getoond kan worden (totaal boven `maxAantal`, of een volle selectie zonder bruikbare `count`) heeft `afgekapt`; alle bronnen falen is de `KoppelingException` van het bestaande `KOPPELING_FOUT`-pad | `ZakenLijstTest` (500, 401, beide falen, lege lijst met ontbrekende bron, enkele bron) |
| ZB-F2 | gebouwd (#1099): label, `correlatieId` en een `reden` uit een gesloten opsomming (`NIET_BEREIKBAAR`, `TE_TRAAG`, `GEWEIGERD`, `TE_GROOT`); de log noemt bronsleutel, soort en `correlatieId` | `ZakenLijstTest` ("een 404 met een BSN in het detail komt nergens ...", logcapture) |
| ZB-F5 | gebouwd (#1099): `ZAKEN_PAGINERING_ONGELDIG` staat in `foutcodes.snapshot` en in `fout-taxonomie.ts` | `FoutcodesTest` |
| ZB-O5 | gebouwd (#1099): elke aanroep per bron logt bronsleutel, uitkomst en `correlatieId` | `ZakenLijstTest` (logcapture) |
| ZB-C5 | gebouwd (#1099): de samengestelde lijst wordt niet server-side bewaard | code: `ZakenLijst` heeft geen toestand |
| ZB-D4 | gebouwd: elke koppeling heeft eigen bulkhead en breaker | `ZaakBronnenTest` ("een falende leesbron laat de hoofdbron ongemoeid"); `ZaakBronnenBreakerTest` ("een open breaker van de leesbron geeft CIRCUIT_OPEN zonder aanvraag en de hoofdbron wordt gewoon bevraagd"; "in de samengestelde lijst is een leesbron met open breaker een ontbrekende bron en blijft de hoofdbron zichtbaar", reden `NIET_BEREIKBAAR`) |
| ZB-Z4 | **Bewust niet (meer) gebouwd. Het rol-nafilter is gebouwd in [#1276](https://github.com/pinkroccade/nl-portal/pull/1276), verwijderd in [#1279](https://github.com/pinkroccade/nl-portal/pull/1279); besluit #1261 (2026-12-17): de bron is autorisator.** De zoekvraag van de lijst en het detail van een leesbron stuurt `rol__omschrijvingGeneriek=initiator` mee in de body (`StandaardZaakToegang`, `ZoekenImpl.withRolOmschrijvingGeneriek`). De seam toetst het antwoord daarna niet op een rol: `ZaakToegang.filter` en `controleerZaaktype` kijken alleen naar zaaktype en bronorganisatie. Een bron die het rolfilter negeert, levert de zaak dus zonder controle. `expand=rollen` wordt niet gebruikt. Of RX het filter toepast, is **niet geverifieerd**. Voorwaarde voor een leesbron in productie: bij de acceptatie bij RX (#1105) is aangetoond dat RX het rol- en identiteitsfilter toepast | geen (bewust); aan te tonen bij de acceptatie (#1105) |
| ZB-D3 | gebouwd voor catalogusobjecten (#1113): zaaktype, statustype, statustypenlijst en resultaattype kosten per bron één aanroep per verschillende URL, onafhankelijk van het aantal zaken. De status en het resultaat zelf zijn per zaak een eigen resource zonder bulkfilter in ZGW 1.5 (`expand` bestaat alleen op `GET /zaken`, niet op `_zoek`) en blijven een aanroep per zaak, begrensd door `pageSize` (ZB-D2, #1099) en de bulkhead van de koppeling | `ZaakBronnenTest` ("twintig zaken van twee zaaktypen kosten per bron een vast aantal catalogusaanvragen") |
| ZB-C1 t/m ZB-C4 | gebouwd (#1113): `CatalogusCache` (Caffeine, in-process, vluchtig volgens ADR 0017); sleutel (OIN, bronsleutel, soort, volledige URL), alleen de vier catalogussoorten, maximaal 5.000 entries, TTL uit `cacheTtl` (standaard 10 minuten, hoogstens een uur), geen foutcaching en geen lege lijst | `CatalogusCacheTest` (tenantisolatie, bronisolatie, TTL, begrenzing, fout niet onthouden), `ZaakBronnenTest` |
| ZB-Z5 | gebouwd voor het detail en de download van een leesbron (#1100): rol en zaak in één `POST /zaken/_zoek` met `uuid__in`, identificatie in de body. De hoofdbron houdt de rollenaanvraag met het BSN als queryparameter (bestaand restrisico) | `ZaakBronnenTest` ("het detail van een leesbron zoekt met de identificatie in de body en nooit in een URL ...") |
| ZB-Z7 | gebouwd (#1100), nagelopen in de code: `ZgwZaakBron.documentInhoud` roept eerst `ZaakToegang.zaak` aan (dezelfde toets als het detail: voor de hoofdbron controleert de seam de rol mét omschrijving zelf, voor een leesbron geldt het rolfilter alleen voor zover de bron het in `_zoek` toepast, zie ZB-Z4), dan `controleerDocumentApi` (host-binding op de documentenkoppeling van die bron), dan de witlijsten (`getDocumentVoorDownload`). De eerdere afwijking (download zonder `omschrijvingGeneriek`) is met #1100 verdwenen | `ZaakDocumentResourceTest` (route met bronsleutel vraagt bij die bron; onbekende sleutel weigert); `ZaakToegangTest` ("detail en download stellen dezelfde rolquery"; "weigeren hetzelfde zaaktype buiten het bereik"). `ZaakBronnenDocumentenTest` (leesbron: "een documenten-URL op een andere host dan de documentenkoppeling van de leesbron wordt geweigerd zonder aanroep"; "een documenten-URL op de documentenkoppeling van de hoofdbron geldt niet voor de leesbron"; "een document buiten de witlijsten van de tenant geeft geen inhoud en de inhoud wordt niet opgehaald"; "een inwoner zonder rol op de zaak van de leesbron krijgt geen document en de documentenkoppeling wordt niet aangeroepen"). Het laatste bewijst alleen dat wij het rolfilter vragen en een leeg antwoord weigeren, niet dat de bron filtert (ZB-Z4, #1261). De witlijst-test van de hoofdbron staat in `ZakenApiTenantTest`. **Niet getest** (en bij RX niet geverifieerd): dat een bron het rolfilter toepast; een inwoner met alleen een niet-initiator-rol; de rolweigering bij de hoofdbron in deze tests. Een document-URL op een andere host geeft `ModuleNotConfiguredException`, niet `GeenToegangException` |
| ZB-F4 | gebouwd (#1100), nagelopen in de code: onbekende sleutel, onbekende zaak, (alleen hoofdbron) geen passende rol, zaaktype buiten het bereik, uitgesloten zaaktype en andere bronorganisatie geven dezelfde `GeenToegangException`. Een leesbron geeft "geen passende rol" nooit zelf: `leesbronZaak` controleert alleen uuid, zaaktype, uitgesloten zaaktypen en bronorganisatie, en de rol zit alleen in de vraag aan de bron (ZB-Z4). Er is geen `ResponseStatusException` in `zaken-api` of in `zaken` (grep op 2026-12-17). `GraphQLExceptionHandler` zet die op `GEEN_TOEGANG`; de code kiest dus de eerste optie van de eis | `ZaakBronnenTest` ("... geven dezelfde weigering (ZB-F4)"; toetst het exceptietype); `ZaakQueryIT` ("een onbekende bronsleutel geeft GEEN_TOEGANG"). `ZaakBronnenFoutcodesIT` (via GraphQL: "onbekende sleutel, geen rol bij de hoofdbron, onbekende zaak en uitgesloten zaaktype bij de leesbron geven dezelfde code en melding": `GEEN_TOEGANG` en "Geen toegang"; "een leesbron die faalt is KOPPELING_FOUT en geen weigering en geen ONBEKENDE_FOUT"). **Niet getest via GraphQL:** een zaaktype buiten het bereik en een andere bronorganisatie (die toetst `ZaakBronnenTest` op het exceptietype); in de mock zijn "geen rol" en "onbekende zaak" niet te onderscheiden (beide een lege pagina). Het geval "geen passende rol" bij een leesbron bestaat niet (zie ZB-Z4) en is dus ook niet getest |
| ZB-F3 | deels gebouwd. Gebouwd: het bronlabel voor de inwoner komt uit `label` per taal (`ZaakBronVerwijzing`, `ZaakBronConfiguratie.labelVoor`) en is nooit de systeemnaam; de sleutel is functioneel (`vergunningen`). Nagelopen op 2026-12-17, handmatig: de compose-tenant (`docker-compose/imports/tenants/00000099000000000001.yaml`, bron `vergunningen`) en de zaakbron-mock (`docker-compose/imports/zaakbron-mock/expectations.json`) noemen in sleutels, paden, labels en koppelingsnamen geen productnaam; de productnaam staat alleen in beschrijvingen van de mock. **Open:** er is geen geautomatiseerde controle die voorbeeldbestanden op een productnaam toetst. De regel staat in de KDoc van `ZakenConfiguratie.kt` en in de documentatie | `ZaakQueryTest` (bronlabel per taal en terugval `nl`); `ZakenTenantConfiguratieTest` (label-validatie); `ZaakQueryIT > getZaak()`. Geen test op productnamen |
| ZB-O4 | gebouwd voor de versiematrix (#1098): een niet-ondersteunde `zgwVersie` weigert het opstarten. **Niet nagelopen:** de tolerante lezer (open punt 7) en de log van de `API-version`-header | `ZgwVersieMatrixTest` (ondersteunde versies, een onbekende versie, componentversies) |

Niet in #1097 maar later: ZB-Z7 en ZB-F4 (#1100), ZB-O4 (versiematrix, #1098), ZB-D2, ZB-F1, ZB-F2, ZB-F5, ZB-C5 en ZB-O5 (#1099), ZB-D3 en ZB-C1 t/m ZB-C4 (#1113).
Zoekvragen halen pagina's op via het paginanummer en stoppen zodra er genoeg zaken zijn of de bron geen `next` meer geeft (#1099); de bron krijgt geen `pageSize` mee (`ZgwZaakBron.zakenTot`). **Niet geverifieerd en open (#1262):** of RX `ordering` op `_zoek` toepast en of RX de paginering op `_zoek` goed uitvoert. De samenvoeging sorteert zelf nogmaals. Een bron die `ordering` negeert (te zien aan pagina's die niet aflopend zijn) en meer zaken heeft dan gelezen zijn, wordt een ontbrekende bron met reden `TE_GROOT` in plaats van een stil afgekapte lijst (#1262).

## Integratie / wijziging

- **Wat**: een tweede ZGW-zaakbron (eerste voorbeeld: het domeingerichte zaaksysteem van RX-Mission op OneGround,
  met ZRC, ZTC en DRC op eigen hosts en OAuth2 client credentials via een token-URL van een IDP). De zaken van alle
  bronnen komen in één lijst; het detail toont de bron via het bronlabel. Alleen lezen.
- **Trust-boundary**: de bestaande pijl `nlPortal.backend -> openZaak` (`site/likec4/model.c4:77`) dekt de hoofdbron.
  Nieuw zijn de pijlen `nlPortal.backend -> <leesbron>` en `nlPortal.backend -> <IDP van de leesbron>`; die staan sinds
  #1104 in het model (`site/likec4/model.c4`). De pijl `burger -> nlPortal.frontend` (`model.c4:69`) is ongewijzigd.
- **Data die de boundary oversteekt**:
  - browser → BFF: `page`, `pageSize`, filters; voor het detail een zaakreferentie (bronsleutel en uuid). Nooit een
    BSN of KvK-nummer: dat komt uit de sessie.
  - BFF → elke zaakbron: het BSN (burger) of KvK-nummer en eventueel vestigingsnummer (bedrijf) in de body van
    `POST /zaken/_zoek`, plus zaaktype-filters; terug zaken met (bij `expand=rollen`) de rollen, dus naam- en
    identificatiegegevens van betrokkenen. Documentmetadata en -inhoud via de DRC van de bron.
  - BFF → IDP: `client_id` en secret (basic auth), terug een access token.
- **Doelbinding (verplicht)**: het BSN of KvK-nummer gaat naar elke zaakbron van de tenant, ook als de inwoner daar geen
  zaken heeft. Dat past bij het doel "inzage in eigen zaken" als elke bron een systeem van of voor dezelfde gemeente
  is. De koppeling per tenant borgt dat de aanroep naar de bron van de eigen tenant gaat
  (`KoppelingClient.kt:228`). Niet geborgd is dat de bron alleen zaken van deze gemeente teruggeeft: of de
  client-credentials bij OneGround tot één organisatie beperkt zijn, is [niet geverifieerd](#nog-niet-geverifieerd).
  Zie ZB-Z6 en ZB-M5.
- **Foutafhandeling (verplicht)**: nu niet volledig. Een weigering op het detail is een `ResponseStatusException`
  (`ZakenApiService.kt:141`, `:162`, `:166`) en een 401 of 404 van de bron werd dat ook (`ZakenApiClient.uitvoeren`; opgelost in #1141: een bron-401 of -403 is nu een
  `KoppelingException` van soort `TOEGANG_GEWEIGERD`, dus `KOPPELING_FOUT`). `GraphQLExceptionHandler` kende die niet en maakte er
  `ONBEKENDE_FOUT` met stacktrace in de log van. Zie onderwerp 3.

## Trust-boundary-schets

```mermaid
flowchart LR
  inwoner["Browser inwoner"] -->|"GraphQL + sessiecookie: page, pageSize, zaakreferentie"| query
  subgraph backend["NL Portal backend: gedeelde runtime, tenant uit de host"]
    query["ZaakQuery / ZaakDocumentResource"] --> seam["ZaakBron-seam: bereik per bron, deadline, samenvoegen"]
    seam --> cache[("catalogi-cache: sleutel tenant + bron + URL")]
  end
  seam -->|"TB1: POST _zoek, BSN in body"| hoofd["Hoofdbron: ZRC, ZTC, DRC"]
  seam -->|"TB2: POST _zoek, BSN in body, bearer-token"| lees["Leesbron: ZRC, ZTC, DRC op eigen hosts"]
  seam -->|"TB3: client credentials"| idp["IDP van de leesbron"]
```

## 1. Machtigingsbereik per bron

Aanwezig: een burger krijgt altijd `Bereik.Onbeperkt` (`Machtigingsbereik.kt:41`); een bedrijf zonder tenant of zonder
configuratie krijgt `Bereik.GEEN` (`:43-44`), met `alleMachtigingenUuid` `Onbeperkt` (`:51`), anders de vereniging van de
zaaktypen uit de bereiken in het token (`:55`). Een zaaktype is een kale UUID (`MachtigingsbereikConfiguratie.kt:45`),
zonder bron. `getZaken` geeft bij een leeg bereik een lege pagina zonder aanroep (`ZakenApiService.kt:91-95`) en stuurt
anders `zaaktype__in` mee (`:96`); het detail toetst het zaaktype na het ophalen (`:165`).

| Categorie | Dreiging | Mitigatie |
|---|---|---|
| **E**levation of privilege | Dezelfde catalogus in twee systemen geeft dezelfde zaaktype-UUID's: een UUID in `zaaktypen` (bedoeld voor de hoofdbron) geeft dan ook toegang tot de zaken van dat type in de leesbron. | ZB-M1, ZB-M2 |
| **E**levation of privilege | Een tweede `ofZaakTypes`-aanroep overschrijft het bereikfilter: `Criteria.put` vervangt `zaaktype__in` (`Criteria.kt:36`, `ZoekenImpl.kt:66-69`). `getZaken` roept het eerst aan met het bereik (`ZakenApiService.kt:96`) en daarna met `zaakTypeUUIDs` (`:103-105`). `OpenProductService` toetst alleen of **één** zaaktype is toegestaan (`OpenProductService.kt:844`) en geeft alle zaaktypen van het thema mee (`:854`). Een bedrijf ziet zo zaken van zaaktypen buiten zijn bereik. Geen test dekt dit. Bestaand gebrek, ook zonder tweede bron. | ZB-M3 |
| **E**levation of privilege | De bron negeert een filter (onbekende parameter, afwijkende versie) en geeft alle zaaktypen terug; het bereik en `uitgeslotenZaaktypen` worden na afloop nogmaals op het antwoord getoetst (`ZaakToegang.filter`); een nafilter op de rol is er bewust niet (ZB-Z4). *(Eerdere versie van deze regel: "er is geen nafilter op het bereik", `ZakenApiService.kt:110`; verouderd sinds #1111.)* | ZB-M3 |
| **I**nformation disclosure | Een bedrijf zonder regel voor een bron: het KvK-nummer gaat toch naar die bron als de seam eerst zoekt en daarna filtert. | ZB-M4 |

Wat bij `zaaktypenPerBron` verandert: het bereik wordt een functie van de bron. `alleMachtigingenUuid` en de burger
blijven `Onbeperkt` voor alle bronnen (besluit 8). Voor een `Beperkt` bereik geldt voor de hoofdbron `zaaktypen`, voor
een leesbron alleen `zaaktypenPerBron[<sleutel>]`; ontbreekt die sleutel, dan is het bereik voor die bron leeg.

**Eisen**

- **ZB-M1** (#1097) `Bereik` geeft de zaaktypen per bron (bijvoorbeeld `zaaktypenVoor(bron)`); een leesbron valt nooit
  terug op `zaaktypen`. Test: "een bedrijf met zaaktype X in `zaaktypen` en geen regel voor bron `b` ziet in `b` niets,
  ook niet de zaken van zaaktype X".
- **ZB-M2** (#1097) De validatie van `modules.machtigingsbereik` weigert een sleutel in `zaaktypenPerBron` die geen
  bronsleutel van de tenant is, en een niet-volledige UUID; de melding noemt pad en regel, geen waarde. Test: "een
  onbekende bronsleutel in `zaaktypenPerBron` weigert het opstarten".
- **ZB-M3** (#1097) Het bereik is een doorsnede, nooit een vervanging: een gevraagd zaaktypefilter (OpenProduct) wordt
  eerst met het bereik van die bron gefilterd (`filterZaaktypen`) en daarna als één `zaaktype__in` meegestuurd. Na
  ontvangst filtert de seam elke zaak op `staatToeZaaktype` voor haar bron (verdediging in de diepte; een zaaktype-URL
  zonder herkenbare UUID geldt als niet toegestaan). Tests: "OpenProduct met zaaktypen A en B voor een bedrijf met alleen
  A stuurt `zaaktype__in=[A]`"; "een bron die een zaak van zaaktype B teruggeeft ondanks het filter: de zaak komt niet in
  de lijst". Omdat dit een bestaand gebrek is, hoort het ook een eigen issue naar `main` te krijgen; dat besluit ligt
  bij de eigenaar (zie [Besluit](#besluit)).
- **ZB-M4** (#1099) Is het bereik voor een bron leeg, dan gaat er geen aanroep naar die bron (ook geen token-aanvraag)
  en is die bron géén ontbrekende bron: ze levert nul zaken, niet "onvolledig". Test: "bedrijf zonder regel voor `b`:
  `MockWebServer` van `b` krijgt nul aanvragen en `ontbrekendeBronnen` is leeg".
- **ZB-M5** (#1097) `uitgeslotenZaaktypen` staat per bron en geldt alleen voor die bron. Test: "een uitgesloten
  zaaktype-UUID van de hoofdbron sluit dezelfde UUID in de leesbron niet uit, en omgekeerd".

## 2. Zoeken op BSN in een tweede bron

*Historische beschrijving: dit is de stand vóór #1097 en #1100. Het detail en de download van een leesbron lopen sinds #1100 via `ZaakToegang` en `POST /zaken/_zoek` (ZB-Z5, ZB-Z7); alleen de hoofdbron gebruikt nog `GET /rollen`.*

Aanwezig (toen): de identiteit komt uit `PortalAuthentication` (`AuthenticationFilter.kt:32-35`); de query heeft geen argument
voor BSN of KvK (`ZaakQuery.kt:50-58`) en ArchUnit `AuthenticatieParameterRegels` dwingt de identiteitsparameter af. De
lijst zoekt met `POST /zaken/_zoek`, BSN in de body (`ZoekenImpl.kt:40-43`, `:146`). Het detail controleert eerst of er
een rol `initiator` voor de inwoner is (`ZakenApiService.kt:127-142`), maar doet dat met `GET /rollen` en het BSN als
**queryparameter** (`ZaakRollenImpl.kt:45`, `:95`). De download controleert rollen **zonder** `omschrijvingGeneriek`
(`ZakenApiService.kt:259-265`), het detail mét (`:133`): wie een andere rol heeft, kan een document downloaden van een zaak
waarvan het detail hem weigert. Alle vervolgresolvers (status, zaaktype, documenten, resultaat) halen een UUID uit een URL
en vragen die op bij de **hoofdbron**, ongeacht de host (`ZgwUrls.extractId`; `ZakenApiService.kt:170`,
`CatalogiApiService.kt:34`). Documenten kiezen hun koppeling wel op URL (`DocumentenApiClient.kt:66-71`).

| Categorie | Dreiging | Mitigatie |
|---|---|---|
| **S**poofing | Een identiteit uit een argument of uit de zaakreferentie in plaats van uit de sessie. | ZB-Z1 |
| **E**levation of privilege | IDOR: `/zaken/<sleutel>/<uuid>` met een zaak van een ander, een sleutel van een andere tenant, of een uuid van bron A met sleutel B. | ZB-Z2, ZB-Z3 |
| **E**levation of privilege | De leesbron negeert het rolfilter of combineert BSN en rol-omschrijving op verschillende rollen: de inwoner ziet zaken waar hij geen initiator is, of alle zaken. Of RX dat doet, is onbekend. | ZB-Z4 |
| **I**nformation disclosure | BSN in een URL (toegangslog van bron, gateway, proxy). Bestaat nu al voor de hoofdbron in de detail- en downloadcontrole. | ZB-Z5 |
| **I**nformation disclosure | Een vervolgresolver vraagt de UUID van een leesbron-object op bij de hoofdbron: bij een UUID-botsing toont het scherm gegevens van een andere zaak of een ander zaaktype. | ZB-Z3 |
| **I**nformation disclosure | Doelbinding: de bron levert zaken van een andere organisatie, of een document buiten de witlijsten. | ZB-Z6, ZB-Z7 |

**Eisen**

- **ZB-Z1** (#1097) De publieke functies van de seam nemen de identiteit alleen als `PortalAuthentication`; geen
  overload met BSN, KvK of vertegenwoordigde. Een zaakreferentie bevat alleen bronsleutel en uuid. Test: de ArchUnit-regel
  `AuthenticatieParameterRegels` slaagt voor de seam; review van #1097 controleert dat er geen tweede ingang is.
- **ZB-Z2** (#1100) De bronsleutel wordt alleen opgezocht in `modules.zaken.bronnen` van de tenant uit de
  `TenantContext`; een onbekende sleutel weigert zonder enige aanroep. Elke aanroep voor het detail (rollen, zaak,
  status, documenten) gaat naar de koppelingen van díe bron. Tests: "onbekende sleutel: geen aanvraag bij welke bron
  ook"; "uuid van bron A met sleutel B: alleen B wordt bevraagd en de inwoner krijgt de weigering"; "twee tenants
  (`TestTenants`): de sleutel van tenant B werkt niet bij tenant A".
- **ZB-Z3** (#1097, #1100) Een `Zaak` draagt haar zaakreferentie, gezet door de seam. Elke vervolgresolver neemt de
  bron van de ouder-`Zaak`, nooit uit een argument, en lost een URL uit een antwoord alleen op via een koppeling van die
  bron, op de volledige URL (`beheertUrl`/host-binding), nooit op de kale UUID. Tests: "status, zaaktype, resultaat en
  documenten van een leesbron-zaak gaan naar de hosts van de leesbron; de hoofdbron krijgt nul aanvragen"; "een
  zaaktype-URL van een leesbron-zaak die naar de host van de hoofdbron wijst, wordt geweigerd (`HOST_BINDING`)".
- **ZB-Z4** (#1097 voor de leesbron; #1099) Het rol-nafilter is gebouwd in [#1276](https://github.com/pinkroccade/nl-portal/pull/1276), verwijderd in [#1279](https://github.com/pinkroccade/nl-portal/pull/1279). Besluit (#1261, 2026-12-17): de bron is autorisator; de gemeentelijke applicaties geven bij een correcte vraag correcte antwoorden en een nafilter op rollen per zaak is te zwaar voor de load. De seam toetst het antwoord van een leesbron dus niet op een rol; wel stuurt ze `rol__omschrijvingGeneriek=initiator` en de identificatie uit de sessie mee in de zoekvraag. Voorwaarde voor het aanzetten van een leesbron in productie: bij de acceptatie bij RX (#1105) is aangetoond dat `POST /zaken/_zoek` met het BSN of KvK van een testpersoon geen zaak teruggeeft zonder initiatorrol voor die persoon.
- **ZB-Z5** (#1097 leesbron, #1100 detail en download) Geen BSN, KvK- of vestigingsnummer in een URL naar een leesbron:
  de toegangscontrole van het detail en de download gebruikt POST met de identificatie in de body, of haalt de zaak met
  rollen op en vergelijkt in de backend. Test: "`MockWebServer` van de leesbron ziet in geen enkele request-URL het BSN
  van de testpersoon". Voor de hoofdbron is dit een bestaand restrisico (zie [Restrisico's](#restrisicos)).
- **ZB-Z6** (#1097) Voor een bron kan een `bronorganisatie` (RSIN) worden geconfigureerd; is die gezet, dan laat de seam
  elke zaak met een andere `bronorganisatie` weg. Of dit verplicht wordt voor RX, volgt uit de spike (#1096). Test: "een
  zaak met een andere `bronorganisatie` dan geconfigureerd komt niet in de lijst en het detail weigert".
- **ZB-Z7** (#1100) Download per bron: dezelfde toegangsfunctie als het detail (voor de hoofdbron rol mét omschrijving; voor een leesbron alleen voor zover de bron het rolfilter toepast, ZB-Z4; bereik van die
  bron, uitgesloten zaaktypen van die bron), daarna de documentwitlijsten van de tenant via `DocumentenApiService`. De DRC
  van de leesbron is een `documentApis`-koppeling van de tenant; een document-URL op een andere host weigert. Tests:
  "een inwoner met alleen een niet-initiator-rol krijgt geen document, in hoofd- en leesbron"; "een document buiten de
  witlijst van de leesbron geeft dezelfde weigering als geen toegang".

## 3. Foutcodes en foutgedrag per bron

Aanwezig: `KoppelingException` heeft een generiek bericht met koppelingsnaam en `correlatieId`
(`KoppelingException.kt:75`); `problem` mag niet gelogd worden. `KoppelingClient` logt alleen status, soort en
referentie (`KoppelingClient.kt:273`). `lijstZonderMislukteBronnen` is het bestaande patroon voor "één bron faalt, de rest
blijft" (`KoppelingFaalbeleid.kt:49-62`). Per tenant en koppeling een eigen bulkhead (25) en circuit breaker
(`KoppelingBewaker.kt:39-96`, `KoppelingRegister.kt:125`); de timeout is één globale waarde van 30 seconden
(`KoppelingBewaker.kt:43`), dus nog geen deadline per bron. `pageSize` is onbegrensd in het schema
(`zaken/.../schema.graphqls:15`). `GraphQLExceptionHandler` geeft voor een `KoppelingException` `ex.message` door aan de
browser (`GraphQLExceptionHandler.kt:56`), en daarmee de koppelingsnaam.

| Categorie | Dreiging | Mitigatie |
|---|---|---|
| **T**ampering | Een bronfout wordt een lege lijst of "geen zaken": de inwoner denkt dat er niets loopt. | ZB-F1 |
| **I**nformation disclosure | BSN, zaak-URL of `problem.detail` van de bron in een log, `toString`, `ontbrekendeBronnen` of een melding. | ZB-F2 |
| **I**nformation disclosure | De systeemnaam (RX-Mission) bereikt de browser via de koppelingsnaam in het bericht of de bronsleutel in de URL. | ZB-F3 |
| **R**epudiation / beheer | Een weigering of bronfout wordt `ONBEKENDE_FOUT` met stacktrace; niet te herleiden zonder persoonsgegevens in de log. | ZB-F4, ZB-F5 |
| **D**enial of service | Een trage leesbron houdt het hele overzicht op tot 30 seconden; de inwoner ziet niets. | ZB-D1 |
| **D**enial of service | `page × pageSize` wordt per bron opgehaald (besluit 5): `page=1000, pageSize=1000` vraagt elke bron een miljoen zaken. De tweede bron verdubbelt dit en de N+1 op status en zaaktype vermenigvuldigt het. | ZB-D2, ZB-D3 |
| **D**enial of service | Een falende leesbron laat de breaker of bulkhead van de hoofdbron mee falen. | ZB-D4 |

**Eisen**

- **ZB-F1** (#1099) Een bron die faalt (elke `KoppelingException`, deadline, open breaker, limiet, host-binding, een
  401/403/5xx van de bron, en, tot #1141, de `ResponseStatusException` die `ZakenApiClient.uitvoeren` van een 401 of 404 maakte)
  komt in `ontbrekendeBronnen` en nooit als lege lijst zonder melding. Alle bronnen falen: `KOPPELING_FOUT` met
  `correlatieId`. `totalElements` telt alleen de bronnen die antwoordden en is een bovengrens, begrensd op `maxAantal` (#1291). Een bron die `ordering` negeert of waarvan niet te bewijzen is dat hij uitgeput is, wordt een ontbrekende bron (`TE_GROOT`) of zet `afgekapt`; alleen een uitgeputte bron (minder gegeven dan gevraagd, of `count` gelijk aan gelezen) is vrij van beide, ook zonder `count`. Tests: "leesbron 500: zaken van de hoofdbron en
  één ontbrekende bron"; "leesbron 401: idem, geen `ONBEKENDE_FOUT`"; "beide falen: `KOPPELING_FOUT`"; "lege lijst met
  ontbrekende bron: `content` leeg en `ontbrekendeBronnen` niet leeg".
- **ZB-F2** (#1099) Een ontbrekende bron bevat alleen bronlabel, `correlatieId` en een `reden` uit een gesloten enum
  (bijvoorbeeld `NIET_BEREIKBAAR`, `TE_TRAAG`, `GEWEIGERD`), nooit `message`, `problem`, status-URL of zaak-URL. De log
  noemt bronsleutel, soort en `correlatieId`, zoals `lijstZonderMislukteBronnen`. Domeintypen met een BSN of zaak-URL
  maskeren die in `toString`. Tests: "`ontbrekendeBronnen` bij een bron-404 met BSN in `detail` bevat het BSN niet";
  logcapture: "geen BSN en geen zaak-URL in de logregels van een geslaagde en een mislukte bevraging".
- **ZB-F3** (#1097) Bronsleutel en koppelingsnamen van een leesbron zijn functioneel (bijvoorbeeld `vergunningen`),
  niet de productnaam, omdat ze in de URL en in het bericht van `KOPPELING_FOUT` staan. Test: de voorbeeldconfiguratie en
  de compose-tenant (#1101) gebruiken geen productnaam; de documentatie (#1104) noemt de regel.
- **ZB-F4** (#1100) Geen `ResponseStatusException` in de seam of de detail-route. Een onbekende sleutel, een onbekende
  uuid, geen passende rol, een zaaktype buiten het bereik en een uitgesloten zaaktype geven één en dezelfde weigering
  (`GeenToegangException` → `GEEN_TOEGANG`, of één nieuwe bekende code; kies één). Zo verraadt het antwoord niet of de zaak
  bestaat. Tests: "elk van de vijf gevallen geeft dezelfde `extensions.code` en melding"; "geen enkel geval geeft
  `ONBEKENDE_FOUT`".
- **ZB-F5** (#1099) Een nieuwe code komt in `foutcodes.snapshot` (`FoutcodesTest`). Test: de snapshot bevat de code.
- **ZB-D1** (#1097 configuratie, #1099 gedrag) Elke bron heeft een deadline (standaard korter dan de globale 30
  seconden; waarde na de k6-baseline van #1096). Na de deadline wordt de aanroep geannuleerd (de plek in de bulkhead komt
  vrij) en is de bron een ontbrekende bron met `TE_TRAAG`. Test: "leesbron antwoordt na deadline + 1 s: de lijst komt
  binnen deadline + marge met de hoofdbron en één ontbrekende bron".
- **ZB-D2** (#1099) `pageSize` en `page × pageSize` zijn begrensd vóór elke aanroep (voorstel: `pageSize` ≤ 50 en
  `page × pageSize` ≤ 500; de waarden volgen uit #1096). Een `pageSize` boven de grens geeft een bekende fout met eigen code; een pagina voorbij
  `maxAantal` geeft sinds #1291 `afgekapt` in plaats van een fout (de inwoner hoort dat er meer is, P-17) en vraagt nooit meer dan `maxAantal`
  zaken per bron. Test: "`pageSize=1000` geeft de code en geen aanvraag bij welke bron ook"; "een pagina helemaal voorbij `maxAantal` geeft zonder aanvraag een lege pagina met `afgekapt`".
- **ZB-D3** (#1097) Status en zaaktype worden per bron gebatcht (besluit 9), niet per zaak opgehaald. Test: "een pagina
  van 20 zaken uit twee bronnen kost per bron een vast aantal aanvragen, onafhankelijk van 20" (telling in
  `MockWebServer`).
- **ZB-D4** (#1097) Elke bron heeft eigen koppelingen, dus eigen bulkhead en breaker per tenant (bestaand mechanisme,
  `KoppelingRegister.kt:125`). Test: "breaker van de leesbron open: de hoofdbron wordt gewoon bevraagd en de leesbron
  krijgt geen aanvraag".

## 4. Catalogi-cache

Aanwezig: nog geen cache. `CatalogiApiService` vraagt elk zaaktype en statustype per zaak op (`CatalogiApiService.kt:30-40`).
ADR 0017 staat vluchtige state toe onder drie voorwaarden; ADR 0021 maakt de runtime gedeeld tussen tenants, dus één
in-process cache bedient meerdere gemeenten.

| Categorie | Dreiging | Mitigatie |
|---|---|---|
| **I**nformation disclosure | Een sleutel zonder tenant of bron: tenant A krijgt het zaaktype van tenant B, of de hoofdbron het zaaktype van de leesbron bij een UUID-botsing. | ZB-C1 |
| **I**nformation disclosure | Per zaak opgehaalde gegevens (status met toelichting, rollen, resultaat) belanden in de cache en zijn dan buiten de request zichtbaar of langer bewaard dan nodig. | ZB-C2 |
| **D**enial of service | Een onbegrensde cache groeit met elke unieke URL die een bron teruggeeft. | ZB-C3 |
| **T**ampering | Een fout of leeg antwoord wordt gecachet en blijft de TTL lang zichtbaar; een gecompromitteerde bron zet misleidende tekst in een zaaktype die alle inwoners van de tenant zien. | ZB-C4, restrisico |

**Eisen**

- **ZB-C1** (#1097) De cachesleutel is (OIN uit de `TenantContext`, bronsleutel, volledige URL). Een entry wordt alleen
  gevuld via de catalogi-koppeling van die bron (host-binding). Tests: "twee tenants met dezelfde zaaktype-URL krijgen
  elk hun eigen antwoord"; "dezelfde UUID in hoofd- en leesbron geeft twee entries".
- **ZB-C2** (#1097) Alleen catalogusobjecten (zaaktype, statustype, resultaattype) gaan in de cache; geen zaak, status,
  rol, resultaat of document, en geen sleutel of waarde met een BSN. Test: een unittest op de cache-API, die alleen deze
  typen aanneemt (een type-parameter of een gesloten type, zodat iets anders niet compileert).
- **ZB-C3** (#1097) Begrensde omvang (`maximumSize`) en een TTL per bron uit de configuratie, met een standaard en een
  maximum dat de validatie afdwingt. Test: "een TTL boven het maximum weigert het opstarten"; "na de TTL volgt een nieuwe
  aanvraag".
- **ZB-C4** (#1097) Geen foutcaching: een fout, een 404 of een onbruikbaar antwoord komt niet in de cache, ook niet als
  `null`. Test: "eerste aanvraag 500, tweede 200: de tweede aanvraag gaat naar de bron en het resultaat wordt getoond".
- **ZB-C5** (#1099, #1102) Geen server-side cache van het overzicht of het detail (besluit 9). De sessiecache in de
  browser (Apollo `cache-first`; `useModuleQuery` zet geen `fetchPolicy`) bewaart een overzicht met een ontbrekende bron of `afgekapt` mét die velden en dus nooit als volledig; hij blijft staan tot "Opnieuw proberen" of herladen, ook als de bron weer antwoordt (te voorzichtig, nooit te stellig; zie `zaak.md`). De cache wordt geleegd bij uitloggen
  en bij het wisselen van vertegenwoordigde. Tests: "#1099: twee opeenvolgende `getZaken` geven twee aanvragen aan elke
  bron"; "#1102: na uitloggen staat er geen zakenlijst meer in de Apollo-cache".

## 5. Overig

| Categorie | Dreiging | Mitigatie |
|---|---|---|
| **S**poofing | Een nagemaakte bron of een `next`- of zaaktype-link naar een andere host krijgt het token. Aanwezig: host-binding op schema, host, poort en padprefix (`HostBinding.kt:31-49`); https verplicht in productie en acceptatie, ook voor de `tokenUrl` (`TenantRegels.kt:59`, `:77`, `:92`). `_zoek` volgt geen URL van de bron (`ZoekenImpl.kt:126-138`). | ZB-O1 |
| **S**poofing / **D**enial of service | Het token wordt per koppeling gecachet tot 30 seconden voor het verloopt (`KoppelingWebClientFactory.kt:234-245`, `:255`). Zonder `expires_in` geldt 60 seconden (`:254`). Gelijktijdige aanvragen bij verlopen halen elk een nieuw token (geen single-flight): bij drukte een piek op de IDP. De token-aanvraag zelf heeft geen eigen breaker. | ZB-O2, restrisico |
| **I**nformation disclosure | Een geheim of client-ID in de gedeelde basis of in het bestand van een andere tenant. Aanwezig: `GeheimVerwijzing` en `@NietErfbaar` (`TenantModel.kt:177-186`), `toString` zonder geheim (`:199`). | ZB-O3 |
| **T**ampering | Een bron met een andere ZGW-versie levert onverwachte velden of mist velden; een strikte lezer faalt, een te losse lezer toont onzin. | ZB-O4 |
| **R**epudiation | Achteraf niet vast te stellen welke bron welke zaak leverde. | ZB-O5 |

**Eisen**

- **ZB-O1** (#1097) Elke aanroep naar een bron gaat via `KoppelingClient` van een koppeling van die bron; geen eigen
  WebClient (ArchUnit `HttpClientRules`). Test: "een zaaktype- of status-URL op een andere host dan de bron wordt geweigerd
  zonder aanroep en zonder token" (`MockWebServer` op een tweede poort krijgt nul aanvragen).
- **ZB-O2** (#1097) Elke ZGW-component van een leesbron (zaken, catalogi, documenten) is een eigen koppeling met eigen
  credentials-verwijzing; het token van de ene koppeling gaat nooit naar de host van een andere. Test: "het token van de
  catalogi-koppeling komt niet in een aanvraag aan de ZRC".
- **ZB-O3** (#1097) `modules.zaken.bronnen` bevat geen credentials, alleen koppelingsnamen; de credentials staan onder
  `koppelingen` als `GeheimVerwijzing`. Een bron die naar een niet-bestaande koppeling verwijst, weigert het opstarten.
  Test: "bron met onbekende koppelingsnaam weigert het opstarten, met pad en zonder waarde in de melding".
- **ZB-O4** (#1098) Tolerante lezer: onbekende velden worden genegeerd; een ontbrekend verplicht veld maakt het antwoord
  `ANTWOORD_ONBRUIKBAAR` en dus een ontbrekende bron, geen lege lijst. Een niet-ondersteunde `zgwVersie` weigert het
  opstarten; een afwijkende `API-version`-header wordt gelogd zonder inhoud van het antwoord. Tests: "antwoord met een
  extra veld wordt gelezen"; "antwoord zonder `uuid` geeft een ontbrekende bron"; "`zgwVersie: 9.9` weigert het
  opstarten".
- **ZB-O5** (#1099) Elke aanroep per bron logt bronsleutel, soort uitkomst en `correlatieId`; geen verwerkingslog met
  identiteit in deze epic (alleen lezen, eigen zaken). Test: logcapture "een ontbrekende bron geeft één regel met
  bronsleutel en `correlatieId`".

## Eisen per ticket

| Ticket | Eisen |
|---|---|
| #1097 seam, `ZaakReferentie`, `modules.zaken.bronnen`, `zaaktypenPerBron` | ZB-M1, ZB-M2, ZB-M3, ZB-M5, ZB-Z1, ZB-Z3, ZB-Z5 (lijst), ZB-Z6, ZB-F3, ZB-D1 (configuratie), ZB-D4, ZB-O1 t/m ZB-O3 |
| #1099 samenvoegen, deadlines, `ontbrekendeBronnen`, foutcodes | ZB-M4, ZB-Z4, ZB-F1, ZB-F2, ZB-F5, ZB-D1 (gedrag), ZB-D2, ZB-C5 (server), ZB-O5 |
| #1100 detail met bron | ZB-Z2, ZB-Z3, ZB-Z5 (detail en download), ZB-Z7, ZB-F4 |
| #1101 mock en fixtures | scenario's voor ZB-F1 (500, 401, traag), ZB-Z4 (zaak zonder passende rol), ZB-M3 (zaak buiten filter) en ZB-Z6 (andere `bronorganisatie`); geen productnaam in sleutels (ZB-F3); alleen fictieve BSN's |
| #1102 frontend | ZB-C5 (sessiecache): melding bij een ontbrekende bron, nooit "geen zaken" als `ontbrekendeBronnen` niet leeg is; het bronlabel en nooit de sleutel als tekst |
| #1098 versies | ZB-O4 |
| #1113 catalogi-cache en batchen | ZB-D3, ZB-C1 t/m ZB-C4 |
| #1261 rol-nafilter (gebouwd in [#1276](https://github.com/pinkroccade/nl-portal/pull/1276), verwijderd in [#1279](https://github.com/pinkroccade/nl-portal/pull/1279); besluit: de bron is autorisator) | ZB-Z4 |
| #1262 ordering en paginering bij RX (open) | ZB-D2 en de samenvoeging; zie [Nog niet geverifieerd](#nog-niet-geverifieerd), punt 3 |
| #1105 acceptatie bij RX (open) | de punten onder [Nog niet geverifieerd](#nog-niet-geverifieerd) |

## Restrisico's

1. **BSN in de URL bij de hoofdbron.** Stand na #1100: de leesbronnen vragen de identificatie in de body van
   `POST /zaken/_zoek` (ZB-Z5). De rolcontrole van de hoofdbron stuurt het BSN nog als queryparameter naar `GET /rollen`
   (`ZaakRollenImpl.kt`, `StandaardZaakToegang.zaak`). Dat blijft open voor de hoofdbron.
2. **Bron als autorisator.** Welke zaken bij een BSN horen, bepaalt de bron. Besluit #1261 (2026-12-17): de seam vangt een genegeerd
   rol- of identiteitsfilter niet af; de gemeentelijke applicaties geven bij een correcte vraag correcte antwoorden, en een nafilter per
   zaak is te zwaar. Het restrisico is een bron die het filter negeert; dat wordt bij de acceptatie bij RX (#1105) uitgesloten.
3. **Gemachtigde burger.** Een burger die via machtiging handelt, krijgt `Bereik.Onbeperkt` (`Machtigingsbereik.kt:41`)
   en ziet dus ook de zaken van de vertegenwoordigde in de leesbron. Bestaand gedrag, niet gewijzigd.
4. **Cache poisoning.** Een gecompromitteerde leesbron kan tot de TTL misleidende tekst in een zaaktype tonen aan
   iedereen van de tenant. ZB-C1 beperkt het tot die bron en tenant; een korte TTL beperkt de duur.
5. **Token-piek op de IDP** bij gelijktijdig verlopen tokens (ZB-O2 lost dat niet op).
6. **Onvolledigheid die geen fout is.** Gebruikt RX een andere rol-omschrijving dan geconfigureerd, dan levert de bron
   nul zaken zonder fout. Alleen de acceptatie met een testpersoon (#1105) vangt dat.
7. **Bestaand gebrek in het bereikfilter** (ZB-M3) blijft op `main` bestaan tot het daar apart is opgelost.
8. **Ordering en paginering bij RX (#1262).** Niet geverifieerd. Negeert RX `ordering` of paginering op `_zoek`, dan kan de
   samengestelde lijst zaken missen of dubbel tonen. Een bron die `ordering` negeert en meer zaken heeft dan gelezen zijn, wordt
   nu herkend en gemeld als ontbrekende bron (`TE_GROOT`); een bron die paginering verkeerd uitvoert wordt daarmee niet herkend.
9. **Acceptatie bij RX (#1105).** De punten onder [Nog niet geverifieerd](#nog-niet-geverifieerd) zijn niet met een
   echte bron of testpersoon gemeten. De k6-meting voor de deadline (ZB-D1) en de begrenzingen (ZB-D2) ontbreekt ook.

## Besluit

- **Risiconiveau**: Hoog. Een tweede bron verdubbelt de plaatsen waar BSN en KvK-nummer heen gaan, en de toegang
  hangt af van filters die de bron moet toepassen. Het bestaande bereikfilter heeft een gat (ZB-M3) en het foutpad van het
  detail geeft `ONBEKENDE_FOUT` (ZB-F4). Met de eisen hierboven blijven de restrisico's 2, 4 en 5 als bewust
  geaccepteerd over.
- **Vervolgstap**:
  - Geen nieuwe ADR voor dit threat model. De seam, `zaaktypenPerBron` en `ontbrekendeBronnen` zijn omkeerbaar en staan
    in de epic. De in-process catalogi-cache valt naar het lijkt onder ADR 0017 (vluchtig, geen persoonsgegevens, TTL,
    werkt zonder cache door); dat is in #1097 te bevestigen. Een ADR is nodig als iemand toch het overzicht server-side
    gaat cachen (besluit 9) of de cache naar Redis verplaatst.
  - ZB-M3 is een bestaand autorisatiegebrek. Voorstel: een eigen issue en een fix naar `main` naast deze epic, omdat er
    nog niets in productie draait; de eigenaar beslist.
  - De eisen gaan letterlijk naar de werkpakketten van #1097 en #1099; #1100, #1101 en #1102 nemen hun regels over uit
    de tabel hierboven. De pijlen naar de leesbron en haar IDP staan sinds #1104 in `site/likec4`. De verwerkingsinvoer
    in `site/compliance` is in #1104 niet bijgewerkt; dat blijft een open punt voor de eigenaar.

## Nog niet geverifieerd

1. **Rol-omschrijving bij RX**: welke `omschrijvingGeneriek` (of `roltype`) RX voor de inwoner vastlegt, en of het
   `initiator` is. Open feit voor #1096 en #1105.
2. **Filters in `_zoek` bij RX**: of RX `rol__betrokkeneIdentificatie__natuurlijkPersoon__inpBsn`, `rol__omschrijvingGeneriek`,
   `zaaktype__in` en `zaaktype__not_in` ondersteunt, of de twee rolfilters op dezelfde rol slaan, en wat RX doet met een
   onbekend filter (negeren of 400). Ook niet geverifieerd voor Open Zaak.
3. **`ordering`, paginering en `expand=rollen` bij RX**, ook op het detail; nodig voor besluit 5, ZB-D2 en ZB-Z4 (#1096).
4. **Scheiding per organisatie bij OneGround**: of de client-credentials van een gemeente alleen zaken van die
   gemeente geven, en of `bronorganisatie` daarvoor bruikbaar is (ZB-Z6).
5. **Zoeken op KvK bij RX**: of RX bedrijfszaken heeft en welke identificatievelden (`kvkNummer` of
   `annIdentificatie`) het kent. De rolcontrole gebruikt nu altijd `annIdentificatie` (`ZaakRollenImpl.kt`), los van
   `nnpKvkQueryIdentificatoren`.
6. **Gedrag van de IDP**: levensduur van het token, `expires_in`, scopes, en of de token-URL buiten de cloud gateway
   loopt.
7. **De tolerante lezer van de koppeling**: `Mapper.kt:54` zet `FAIL_ON_UNKNOWN_PROPERTIES` uit, maar
   `KoppelingWebClientFactory` gebruikt de standaardcodecs van Spring (`:62`); of daar dezelfde instelling geldt, is niet
   nagekeken.
8. **De `fetchPolicy` en het legen van de Apollo-cache bij uitloggen** (ZB-C5). Nagelopen op 2026-12-17: `useModuleQuery`
   zet geen `fetchPolicy`, dus Apollo's standaard `cache-first`. Er is geen `clearStore` of `resetStore` in de frontend.
   Uitloggen is een formulier-POST (`logoutViaFormulier`), dus een volledige navigatie; de Apollo-cache wordt niet
   opgeslagen. Dat leegt de cache in de praktijk, maar het staat niet in een test. Of een wissel van vertegenwoordigde
   de cache leegt, is niet nagekeken.
9. **Of `Gebruiker.subject` een persoonsgegeven bevat**: `ZaakDocumentResource` logt het op debug (`:54`). Bij DigiD
   via Keycloak is het naar verwachting een Keycloak-id, niet het BSN; niet nagekeken.
10. **Of de detailweigering `ONBEKENDE_FOUT` geeft.** Beantwoord op 2026-12-17: de seam gooit alleen
    `GeenToegangException`, en `GraphQLExceptionHandler` zet die op `GEEN_TOEGANG` (`GraphQLExceptionHandler.kt:62`).
    `ZaakQueryIT` toetst dat voor een onbekende bronsleutel. De andere vier gevallen via GraphQL zijn niet getest.
11. **Of de GraphQL-laag een limiet op velden of aliassen heeft**; die is niet gevonden (ook open punt 6 in het
    [threat model afval](./afval-threat-model.md)). Zonder limiet vermenigvuldigt een request met aliassen ZB-D2.
12. **Of RX `uuid__in` toepast op `POST /zaken/_zoek`** (ZB-Z5, #1100): het detail van een leesbron zoekt de zaak zo, met de identificatie in de body. Negeert de bron het filter en staat de zaak niet op de eerste pagina, dan weigert het detail (fail closed, nooit een andere zaak); te meten bij de acceptatie bij RX.
