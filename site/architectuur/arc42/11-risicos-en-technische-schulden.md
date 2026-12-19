# 11. Risico's en technische schulden

## 11.1 Uit de architectuurreview (deliverable 1, 2026-10-20)

Zie het bijgeleverde HTML-rapport voor de volledige onderbouwing per kandidaat (bestanden, voor/na,
deletion test). Samengevat, geordend op impact voor **nieuwe functionaliteit toevoegen** (de reden
waarom deze review is uitgevoerd):

| Risico/schuld | Impact op nieuwe functionaliteit | Kandidaat in review |
|---|---|---|
| Geen gedeelde HTTP-adapter voor ZGW-clients (auth-token-injectie en statuscode-mapping 10+ keer gedupliceerd; bij nader onderzoek bleken het zelfs 4 verschillende, deels ontbrekende foutafhandelingen) | Een nieuwe ZGW-integratie kopieert bestaande bugs mee; geen unit-testbaarheid zonder live API | #1 — **in uitvoering, zie [ADR 0002](../../development/adr/0002-zgw-client-consolidation.md)** |
| Losse `ResultPage<T>`-kopieën per module, waardoor een paginatiebug los per module gefixt moest worden | Een paginatiebug wordt los per module gefixt | **opgelost** in epic #1136: één `ResultPage` in core en een pager met uitkomsttype `Volledig`/`Afgekapt`; een ArchUnit-regel voorkomt nieuwe kopieën, zie [ADR 0030](../../development/adr/0030-koppelingen-een-implementatie-per-gedrag.md) |
| 20 bijna-identieke `*Page`-wrapperklassen (backend paginatie) | Een nieuwe resource-lijst voegt kopie #21 toe tenzij bewust vermeden | #2 |
| Geen gedeeld GraphQL-fragment voor de zaak-samenvatting (7x gedupliceerd) | Een veldwijziging aan "wat een zaak toont" moet 7x worden doorgevoerd | #3 |
| Geen data-fetching-hook-laag tussen pagina's en Apollo | Een nieuwe pagina herhaalt loading/error-boilerplate in plaats van een hook te hergebruiken | #4 |
| 8 bijna-identieke `*List`-componenten | Een nieuw resource-overzicht voegt kopie #9 toe | #5 |
| Parallelle, index-gekoppelde kolom-arrays (met een **al aangetroffen drift-bug**: een kolom mist in één kopie) | Nieuwe producttypes erven het risico op stille inconsistentie | #6 |
| 560-regelige `AccountPage` zonder tests, met zware branching | Een wijziging aan accountweergave is risicovol om te testen/reviewen | #7 |
| `ThemeMutatePage`/`ThemeHistoryPage` identiek op 3 regels na | Laag risico, snelle opruiming | #8 |

## 11.2 Overige, niet uit de codereview afkomstige risico's

- **SBOM-generatie is backend-only en release-only** (zie hoofdstuk 8.6): een kwetsbaarheid die
  alleen in een snapshot-/dev-afhankelijkheid zit, of alleen in de frontend, is niet zichtbaar in het
  huidige SBOM-proces. Wordt uitgewerkt in deliverable 5.
