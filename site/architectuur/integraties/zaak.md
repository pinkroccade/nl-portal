---
status: needs-review
---

# Zaak

Mijn lopende zaken worden getoond voor klanten. De informatie wordt uit de bron OpenZaak gehaald. Voor natuurlijk personen gebeurt dit op basis van het BSN, voor organisaties op basis van het KVK-nummer.

De architectuur gaat uit van het gebruik van 1 installatie van OpenZaak binnen de organisatie. Alle interne zaak- en taakapplicaties registreren de zaak-meta gegevens in OpenZaak, waarmee deze inzichtelijk worden voor de klant. Dit beschrijft de situatie vóór de zaakbronnen. Of deze aanname blijft nu een tenant meer dan één zaakbron kan hebben, moet de opdrachtgever nog bevestigen; zie hieronder.

Van een Zaak wordt de meta-informatie getoond, zoals aanvraagdatum, zaakstatus en behandelaar. Verder gekoppelde informatie, waaronder documenten.&#x20;

![zaak-meta-informatie](./img/zaak-meta-informatie.png)

#### Track & Trace

Een onderdeel van het zakenoverzicht is de Track & Trace functionaliteit. Organisaties worden veel gebeld en gemaild met verzoeken voor informatie met betrekking tot lopende zaken. Met track en trace willen we dit inzichtelijk maken zodat mensen weten wat de huidige status is, en idealiter ook nog hoe lang het nog duurt tot de zaak is afgerond. In NL Portal kunnen we gedetailleerde zaakstatussen en substatussen tonen en daarbij ook een tijdslijn van de verwachte doorloop.

#### Zaakbronnen

