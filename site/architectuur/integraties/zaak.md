---
status: needs-review
---

# Zaak

Mijn lopende zaken worden getoond voor klanten. De informatie wordt uit de bron OpenZaak gehaald. Voor natuurlijk personen gebeurt dit op basis van het BSN, voor organisaties op basis van het KVK-nummer.

De architectuur gaat uit van het gebruik van 1 installatie van OpenZaak binnen de organisatie. Alle interne zaak- en taakapplicaties registreren de zaak-meta gegevens in OpenZaak, waarmee deze inzichtelijk worden voor de klant.

Van een Zaak wordt de meta-informatie getoond, zoals aanvraagdatum, zaakstatus en behandelaar. Verder gekoppelde informatie, waaronder documenten.&#x20;

![zaak-meta-informatie](./img/zaak-meta-informatie.png)

#### Track & Trace

#### Zaakbronnen: stand na #1097

Een tenant kan meer dan één ZGW-zaakbron hebben, onder `modules.zaken.bronnen` in het tenantbestand, met een hoofdbron. Met #1097 is de seam `ZaakBron` gebouwd: de bronnen zijn in de configuratie beschreven, en het bereik per bron (`zaaktypenPerBron`) en de uitgesloten zaaktypen gelden per bron. Nog niet gebouwd: het samenvoegen van de bronnen in de zakenlijst en het gedrag bij een ontbrekende bron (#1099), de route met bronsleutel (#1100) en de catalogus-cache (#1113). De status per eis staat in het [threat model zaakbronnen](./zaakbronnen-threat-model.md#stand-na-1097).

De alinea's hierboven beschrijven de situatie van vóór de zaakbronnen, met één installatie van OpenZaak. Of die aanname blijft, moet de opdrachtgever nog bevestigen.

Een onderdeel van het zakenoverzicht is de Track & Trace functionaliteit. Organisaties worden veel gebeld en gemaild met verzoeken voor informatie met betrekking tot lopende zaken. Met track en trace willen we dit inzichtelijk maken zodat mensen weten wat de huidige status is, en idealiter ook nog hoe lang het nog duurt tot de zaak is afgerond. In NL Portal kunnen we gedetailleerde zaakstatussen en substatussen tonen en daarbij ook een tijdslijn van de verwachte doorloop.
