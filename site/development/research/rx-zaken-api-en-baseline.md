# RX-zaaksysteem (ZGW): publieke API-feiten en baseline van de zakenlijst

Geraadpleegd op: 2026-12-16. Onderzoek voor #1096 (onderdeel van epic #1086, leesbronnen voor het zakenscherm), gebruikt door #1097 (patroonticket, `ZaakBron`-seam) en #1113 (batchen, catalogi-cache).

> **Stand op 2026-12-17.** Dit is een momentopname van het onderzoek. Sindsdien zijn de versiematrix (#1098), de deadline per bron en de ontbrekende bronnen (#1099) en de zaakbron-mock (#1101) gebouwd. De punten in sectie 2 en 4 die hier "niet geverifieerd" heten, zijn nog steeds niet bij RX gemeten. Het overzicht per onderwerp, met de stand van de code, staat op [ondersteunde ZGW-versies](../../architectuur/integraties/ondersteunde-zgw-versies.md#wat-is-geverifieerd-en-wat-niet).

## Samenvatting

- **De spike tegen RX preprod is niet uitgevoerd.** Er is geen toegang tot de testtenant en geen testpersoon met zaken. Alles in sectie 2 komt uit publieke documentatie van de VNG-standaard en van OneGround (de leverancier achter RX-Mission). Wat niet publiek te vinden was staat als **niet geverifieerd** en moet bij RX zelf gemeten worden (sectie 4).
- **`ordering`** op `GET /zaken` is in ZRC 1.5.0 bevestigd, met `startdatum` en `-startdatum`. Of RX het ook zo ondersteunt is niet geverifieerd. Besluit 5 van de epic (samengevoegd op startdatum aflopend) kan dus niet blind op `ordering` bij de bron rusten.
- **Paginering:** de standaard kent alleen `page`. Een `pageSize`-parameter staat niet in de ZRC- en ZTC-spec. Een bron mag dus niet op `pageSize` rekenen; volg `next`-links. De paginagrootte van RX is onbekend.
- **`_zoek` met `expand`:** `expand` op `_zoek` ontbreekt in de 1.5.0-spec en kwam volgens de release notes in 1.5.1. Of `expand=rollen` geldig is, is niet bevestigd.
- **Baseline:** de huidige zakenlijst (`getZaken`) haalt lokaal bij 10 gelijktijdige gebruikers een p95 van 380–750 ms (mediaan van de drie runs: 576 ms). De runs lopen sterk uiteen en de nevenoperaties (taken, profiel) zijn in dezelfde runs ook trager dan de baseline van 2026-11-18. De meting is daarom een indicatie, geen nieuwe vaste baseline (sectie 3).

## 1. Bronnen

| Bron | Soort | Wijze van raadplegen |
|---|---|---|
| [ZRC 1.5.x OpenAPI](https://raw.githubusercontent.com/VNG-Realisatie/gemma-zaken/master/api-specificatie/zrc/1.5.x/openapi.yaml) (`info.version` 1.5.0) | Primair, de standaard | In blokken van 100k tekens gelezen via een samenvattende tool; delen niet gezien |
| [ZTC 1.3.x OpenAPI](https://raw.githubusercontent.com/VNG-Realisatie/gemma-zaken/master/api-specificatie/ztc/1.3.x/openapi.yaml) (`info.version` 1.3.0) | Primair, de standaard | Alleen het eerste blok (0 tot 100.000 tekens) |
| Release notes [Zaken](https://vng-realisatie.github.io/gemma-zaken/standaard/zaken/release_notes.html), [Catalogi](https://vng-realisatie.github.io/gemma-zaken/standaard/catalogi/release_notes.html), [Documenten](https://vng-realisatie.github.io/gemma-zaken/standaard/documenten/release_notes.html) | Primair | Gelezen. ZRC 1.6.x en DRC 1.6.0 gaven geen eigen pagina (404) |
| [Gedragsspecificatie ZRC 1.7.0](https://vng-realisatie.github.io/gemma-zaken/standaard/zaken/zrc/1.7.x/1.7.0/specification.html) | Primair | Gelezen |
| [Caching (achtergronddocumentatie)](https://vng-realisatie.github.io/gemma-zaken/themas/achtergronddocumentatie/caching) en [versiebeheer](https://github.com/VNG-Realisatie/api-beheer/blob/master/versiebeheer.md) | Primair | Gelezen |
| OneGround: [changelog](https://dev.oneground.nl/changelog), [api-versions](https://dev.oneground.nl/docs/general/api-versions), [version-header](https://dev.oneground.nl/docs/general/version-header), [cases/introduction](https://dev.oneground.nl/docs/cases/introduction) | Primair, de leverancier | Gelezen; changelog-items grotendeels via het overzicht, niet elk detail |
| [Open Zaak `api.py`](https://raw.githubusercontent.com/open-zaak/open-zaak/master/src/openzaak/conf/includes/api.py), [vng-api-common caching](https://commonground-api-common.readthedocs.io/en/stable/ref/http_caching.html) | Primair, een andere implementatie | Gelezen. Alleen implementatiegedrag; geen bewijs voor RX |
| k6-metingen (sectie 3) | Eigen meting | Lokale stack, zie sectie 3 |

Let op de leesmethode: de pagina's en OpenAPI-bestanden zijn via een samenvattende tool gelezen, niet regel voor regel. "Geverifieerd" betekent hier: gelezen in de genoemde bron, niet getest tegen een draaiende server. De VNG-repo heet nu `gemma-zaken`; `zaken-api` geeft 404.

## 2. API-feiten per onderwerp

### 2.1 `ordering`

| Vraag | Bevinding | Status |
|---|---|---|
| `GET /zaken` (ZRC 1.5.0) | Parameter `ordering` (array, `form`, niet geëxplodeerd). Waarden: `startdatum`, `einddatum`, `publicatiedatum`, `archiefactiedatum`, `registratiedatum`, `identificatie`, elk ook met `-` ervoor voor omgekeerd. | Geverifieerd |
| `POST /zaken/_zoek` | De body `ZaakZoek` heeft ook een veld `ordering`. De toegestane waarden zijn niet uitgelezen. | Veld geverifieerd, waarden niet |
| Andere lijsten (`/rollen`, `/statussen`, `/resultaten`, ZTC-lijsten, DRC) | In de gelezen blokken geen `ordering`. Niet uitputtend nagelopen. | Deels |
| Standaardvolgorde zonder `ordering` | De standaard zegt er niets over. OneGround meldt (changelog 2026.11.11) een fix omdat een ZTC-lijst bij paginering items kon overslaan; sorteren op id is toegevoegd. Reken dus niet op stabiele volgorde zonder expliciete `ordering`. | Geverifieerd (changelog) |
| RX/OneGround | Geen publieke documentatie die `ordering` beschrijft; de docs verwijzen naar "volgt de VNG-standaard". | **Niet geverifieerd** |

### 2.2 Paginering

- Alleen `page` (integer, "een pagina binnen de gepagineerde set resultaten"). Een `pageSize` of vergelijkbare parameter staat niet in de gelezen delen van de ZRC- en ZTC-spec. Geverifieerd (ZTC alleen het eerste blok).
- Responsevorm: `count`, `next`, `previous`, `results`. `next` en `previous` zijn een absolute URI (voorbeeld `?page=4`) of `null`. Geverifieerd.
- Enkele ZRC-lijsten (`/zaakinformatieobjecten`, `/zaakcontactmomenten`, `/zaakverzoeken`) zijn gewone arrays zonder paginering. Een lezer moet beide vormen tolereren. Geverifieerd.
- De standaard noemt geen paginagrootte. Open Zaak gebruikt 100 (`PAGE_SIZE`), dat is een implementatiekeuze. De Logius-pagineringsmodule kent `page` en `pageSize`, maar dat is een algemene regel, geen ZGW-eis.
- Paginagrootte en maximum van RX/OneGround, en of `pageSize` wordt geaccepteerd: **niet geverifieerd.**

Gevolg voor besluit 5 ("elke bron levert `page × pageSize`"): de bron-client mag niet aannemen dat de bron `pageSize` kent. Moet de seam `page × pageSize` records ophalen, dan volgt hij de `next`-links tot dat aantal, of hij haalt vaste pagina's van de bron op en kapt zelf af. Dat is een ontwerpkeuze voor #1097, afhankelijk van de meting bij RX.

### 2.3 `_zoek` en `expand`

- `POST /zaken/_zoek` (ZRC 1.5.0): vereist `Accept-Crs` en `Content-Crs` (`EPSG:4326`), parameter `page`, scope `zaken.lezen`, antwoord `PaginatedZaakList`. Geverifieerd.
- Filters in `ZaakZoek` (geen enkel verplicht): onder meer `rol__betrokkeneIdentificatie__natuurlijkPersoon__inpBsn`, `zaakgeometrie`, `uuid__in`, `zaaktype__in`, `startdatum__gte`, `einddatum__isnull`, `ordering`. De lijst kan onvolledig zijn. Het BSN-filter staat in de POST-body, niet in de querystring; dat is de reden voor `_zoek`.
- `expand` in de standaard: nieuw in ZRC 1.5.0 voor `GET /zaken` (kommagescheiden, geneste resources met puntnotatie, bijvoorbeeld `zaaktype, status, status.statustype`), resultaat in `_expand`. Voor `_zoek` kwam `expand` volgens de release notes in 1.5.1 (#2345). Hoe dat is gemodelleerd (query of body) is **niet geverifieerd**: de gelezen 1.5.0-spec bevat het niet.
- `expand=rollen` als geldige waarde: **niet bevestigd.** `rollen` is een leesveld met URL's in `Zaak`; alleen andere expand-voorbeelden zijn gelezen.
- `fields` op `_zoek` is nieuw in 1.7 en sluit `expand` uit. Geverifieerd (gedragsspecificatie en release notes).
- Bij een ongeldig expand-attribuut geeft de gedragsspecificatie 404 (zrc-027, zrc-028). Een bron-client moet dat als fout van die bron behandelen, niet als "geen zaken".
- OneGround: ZRC 1.7.0 is actief (ZRC 1.5.1 in onderhoud), `_zoek` kreeg `fields` (changelog 2026.10.6), expand naar ZTC is toegevoegd. Er was een casing-fout in expand-sleutels (hersteld in 2026.8.26). Een lezer moet dus tolerant zijn voor de casing van `_expand`-sleutels. Gelezen via het changelog-overzicht; de detailpagina's niet allemaal.
- Of RX/OneGround `expand=rollen` en het BSN-filter op `_zoek` ondersteunt: **niet geverifieerd.**

### 2.4 `API-version` en ETag

- Elke gelezen response heeft de header `API-version` (voorbeeld `1.2.1`). De volledige versie komt in die header terug; alleen de major staat in de URL (versiebeheer van de VNG). Geverifieerd.
- OneGround raadt af om `Api-version` in een request mee te sturen en staat een versie hooguit één boven of onder de huidige toe. De waarde in een response is dus niet gegarandeerd gelijk aan de gevraagde. Geverifieerd (version-header-pagina, bijgewerkt 2026-01-22).
- De werkelijke `API-version`-waarde van RX: **niet geverifieerd.** Epic-besluit 4 (een afwijkende header loggen) blijft zonder meting een signaal, geen validatie.
- ETag en `If-None-Match`: in de gelezen spec alleen op detail-GET en HEAD (304 bij overeenkomst, sterke vergelijking), niet op lijst-endpoints. Open Zaak geeft geen ETag bij een `expand`-request. Of RX een ETag levert op `/zaken` of `/zaken/{uuid}`: **niet geverifieerd.** Een ETag-gebaseerde cache voor de zakenlijst is dus niet te onderbouwen; epic-besluit 9 (geen server-side cache van het overzicht) blijft staan.

### 2.5 Versieverschillen voor een tolerante lezer (besluit 4)

- ZRC 1.5.0: `zaaktype` van een bestaande zaak kan wijzigen (#2223); cache dus niet op de zaaktype-URL per zaak als onveranderlijk.
- ZRC 1.5.1: verplichte velden in PATCH optioneel; `expand` op `_zoek`. ZRC 1.7.0: notities, `fields` op `_zoek`. ZRC 1.8.0: PUT op `/rollen`. ZRC 1.6.0: niet gelezen.
- ZTC 1.3.0: historiemodel (`status` standaard `definitief`: lijsten tonen alleen definitieve versies). ZTC 1.4.0: `Any`-properties vervangen door expliciete attributen, enkele velden deprecated. Veldniveau van `zaaktype` tussen 1.3 en 1.4 niet geverifieerd.
- DRC 1.5.0: `inhoudIsVervallen` toegevoegd. DRC 1.6.0 niet gelezen.
- Gelezen `Zaak` (1.5.0): `status`, `resultaat`, `einddatum` en `hoofdzaak` zijn nullable, `status` is een URL. Een lezer mag op `null` en ontbrekende `_expand` niet falen.
- OneGround ondersteunt ZRC 1.7.0 (actief), ZRC 1.5.1 (onderhoud, gepland voor verwijdering), ZTC 1.4.0 (actief), ZTC 1.3.1 (onderhoud), DRC 1.5.0 (onderhoud) en DRC 1.7.0 (actief) (api-versions, bijgewerkt 2026-12-11). Dat beantwoordt de epic-vraag naar de releasedata van ZRC 1.7.0 en ZTC 1.4.0 niet volledig: de standaard noemt ZRC 1.7.0 op 2026-06-09 en ZTC 1.4.0 op 2026-10-12; de datum waarop OneGround ze aanbood staat alleen als "volledig ondersteund per 2026-11-11" (ZRC) en "actief per 2026-12-11" (ZTC) in de changelog.

## 3. Baseline van de huidige zakenlijst

### Opzet

- Test: bestaande k6-journeys (`mise run perf:meet`), profiel load, piek 10 gebruikers, 3 runs. De operation `getZaken` vraagt `getZaken(page: 1, pageSize: 10)` met per zaak de status en het statustype; `getZaak` is het detail (zaaktype, status, geschiedenis, statustypen, documenten).
- Omgeving: lokaal, Windows 11 + Docker Desktop, 16 logische processoren, stack uit de sources zonder tracing (`perf:stack-up`), commit van de integratiebranch `feat/zaakbronnen-1086` op 2026-12-16 (tip `ebe361bfa`). De bron is lokaal Open Zaak met de perf-seed: 10 testgebruikers, 5 zaken per gebruiker (`PERF_SEED_ZAKEN`, standaard 5).
- Tijdens de meting draaiden andere sessies op dezelfde machine; er is niet geïsoleerd gemeten.

### Resultaat (p95 in ms per run, fouten 0% in alle runs)

| Operation | Run 1 | Run 2 | Run 3 | Mediaan | Baseline 2026-11-18 |
|---|---|---|---|---|---|
| `getZaken` | 380,6 | 752,3 | 576,1 | 576,1 | 308,8 |
| `getZaak` | 429,4 | 1027,6 | 704,9 | 704,9 | 319,4 |
| `getTakenV2` (controle) | 52,2 | 141,8 | 81,2 | 81,2 | 39,6 |
| `getPersoonV2` (controle) | 39,0 | 1057,5 | 83,0 | 83,0 | 33,3 |

Mediaan van de responstijd per operation, run 1 en 3: `getZaken` 160 en 198 ms, `getZaak` 196 en 245 ms, `getTakenV2` 25 en 28 ms.

### Lezing

- De baseline in `performance/baseline/load.json` (2026-11-18) is **niet vervangen**: `getTakenV2` en `getPersoonV2` hebben niets met de zaken-koppeling te maken en zijn in dezelfde runs ook 2 tot 3 keer trager. Dat wijst op ruis van de machine, niet op een regressie in de zakenkoppeling. Run 1 komt het dichtst bij de baseline.
- Voor #1113 is de bruikbare uitkomst de **verhouding**: `getZaken` en `getZaak` zijn een orde van grootte trager dan `getTakenV2` (mediaan ±160–250 ms tegen ±25 ms). Daar zit de ruimte voor batchen en een catalogi-cache.
- **Beperking van deze baseline voor #1113:** de seed heeft 5 zaken per gebruiker en `getZaken` vraagt 10 per pagina. De N+1 per zaak (status en zaaktype) weegt hier dus maar 5 aanroepen zwaar. Om de winst van batchen te laten zien, draai #1113 met `PERF_SEED_ZAKEN=25` of hoger en leg die baseline vast voor en na de wijziging. Deze meting moet dan op een rustige machine, of op de nachtelijke runner, gebeuren.
- Er is niet gemeten wat een falende of trage bron doet (besluit 7); daarvoor is een mock-container nodig (ticket 9) of RX zelf.

## 4. Nog te verifiëren bij RX (preprod, mens)

Voor #1097 en #1113 nodig, in volgorde van belang:

1. Ondersteunt `GET /zaken` bij RX `ordering=-startdatum`, en is de volgorde bij gelijke startdatum stabiel?
2. Paginagrootte van RX, ondersteuning van `pageSize`, en of `next` altijd een absolute URL is die de parameters behoudt.
3. `_zoek` met de BSN-filter: welke filters werken, en `expand=rollen` (of een alternatief voor het ophalen van rollen).
4. Werkelijke `API-version`-waarde per component, en of `ETag` wordt meegegeven op `/zaken` en `/zaken/{uuid}`.
5. Responstijd van RX voor de zakenlijst en een zaak met statusverwijzingen, zodat de deadline per bron (besluit 7) onderbouwd wordt.
6. Een testpersoon met zaken (zie "Nog niet geverifieerd" in epic #1086).

## 5. Wat dit betekent voor het ontwerp

- De seam moet `page × pageSize` samenstellen zonder aan te nemen dat de bron `pageSize` kent (sectie 2.2).
- Sorteren op startdatum moet aan de bron gevraagd worden (`ordering`), met de samenvoeging als vangnet: stabiele tiebreak zelf bepalen.
- `_expand`-sleutels, `null`-velden en lijsten die een gewone array zijn mogen niet tot een fout leiden (tolerante lezer, besluit 4).
- Een ETag-cache is niet te onderbouwen; blijf bij de cachebesluiten van de epic.