Een tenant kan meer dan één ZGW-zaakbron hebben, onder `modules.zaken.bronnen` in het tenantbestand. Bij meer dan één bron moet `modules.zaken.hoofdbron` gezet zijn. De hoofdbron geldt voor een verwijzing naar een zaak zonder bron, zoals een bestaande taak die alleen een zaaknummer kent; verder zijn de bronnen gelijkwaardig. Een leesbron levert alleen zaken voor het zakenscherm; taken, klantcontacten en producten gebruiken haar niet (zie het [glossarium](../../development/glossarium.md)). De zaakbronnen zijn gebouwd in epic [#1086](https://github.com/pinkroccade/nl-portal/issues/1086). De acceptatie bij RX (#1105) staat nog open.

**Wat de inwoner ziet**

- **Eén lijst** met de zaken van alle bronnen, nieuwste eerst. De lijst toont niet uit welke bron een zaak komt.
- **Een melding bij een onvolledig overzicht.** Antwoordt een bron niet, dan blijven de zaken van de andere bronnen staan. Boven de lijst komt een melding dat het overzicht mogelijk niet compleet is, met het bronlabel van de bron die ontbreekt, een referentienummer en de knop "Opnieuw proberen". Een lege lijst met een ontbrekende bron toont nooit "geen zaken".
- **Een foutmelding als alle bronnen falen**, in plaats van de lijst. Dat is het bestaande foutpad `KOPPELING_FOUT`, met een referentienummer.
- **Het bronlabel in het detail.** Het zaakdetail toont de bron met het bronlabel uit de configuratie, in de taal van de inwoner. De systeemnaam van het zaaksysteem komt niet in het scherm voor, en de bronsleutel staat niet als tekst in het scherm.

**Hoe de bronnen samengevoegd worden**

- Elke bron krijgt dezelfde zoekvraag, parallel en met een eigen deadline. De deadline is standaard 10 seconden en hoogstens 30. Een bron die daarna nog niet antwoordt, is een ontbrekende bron met reden `TE_TRAAG`. Elke bron heeft eigen koppelingen, dus een eigen bulkhead en circuit breaker: een falende leesbron laat de hoofdbron niet mee vallen.
- Elke bron levert de eerste `page × pageSize` zaken op startdatum aflopend. De samenvoeging sorteert die weer op startdatum aflopend, met een vaste volgorde bij gelijke datum. Daaruit volgt de gevraagde pagina. Het totaal is de som van wat de bronnen die antwoordden kennen.
- Een zoekvraag wordt begrensd vóór elke aanroep: `pageSize` hoogstens 50 en `page × pageSize` hoogstens 500. Daarboven geeft de backend de fout `ZAKEN_PAGINERING_ONGELDIG`. Beide limieten zijn per tenant in te stellen (`modules.zaken.maxPaginagrootte`, hoogstens 200, en `maxAantal`, hoogstens 2000); 50 en 500 zijn beginwaarden zonder meting tegen een echte bron.
- Een bron die `ordering` negeert is aan de teruggekregen pagina's te zien (niet aflopend op startdatum). Heeft zo'n bron meer zaken dan gelezen zijn, dan zijn de gelezen zaken niet de nieuwste en is de bron een ontbrekende bron met reden `TE_GROOT` (geen stille afkap). Heeft de bron alles binnen de selectie geleverd, dan sorteert de backend zelf en is er niets aan de hand. De controle is een heuristiek: ze ziet alleen een schending op pagina's die gelezen zijn en mist een bron die toevallig aflopend begint, een pagina met één zaak of alleen gelijke startdata. Ze hergebruikt de reden `TE_GROOT` ("meer zaken dan het overzicht aankan") bewust, om het schema en de frontend niet te wijzigen. Of RX `ordering` toepast is niet geverifieerd; deze controle vangt het af, het bewijst het niet.
- `totalElements` is een bovengrens: het bereikfilter haalt alleen weg wat op gelezen pagina's staat, dus het werkelijke aantal kan lager zijn. Het telt alleen de bronnen die antwoordden: bij een ontbrekende bron is het totaal dus onvolledig (zie `ontbrekendeBronnen`). Het is exact als elke bron volledig is gelezen.
- Heeft een inwoner in een bron geen zaaktypen in het bereik, dan krijgt die bron geen aanroep. Zo'n bron is geen ontbrekende bron: ze levert nul zaken.
- Zaaktype, statustypen en resultaattype worden per tenant, per bron en per URL in het geheugen van de runtime bewaard, met de TTL van de bron (standaard 10 minuten, hoogstens een uur). Die cache is vluchtig en begrensd ([ADR 0017](../../development/adr/0017-vluchtige-state-toegestaan.md)); fouten en lege antwoorden worden niet bewaard. Status en resultaat van een zaak worden per zaak opgehaald. Het samengestelde overzicht wordt niet op de server bewaard.

**Foutgedrag**

- Een bronfout maakt de bron een ontbrekende bron, met een `reden` uit een vaste lijst: `NIET_BEREIKBAAR`, `TE_TRAAG`, `GEWEIGERD` of `TE_GROOT`. Dat geldt voor een weigering van de bron (401 of 403), een fout of time-out van de koppeling, een open breaker, een onbruikbaar antwoord en een URL naar een andere host.
- De melding en de log bevatten geen BSN, zaak-URL of foutdetail van de bron. De log noemt de bronsleutel, de soort van de fout en het correlatieId.
- Een weigering van een zaak geeft altijd dezelfde weigering `GEEN_TOEGANG`: een onbekende bronsleutel, een onbekende zaak, (alleen bij de hoofdbron) geen passende rol, een zaaktype buiten het bereik, een uitgesloten zaaktype of een andere bronorganisatie. Het antwoord verraadt daarmee niet of de zaak bestaat.

**Doelbinding**

Het BSN of KvK-nummer gaat naar elke bron van de tenant, ook als de inwoner daar geen zaken heeft. De koppeling per tenant borgt dat de aanroep naar de bron van die tenant gaat. Niet geborgd is dat een bron alleen zaken van deze gemeente teruggeeft; dat is niet geverifieerd (zie het [threat model zaakbronnen](./zaakbronnen-threat-model.md#nog-niet-geverifieerd)).

**Route, versies en stand**

- Een zaak van de hoofdbron heeft de route `/zaken/zaak/<uuid>`; een zaak uit een leesbron heeft `/zaken/<bronsleutel>/<uuid>`. De bronsleutel is technisch en functioneel (bijvoorbeeld `vergunningen`), nooit de systeemnaam van het zaaksysteem. De sleutel `zaak` is gereserveerd; het laden van het tenantbestand weigert hem.
- Welke ZGW-versie een bron draait en welke versies de backend ondersteunt, staat op de pagina [ondersteunde ZGW-versies](./ondersteunde-zgw-versies.md).
- De eisen aan de zaakbronnen en hun stand staan in het [threat model zaakbronnen](./zaakbronnen-threat-model.md#stand).

**Nog open**

- Het rolfilter van een leesbron wordt bewust niet op het antwoord gecontroleerd (ZB-Z4): de portal stuurt het BSN of KvK en de rol in de `_zoek`-body en vertrouwt erop dat de bron het toepast. De seam toetst alleen uuid, zaaktype, uitgesloten zaaktypen en bronorganisatie; een leesbron geeft dus nooit `GEEN_TOEGANG` om een ontbrekende rol, en een bron die het filter negeert, laat elke teruggegeven uuid zien. Het nafilter is gebouwd in [#1276](https://github.com/pinkroccade/nl-portal/pull/1276), verwijderd in [#1279](https://github.com/pinkroccade/nl-portal/pull/1279) (besluit #1261: de bron is autorisator). **Niet geverifieerd** dat RX het filter toepast; dat is de voorwaarde voor een leesbron in productie (acceptatie #1105).
- Of een bron `ordering` en paginering op `_zoek` goed toepast, is niet geverifieerd (#1262).
- Beide punten en de overige aannames over RX moet de acceptatie bij een testpersoon meten (#1105).