- **BIO2 is randvoorwaarde, maar nog niet per control getoetst** (zie hoofdstuk 2.3 en het
  [principeregister](../principes.md)): de principes noemen de controls die ze dragen; de toetsing per
  control volgt in de analyse van epic [#530](https://github.com/pinkroccade/nl-portal/issues/530).
- **Open punten van de BFF-authenticatie** (de sessieversleuteling van het BSN is gebouwd, #796; het restrisico van sleutel en Redis in één hand volgt uit epic #1311; BSN in de Keycloak-database #797 (opruimworkflow; back-ups open), WebKit-login in de CI-stack #788, Redis-geheugenalarm #785, Signicat-BSN (`nin`, `nin_type`) #550): zie de tabel in
  [8.1](./08-dwarsdoorsnede-concepten.md#81-authenticatie-en-autorisatie).
- **Geen productie-topologiedocument in déze repository** (zie hoofdstuk 7.4) — bemoeilijkt het
  inschatten van operationele risico's (schaalbaarheid, failover) vanuit dit document alleen.
- **Zaakbronnen (epic [#1086](https://github.com/pinkroccade/nl-portal/issues/1086)): open risico's.** De volledige lijst
  met eisen en hun stand staat in het [threat model zaakbronnen](../integraties/zaakbronnen-threat-model.md#stand).
  - **Bron als autorisator (ZB-Z4, [#1261](https://github.com/pinkroccade/nl-portal/issues/1261)).** De seam toetst het antwoord van een
    zaakbron niet op de rol van de inwoner. Het rol-nafilter is gebouwd in [#1276](https://github.com/pinkroccade/nl-portal/pull/1276), verwijderd in [#1279](https://github.com/pinkroccade/nl-portal/pull/1279). Besluit (#1261, 2026-12-17): de bron is autorisator; de gemeentelijke applicaties geven bij een correcte vraag correcte antwoorden en een nafilter op rollen per zaak is te zwaar voor de load. Bij de acceptatie bij RX (#1105) wordt aangetoond dat RX het rol- en identiteitsfilter toepast.
  - **Ordering en paginering bij RX ([#1262](https://github.com/pinkroccade/nl-portal/issues/1262)).** Niet geverifieerd.
    Past de bron `ordering` of paginering niet toe, dan kan de samengestelde lijst zaken missen of dubbel tonen.
  - **Acceptatie bij RX ([#1105](https://github.com/pinkroccade/nl-portal/issues/1105)).** Een aantal aannames over RX
    (rol-omschrijving, filters op `_zoek`, `uuid__in`, zoeken op KvK, de IDP, en of een client-credential alleen zaken van
    één gemeente geeft) is alleen met een testpersoon te meten. Tot die tijd gelden ze als niet geverifieerd.
  - **BSN en KvK naar elke bron.** Het gaat naar elke zaakbron van de tenant, ook als de inwoner daar geen zaken heeft.
    Dat is het doel "inzage in eigen zaken", mits elke bron van dezelfde gemeente is; dat is niet afgedwongen.
  - **Cache en tokens.** Een gecompromitteerde zaakbron kan tot de TTL (hoogstens een uur) misleidende tekst in een
    zaaktype tonen aan alle inwoners van de tenant. Bij gelijktijdig verlopen tokens is er geen single-flight, dus een
    piek op de IDP.
  - **BSN in de URL van de hoofdbron.** De rolcontrole van de hoofdbron stuurt het BSN als queryparameter naar `GET /rollen`.
    Dat blijft open tot die controle ook de POST-vorm van de leesbronnen gebruikt.

## 11.3 Wat hier bewust niet in staat

Risico's die specifiek zijn voor een individuele dependency-versie (bijv. "library X heeft CVE Y")
horen in de Dependency-Check-/Renovate-dashboards, niet hier — dit hoofdstuk beschrijft structurele
risico's, geen puntoplossingen die door bestaande tooling al worden gesignaleerd.

<!-- BEGIN GENERATED: technische-schuld -->
_Gegenereerd uit [`docs/capabilities.yaml`](https://github.com/pinkroccade/nl-portal/blob/main/docs/capabilities.yaml) via `mise run docs:capabilities`. Wijzig de YAML, niet dit blok; CI faalt als dit blok niet actueel is._

## 11.4 Technische schuld en capabilities onder twijfel (inventaris 2026-11-04)

### Technische schuld

| Id | Module | Omschrijving |
|---|---|---|
| geen | | |

### Capabilities met status twijfel, kandidaat-verwijderen of deprecated

| Capability | Status | Toelichting | Besluit / actie |
|---|---|---|---|
| `besluiten-inzien` | `twijfel` | Alleen veldresolvers; geen eigen ingangen meer (REST-download van besluitdocumenten verwijderd, #105), wel actief onderhouden (17 commits). |  |
| `product-referentiedata` | `twijfel` | 12 lijst/detail-operaties, geen enkele in frontend gebruikt; lijkt 1-op-1 API-doorgifte zonder consument. | Herbeoordelen zodra de OpenProduct-frontend (producten-inzien, product-themas, productacties) af is. |

### Ingangen met een eigen risicostatus

| Capability | Ingang | Status | Voorwaarde |
|---|---|---|---|
<!-- END GENERATED: technische-schuld -->
