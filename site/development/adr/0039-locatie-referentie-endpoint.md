# 39. Locatie van het referentie-endpoint: statisch bestand per release

## Status

Geaccepteerd (2026-12-21, ticket [#1363](https://github.com/pinkroccade/nl-portal/issues/1363), epic
[#1354](https://github.com/pinkroccade/nl-portal/issues/1354)). De architect heeft optie B gekozen, de publieke
repo bevestigd en de aangepaste testeis van #1363 geaccepteerd.
Bouwt voort op [ADR 0038](./0038-configuratiereferentie-uit-kdoc-met-ksp.md) en
[ADR 0026](./0026-least-functionality-in-een-gedeelde-runtime.md).

## Context

`backend/schema/referentie.json` (ADR 0038) beschrijft elk configuratieveld van het tenantbestand: pad, type,
verplicht, `heeftStandaard`, `standaard` (alleen als ze betrouwbaar af te leiden is, nooit een tenantwaarde of geheim; ADR 0038 besluit 2), omschrijving. Het bevat nooit tenantwaarden. De config-viewer van Pink beheer (eigen
repo, alleen lezen, leest per gemeente de ArgoCD-ConfigMaps) wil die metadata naast de waarden tonen. #1363 moet
het bestand dus beschikbaar maken, en de plaats is moeilijk terug te draaien: zodra de viewer ervan afhangt, is die
plaats een contract met een andere repo.

Wat vaststaat:

- Het bestand hangt aan de code, niet aan een tenant of omgeving: één inhoud per release.
- ADR 0026 besluit 8 kent drie soorten route: publiek, sessie en beheer. Beheer bestaat alleen op de
  managementpoort (standaard 8091, Basic, optioneel mTLS, zie
  [beheer-modulestatus](../../hosting-en-configuratie/beheer-modulestatus.md)) en nooit op de applicatiepoort.
- Dezelfde veldnamen en omschrijvingen komen via #1362 al in de documentatiesite en staan in
  `tenant.schema.json`. De metadata is dus geen geheim dat nog moet worden beschermd; de vraag is vooral wie wat
  moet doen om hem op te halen en welk aanvalsoppervlak erbij komt.
- De ADR-opdracht noemde een securityarchitectuurdocument over de scheiding publiek/admin
  (`securityarchitectuur-scheiding-publiek-admin-score.md`); dat bestand staat niet in de repo. Deze ADR leunt
  daarom op ADR 0026 besluit 8 en niet op dat document.

## Opties

### A. Endpoint op de beheerpoort

Een nieuwe beheerroute (bijvoorbeeld `/actuator/referentie`) levert `referentie.json` uit de jar.

- **Toegang:** Basic (en optioneel mTLS), poort alleen intern bereikbaar, valt onder de bestaande
  `ManagementExposureGuard` en `RestEndpointAuthorizationIT`. Deny by default blijft gelden, maar de lezer heeft
  een beheerreferentie nodig.
- **Cache:** per versie goed te doen (`ETag` uit de buildhash, `Cache-Control: immutable` heeft weinig zin op een
  poort die geen cdn of browser ziet).
- **Beschikbaarheid:** alleen met een draaiende pod per gemeente of cel; wie de referentie van een nog niet
  uitgerolde versie wil, kan er niet bij.
- **Aanvalsoppervlak:** een extra route en een extra uitgang van de beheerpoort, plus een ADR-0026-uitzondering op
  "geen functies zonder noodzaak" in de runtime. Het is statische inhoud: het risico zit in de route en
  afhankelijkheden, niet in de data.
- **Viewer:** moet per cluster het netwerk en de beheerreferentie krijgen, terwijl hij nu alleen ConfigMaps leest.
  Dat verbreedt zijn rechten van "alleen lezen in Git/ArgoCD" naar "aanroepen van productiepods".
- **Onderhoud:** route, test, securityreview en documentatie van een beheerreferentie voor de viewer, bij elke
  wijziging van de beheerpoort.

### B. Statisch bestand per release

De releasebuild publiceert `referentie.json` als onveranderlijk artefact bij de release (bijvoorbeeld een bijlage
bij de GitHub-release en/of een vast pad op de documentatiesite per versie: `…/referentie/<versie>/referentie.json`).
De app serveert niets.

- **Toegang:** de plaats van publicatie bepaalt het. Geen route in de runtime, dus ADR 0026 hoeft niet te worden
  aangepast en er komt geen authenticatiepad bij. Is de bron openbaar, dan is het bestand openbaar; dat past bij
  het feit dat de documentatietabel (#1362) dezelfde inhoud toont. De repo is publiek (bevestigd door de architect), dus ook
  de releases en de site zijn dat.
- **Cache:** het artefact is per versie onveranderlijk; `Cache-Control: immutable` en een stabiele `ETag` komen
  van de hostingplek, zonder eigen code. Een nieuwe release is een nieuw pad.
- **Beschikbaarheid:** onafhankelijk van een draaiende tenant, pod of cluster; ook een nog niet uitgerolde versie
  is op te halen.
- **Aanvalsoppervlak:** geen nieuwe route in de gedeelde runtime. Informatielek: veldnamen onthullen
  configuratie-opties, maar die staan al in het schema en de documentatie.
- **Viewer:** leest de te draaien versie uit de ArgoCD-ConfigMap of het image-label, haalt
  `referentie/<versie>/referentie.json` op en cachet hem lokaal voor altijd. Geen toegang tot productiepods.
- **Onderhoud:** één publicatiestap in de release-workflow en een controle dat het bestand gelijk is aan het
  gecommitte `referentie.json` (of die controle al bestaat, is niet nagegaan). Het contract met de viewer is een
  URL-patroon en de `versie`-sleutel uit ADR 0038.

## Afweging

| Aspect | A. Beheerpoort | B. Statisch per release |
|---|---|---|
| Nieuw aanvalsoppervlak in runtime | ja, één route | nee |
| Referentie nodig voor lezer | beheerreferentie + netwerkpad | geen (of org-toegang) |
| Cache per versie | mogelijk, weinig nut | natuurlijk, `immutable` |
| Werkt zonder draaiende tenant | nee | ja |
| Bij een nog niet uitgerolde versie | niet te lezen | te lezen |
| Waarheid over wat de pod draait | ja | alleen via de versie |
| Onderhoudslast | route, test, review | publicatiestap |
| ADR 0026 (least functionality) | uitzondering nodig | ongemoeid |

Het enige wat A beter doet: het antwoord komt uit de draaiende pod. Dat is voor de viewer geen winst, want die toont
de gewenste configuratie uit ArgoCD en moet de referentie van de versie in die configuratie hebben, niet van de pod
die op dat moment nog draait.

## Besluit

**Optie B.** De releasebuild publiceert `referentie.json` per versie als onveranderlijk artefact; er komt geen
referentieroute in de applicatie en geen op de beheerpoort.

Redenen: het bestand hangt aan de versie, niet aan een tenant; B voegt geen aanvalsoppervlak toe aan de gedeelde
runtime (ADR 0026); de viewer houdt zijn alleen-lezen rol; en cachebaarheid en beschikbaarheid zijn gratis.

Voorwaarden:

1. Alleen veldmetadata (ADR 0038); een test op het artefact bewaakt dat er geen tenantwaarden in staan.
2. Toegangsregel: publiek, zoals de repo. Wordt de repo ooit privé, dan volgt de toegang de autorisatie van de plek.
3. Het pad bevat de versie; een gepubliceerde versie wordt nooit overschreven.
4. Voor B vervalt de testeis uit #1363 ("endpoint levert exact `referentie.json`, met versiegebonden
   cacheheaders") ten gunste van een releasetest: het gepubliceerde bestand is byte-gelijk aan het gecommitte.
   De securityreview van #1363 beperkt zich dan tot de publicatiestap en de toegang tot de plek.

## Gevolgen

- #1363 wordt een publicatiestap in de release-workflow plus documentatie van het URL-patroon voor de viewer.
- Kiest de architect toch A, dan hoort de route onder besluit 8 van ADR 0026 als beheerroute, met een
  `RestEndpointAuthorizationIT`-indeling en een ADR-aanvulling op `beheer-modulestatus`.
- Terugdraaien van B naar A kan zonder de viewer te breken zolang het URL-patroon blijft bestaan; andersom niet.
