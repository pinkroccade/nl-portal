# Retro: epic #1086, leesbronnen voor het zakenscherm

Terugblik op epic [#1086](https://github.com/pinkroccade/nl-portal/issues/1086) (het zakenscherm toont zaken uit meer dan één
ZGW-zaakbron; eerste leesbron RX-Mission), integratiebranch `feat/zaakbronnen-1086`, draft-PR
[#1087](https://github.com/pinkroccade/nl-portal/pull/1087). Ticket [#1106](https://github.com/pinkroccade/nl-portal/issues/1106).
De blauwdruk die hieruit volgt staat in [een volgende zaakbron aansluiten](./tweede-bron-op-bestaand-scherm.md).

::: warning Bron en betrouwbaarheid
Deze retro is geschreven op 2026-12-17 uit de repository, de epic-body, de ticketlijst en de lijst gemerged PR's op de integratiebranch.
Wat uit de opdracht van de eigenaar komt en niet per CI-run is nagelopen, staat als zodanig genoemd. **Niet vastgelegd, dus niet
in deze retro:** tokens per ticket en rol, en het aantal reviewrondes per ticket. De epic-werkwijze (§7) vraagt erom, maar er is geen
meetpunt: zie [Verbeterpunten](#verbeterpunten).
:::

## De omvang in feiten

- De eerste ticket-PR landde op 2026-12-11 (#1107, domeintaal) en de laatste op 2026-12-17 (#1268, docs): zeven dagen.
- Op de integratiebranch zijn ongeveer 35 PR's gemerged (`gh pr list --base feat/zaakbronnen-1086 --state merged`); twee daarvan
  zijn `main` die erin gesynct is (#1150, #1231).
- Het eigenlijke meerbronnenwerk zijn de tickets #1093 t/m #1104 plus #1113. Daarvoor kwamen zeven **voorlopers** uit de
  architectuurreview van de zakenmodule (#1110 t/m #1116), en zes issues **uit andere epics** reisden mee op dezelfde basis
  (#1129, #1136, #1189, #1190, #1191, #1200), zie de tabel in #1087.
- Besloten, geen open werk: het rol-nafilter (#1261) is gebouwd in [#1276](https://github.com/pinkroccade/nl-portal/pull/1276), verwijderd in [#1279](https://github.com/pinkroccade/nl-portal/pull/1279); de bron is autorisator. Open na de retro: #1105 (acceptatie bij RX, aan te tonen dat RX het rol- en identiteitsfilter toepast), #1262 (ordering en paginering bij RX) en de kleine #1269 t/m #1271.

## Wat ging goed

- **Eerst de basis, dan de bron.** De architectuurreview leverde zeven voorlopers op (één toegangsbeslissing voor lijst, detail en
  download #1111; een gedeelde bronaanroep zonder stille afkap #1112; de zaakidentiteit en de lijst als één frontendmodule #1114 en
  #1115; `onvolledig` in `useModuleQuery` #1116). Daardoor kostte de seam (#1097) en de samenvoeging (#1099) geen herontwerp van
  bestaande code. De tweede bron bleek zonder speciaal geval in de seam te passen.
- **Threat model vóór de bouw (#1095)** met genummerde eisen (ZB-…). Elk werkpakket kreeg zijn eisen letterlijk mee en het model heeft een
  kolom "stand per eis" met de testnaam. Dat maakte reviews toetsbaar en liet de open punten zichtbaar blijven in plaats van
  weg te vallen.
- **Domeintaal en schermontwerp vóór de pagina (#1093, #1094).** Het lijstscherm, de melding en het inwonerlabel stonden vast voordat
  de frontend begon; er kwamen geen nazorgtickets over aanspreekvorm of termen, zoals bij `afval`. (Gemeten als: geen zulke tickets
  in de lijst van de epic; niet apart onderzocht.)
- **Onvolledig is data, geen fout.** `ontbrekendeBronnen` met een gesloten `reden` en een `correlatieId` hield het scherm bruikbaar als één bron faalt, en een lege lijst met een falende bron is nooit "geen zaken" (e2e: Fenna).
- **Fail-closed op de detail- en downloadroute:** één `GEEN_TOEGANG` voor alle weigeringen, zodat het antwoord niet verraadt of een zaak bestaat.
- **Mock met scenario per testpersoon (#1101)** en een e2e die op de mock draait (#1103): normaal, fout, traag, leeg zonder herstart.
- **De ondersteuningsmatrix voor `zgwVersie` (#1098)** weigert een onbekende versie bij het opstarten; een versie erbij heeft een stappenplan.
- **Eén patroonticket eerst (#1097), de rest erna.** De volgorde uit de epic-body (ticket 5 vóór 6 t/m 9) hield de reviews klein.
- **Documentatie in de integratiebranch zelf (#1104)**, niet pas na de merge naar `main`.

## Wat kostte tijd

De onderstaande punten komen deels uit de overdracht van de eigenaar-sessie (gemarkeerd *overdracht*) en deels uit de repository
(gemarkeerd *repo*). Alleen *repo* is door mij nagelopen.

1. **Rode CI achteraf, doordat de volledige CI niet op de ticket-PR's draaide.** *Repo:* `.github/workflows/ci.yml` op de
   integratiebranch laat `pull_request` alleen toe voor `main` en `feat/afval-616`; `feat/zaakbronnen-1086` staat er niet in, terwijl
   de [epic-werkwijze §2](./epic-werkwijze.md#2-branches-en-de-ci-poort) dat voorschrijft. `gh run list --branch feat/zaakbronnen-1086`
   toont alleen `pull_request`-runs (CI, SonarCloud, secret-scan, mutation testing) op de draft-PR naar `main`. *Overdracht:* de
   jobs `validate / build-be` en de integratietests draaiden daardoor niet op de ticket-PR's. Gevolg, uit de titels van de PR's af te leiden en
   niet per run nagelopen: fouten die pas op de draft-PR zichtbaar werden en een eigen fix-PR kostten, zoals #1259 (testspiegel kent de
   eigenschap `deadline`), #1265 (taal vastzetten in `ZaakQueryIT`) en #1266 (copyright-kop en api-bundelbudget).
2. **Docker-authenticatie-flakes (overdracht).** Niet herleid tot een run of oorzaak; in een beperkte zoektocht op tickets vond ik er geen die dit vastlegt.
3. **Een gedeelde logmap (overdracht).** Parallelle sessies schreven naar dezelfde logbestanden. Dat past bij wat de epic-werkwijze
   (§6) en het projectbeleid al noemen (logs onder een unieke naam in de gedeelde map).
4. **Worktrees (overdracht).** Meerdere sessies tegelijk op één machine: gedeelde Gradle-daemons en `--stop`-effecten (epic-werkwijze §6), en
   `git worktree remove` dat onder Windows op diepe `node_modules`-paden faalt (`mise run worktree:opruimen`).
5. **De stand-tabel van de epic-PR liep achter (repo).** In #1123 staat: de tabel stond op "open" terwijl #1094, #1095 en #1110 al
   gemerged waren, en #1119 had een `Closes #1094` die niets sloot (een `Closes` naar een integratiebranch sluit niets). Opgelost door een
   regel in de epic-werkwijze (§2); een controle die de tabel afleidt volgt nog (zie [Verbeterpunten](#verbeterpunten)).
6. **Werk uit andere epics op dezelfde basis (repo).** #1129, #1136, #1189, #1190, #1191 en #1200 zijn in dezelfde branch gemerged. Dat
   maakt de draft-PR naar `main` lang en moeilijk te lezen, en de `Closes`-lijst bevat issues die niet bij de epic horen.
7. **`main` meermaals in de integratiebranch syncen (repo):** #1150 en #1231.
8. **Open ontwerpvragen uit het threat model (repo):** ZB-M3 (een bestaand gat in het bereikfilter op `main`), ZB-F4 (foutpad van het detail) en
   de vraag of de in-process catalogi-cache onder ADR 0017 valt. De derde is in #1113 beantwoord; de eerste staat als restrisico 7 in het threat model.

## Wat is niet geverifieerd

Geen enkel punt hieronder is tegen RX (preprod of productie) gemeten. De opdrachtgever heeft besloten dat de acceptatie bij RX
([#1105](https://github.com/pinkroccade/nl-portal/issues/1105)) vanaf productie gebeurt, niet in preprod; #1106 wacht daar niet op. De
punten blijven dus open tot er een testpersoon met zaken is.

| Onderwerp | Stand |
|---|---|
| **RX-gedrag in het algemeen** (paginering, `expand`, `/rollen`) | Niet geverifieerd. De mock geeft altijd één pagina en negeert `ordering`, `pageSize` en `expand`. |
| **`ordering=-startdatum` op `_zoek`** (#1262) | De portal stuurt het mee; alleen in ZRC 1.5.0 bevestigd. Negeert RX het en heeft de bron meer zaken dan `page × pageSize`, dan meldt de portal die bron als ontbrekend (`TE_GROOT`) in plaats van stil af te kappen (#1262). Dat RX `ordering` toepast is nog steeds niet geverifieerd. |
| **`uuid__in` op `_zoek`** | In de code gebruikt voor detail en controle; bij RX niet bevestigd. Fail closed: een genegeerd filter geeft een weigering, nooit een andere zaak. |
| **Rol-nafilter** (ZB-Z4, #1261) | Bewust niet (meer) gebouwd: gebouwd in [#1276](https://github.com/pinkroccade/nl-portal/pull/1276), verwijderd in [#1279](https://github.com/pinkroccade/nl-portal/pull/1279). Besluit #1261: de bron is autorisator, en `_zoek` kent geen `expand=rollen`. **Voorwaarde voor een leesbron in productie:** bij de acceptatie bij RX is aangetoond dat RX het rol- en identiteitsfilter toepast. |
| **ZB-Z7** (download per bron) | Niet getest: een document-URL van een leesbron op een andere host, een document buiten de witlijst van een leesbron en een inwoner zonder passende rol bij een leesbron-document. Voor een leesbron geldt het rolfilter alleen voor zover de bron het toepast (niet geverifieerd bij RX). |
| **ZB-F4** (één weigering) | Niet getest via GraphQL: de `extensions.code` van onbekende zaak, zaaktype buiten het bereik, uitgesloten zaaktype en andere bronorganisatie. "Geen passende rol" geeft een leesbron nooit zelf (ZB-Z4). |
| **ZB-D4** (eigen breaker per bron) | Niet getest: een open breaker; alleen "een falende leesbron laat de hoofdbron ongemoeid" is getest. |
| **ZB-O2** (token per koppeling) | Niet getest: dat het token van de ene koppeling niet naar een andere host gaat; alleen de tenantscheiding is getest. |
| **`API-version`, matrix, ETag** | Matrix `1.5` met ZRC 1.5, ZTC 1.3 en DRC 1.5 is een aanname uit de publieke standaard; niet bij RX gemeten. |
| **Deadline (10 s) en limieten (50 en 500)** | Beginwaarden; geen k6-meting tegen een bron. De k6-baseline van de bestaande zakenlijst is lokaal gemeten (p95 380 tot 750 ms, sterke spreiding). |
| **Scheiding per organisatie, rol-omschrijving, KvK-zaken** | Niet geverifieerd (threat model, "Nog niet geverifieerd" 1, 4 en 5). |
| **Doelbinding per bron** | Het BSN gaat naar elke bron van de tenant; niet geborgd dat een bron alleen zaken van deze gemeente geeft. |
| **Een GraphQL-integratietest met een falende bron** | Aanwezig (`ZaakBronnenFalendIT`, MockWebServer; #1262). Bewijst onze code, niet RX. |

## Wat de epic opleverde voor de werkwijze

- **Patroon "extra bron op een bestaand scherm"** is nu een eigen blauwdruk: [een volgende zaakbron aansluiten](./tweede-bron-op-bestaand-scherm.md).
- `Basisbranch:` in de epic-body en in de tickets (zie [Verbeterpunten](#verbeterpunten) voor het gebruik).
- `ModuleFlag.bronnen` met een opstartcontrole en de ArchUnit-regels voor koppelingen (uit #1136 en #1189) werden hier in de praktijk gebruikt.

## Verbeterpunten

1. **Zet de integratiebranch bij het aanmaken in `ci.yml`** (epic-werkwijze §2) en neem het in de aanmaak-checklist van de epic op. Een
   automatische controle ligt voor de hand (een job of mise-taak die faalt als een open draft-PR naar `main` een basisbranch heeft die niet in
   `on.pull_request.branches` staat). Eigen ticket; nog niet aangemaakt.
2. **Controle voor de stand-tabel en de `Closes`-regels.** Uit #1106: leid ze af uit `gh pr list --base <integratiebranch> --state merged`
   zodat de tabel niet handmatig veroudert. Eigen ticket, niet voor deze epic; nog niet aangemaakt.
3. **Regel `Basisbranch:` in de tickets nagelopen.** Steekproef: de epic-body en tien tickets (#1098, #1101, #1104, #1105, #1106, #1261, #1262,
   #1269, #1270, #1271) hebben de regel. De overige tickets zijn niet nagelopen. Of elke ticketbouwer er daadwerkelijk zijn branch van afsneed, kan ik uit de
   repository niet vaststellen; de PR-lijst toont wel dat alle PR's die ik zag de integratiebranch als basis hebben.
4. **Meet tokens en rondes per ticket.** Er is geen plek waar dat nu wordt vastgelegd. Het verbruikslog van `agent:uitbesteden`
   ([#909](https://github.com/pinkroccade/nl-portal/issues/909), voortgang in [#911](https://github.com/pinkroccade/nl-portal/issues/911)) dekt alleen uitbestede runs, niet het werk van Claude of Opus. Tot er een meetpunt is, laat de retro dit
   getal weg in plaats van het te schatten.
5. **Houd andere epics van een integratiebranch af**, of noem ze apart in de epic-PR. De zes meegereisde issues maakten de epic-PR onoverzichtelijk.
6. **Schrijf de bewijseisen per bron vooraf in het threat model** (zie de [blauwdruk](./tweede-bron-op-bestaand-scherm.md#bewijs-voor-productie)), zodat "aanzetten in productie" een toetsbaar moment is.

## Open vervolgwerk

| Issue | Onderwerp | Prioriteit |
|---|---|---|
| [#1261](https://github.com/pinkroccade/nl-portal/issues/1261) | Rol-nafilter voor leesbronnen (ZB-Z4) | Besloten: niet gebouwd, de bron is autorisator (gebouwd in #1276, verwijderd in #1279). Wat blijft is de acceptatie bij RX (#1105), die het aanzetten in productie blokkeert |
| [#1262](https://github.com/pinkroccade/nl-portal/issues/1262) | Ordering en paginering bij RX, limieten, IT met een falende bron | Hoog |
| [#1269](https://github.com/pinkroccade/nl-portal/issues/1269) | `GLOSSARY.md`: bronsleutel | Klein |
| [#1270](https://github.com/pinkroccade/nl-portal/issues/1270) | Bronsleutel die botst met gereserveerde routes weigeren | Klein |
| [#1271](https://github.com/pinkroccade/nl-portal/issues/1271) | Bronlabel valt terug op `nl` zonder `Accept-Language` | Klein |
| [#1105](https://github.com/pinkroccade/nl-portal/issues/1105) | Acceptatie bij RX (vanaf productie) | Mens |

Geen ADR: de seam, `zaaktypenPerBron` en `ontbrekendeBronnen` zijn omkeerbaar en staan in de epic; het threat model besluit dat ook.
Een ADR volgt pas als iemand het overzicht server-side gaat cachen of de cache naar Redis verplaatst (zie ADR-criteria in de [index](../adr/index.md)).
