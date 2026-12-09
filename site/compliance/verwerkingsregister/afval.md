# Afval: input voor verwerkingsregister en DPIA

Deze pagina beschrijft wat de module `afval` van NL Portal feitelijk doet met persoonsgegevens, zodat een gemeente het kan overnemen in haar
verwerkingsregister en in een gegevensbeschermingseffectbeoordeling (DPIA). De velden volgen dezelfde indeling als
[BSN in Keycloak](./bsn-in-keycloak.md), die de uitleg van de Autoriteit Persoonsgegevens over de
[verantwoordingsplicht](https://www.autoriteitpersoonsgegevens.nl/themas/basis-avg/avg-algemeen/verantwoordingsplicht) volgt. De werking van
de module staat in [Afval (Diftar)](../../architectuur/integraties/afval.md), de risicoanalyse in het
[threat model afval](../../architectuur/integraties/afval-threat-model.md). Het ticket is
[#936](https://github.com/pinkroccade/nl-portal/issues/936), onderdeel van epic [#616](https://github.com/pinkroccade/nl-portal/issues/616).

::: warning Wat deze pagina niet doet
De gemeente is verwerkingsverantwoordelijke. De grondslag en het autorisatiebesluit voor het gebruik van de BRP legt de gemeente zelf vast; wie
verwerker is, vult de gemeente ook zelf in. Alles hieronder is gelezen in de broncode van de module `afval`, niet getoetst tegen
echte bronnen. Wat niet is vastgesteld, staat onderaan en is in de tekst gemarkeerd met **niet vastgesteld**.
:::

## Doel

De inwoner raadpleegt de eigen BRP-gegevens (woonadres en inschrijfdatum) en gebruikt die om gemeentelijke informatie te raadplegen: het
afvalverbruik van het eigen adres. Dat is het besluit van de product owner ([#930](https://github.com/pinkroccade/nl-portal/issues/930)).
Volgens de product owner valt dit binnen de BRP-autorisatie. De grondslag en het autorisatiebesluit legt de gemeente zelf vast; NL Portal doet dat niet.

Bij een onvolledige inschrijfdatum (alleen jaar en maand, of alleen een jaar) rondt het portaal naar boven af (laatste dag van de maand, of
31 december) en geeft het aan de weergave door dat het overzicht mogelijk niet compleet is (`inschrijfdatumOnvolledig`, met de nauwkeurigheid
`DAG`, `MAAND` of `JAAR`). De melding aan de inwoner hoort bij ticket [#933](https://github.com/pinkroccade/nl-portal/issues/933); de tekst is hier niet gecontroleerd.

## Invoer voor het verwerkingsregister

| Veld | Wat NL Portal hier feitelijk doet |
|---|---|
| Categorieën persoonsgegevens | Het BSN van de ingelogde burger (alleen naar de BRP); het woonadres (straat, huisnummer, huisletter, toevoeging, postcode, woonplaats), de identificatie van het verblijfsobject en de datum aanvang adreshouding (inschrijfdatum) uit de BRP; het afvalverbruik per adres: datum en tijd, fractie en gewicht van ledigingen, datum en tijd, fractie, volume en container van stortingen. Het verbruik is per huishouden te herleiden en daarmee een persoonsgegeven. |
| Categorieën betrokkenen | Inwoners die voor zichzelf inloggen met DigiD, Yivi of gebruikersnaam. Wie namens een ander is ingelogd en een bedrijf krijgen geen afvalverbruik ([machtiging](../../architectuur/integraties/afval.md#machtiging)). Mensen op hetzelfde adres: het verbruik is van het adres, niet van één persoon; de periode begint niet vóór de inschrijfdatum van de inwoner. |
| Doeleinden | De inwoner raadpleegt de eigen BRP-gegevens en gebruikt die om het afvalverbruik van het eigen adres te raadplegen (besluit product owner, #930). Het woonadres, de verblijfsobject-identificatie en de inschrijfdatum uit de BRP worden gebruikt om het verbruik van dat adres op te zoeken en te tonen, vanaf de inschrijving (zodat vorige bewoners niet zichtbaar zijn), en om aan te geven of het overzicht mogelijk onvolledig is. De grondslag legt de gemeente vast. |
| Bron | De BRP (Haal Centraal) voor woonadres en inschrijfdatum; de Diftar Ledigingen API voor ledigingen en stortingen. Het adres komt nooit van de gebruiker. |
| Categorieën ontvangers | De inwoner zelf (browser). Haal Centraal BRP ontvangt het BSN; Diftar ontvangt postcode, huisnummer, huisletter en toevoeging, of de verblijfsobject-identificatie, plus een periode; Diftar ontvangt nooit het BSN. Uitgaand verkeer loopt via de cloud gateway. Wie verwerker is (hoster, leverancier van de gateway of van Diftar): vult de gemeente in. |
| Doorgifte buiten de EER | De code stuurt geen gegevens naar andere bestemmingen dan de BRP en Diftar via de cloud gateway. Of dat buiten de EER is, hangt af van de locatie van de backend, de gateway en Diftar: **niet vastgesteld**. |
| Bewaartermijn | NL Portal bewaart in de module `afval` niets: er is geen opslag en geen cache. Wat de module logt en wat de `toString`-weergave van de persoonsgegevenstypen noemt, staat op [Afval (Diftar)](../../architectuur/integraties/afval.md#doel-en-gegevens-per-bron). De koppelingslaag logt bronfouten met een referentie, maar niet elke koppelingsfout ([Foutgedrag](../../architectuur/integraties/afval.md#foutgedrag)). Bewaring en logging in de BRP-module, de koppelingslaag, de cloud gateway en bij Diftar: **niet vastgesteld**. |
| Beveiligingsmaatregelen | Het adres komt alleen uit de BRP, nooit uit een parameter; alleen een binnenlands woonadres telt (type `Adres`, functie `W`, postcode en huisnummer); de periode begint niet vóór de inschrijfdatum; alleen burgers die voor zichzelf handelen; het BSN gaat niet naar Diftar; vaste foutmeldingen zonder persoonsgegevens; een bronfout wordt nooit een lege lijst; host-binding, paginalimiet, limiet op gelijktijdige aanroepen, circuit breaker en timeout per tenant en koppeling; authenticatie naar Diftar via client credentials (`private_key_jwt`), een api-key of een geheimverwijzing ([Authenticatie](../../architectuur/integraties/afval.md#authenticatie-van-de-koppeling)); mTLS per gemeente via de cloud gateway (de app gebruikt geen clientcertificaten; de gateway is niet in deze repository getoetst: **niet vastgesteld**). Versleuteling en toegangsbeheer bij de bronnen: **niet vastgesteld**. |
| Verwerkingslog van inzage | Niet aanwezig in v1. De verwerkingslog volgt met [#940](https://github.com/pinkroccade/nl-portal/issues/940); inzage door een gemachtigde ([#939](https://github.com/pinkroccade/nl-portal/issues/939)) komt pas daarna ([R15 in het threat model](../../architectuur/integraties/afval-threat-model.md#r15-herleidbaarheid-van-inzage)). |

## Invoer voor de DPIA

**Risico.** Diftar controleert niet voor wie het antwoordt. De regel "alleen het eigen woonadres, alleen sinds de inschrijfdatum" bestaat
uitsluitend in NL Portal. Een fout daarin of een gecompromitteerde backend laat het afvalverbruik van een ander adres zien. Het threat model
beoordeelt het risiconiveau als hoog en neemt een gecompromitteerde backend ([R11](../../architectuur/integraties/afval-threat-model.md#r11-gecompromitteerde-backend)) als
bewust geaccepteerd restrisico.

**Getroffen maatregelen.** Zie de rij beveiligingsmaatregelen hierboven; per risico staat de maatregel met bewijs in het threat model.

**Restrisico.**

* Een gecompromitteerde backend ziet alle adressen die de koppeling toelaat.
* De adresvelden (postcode, huisnummer, huisletter, toevoeging of het verblijfsobject-id) staan als queryparameters in de URL naar Diftar. Volgens
  het threat model ([R8](../../architectuur/integraties/afval-threat-model.md#r8-bsn-of-adres-in-logs-en-foutmeldingen)) komen die URL's terecht in de
  toegangslogs van de cloud gateway en van NewWaste (de Diftar Ledigingen API bij de eerste gemeente). Daarin staat geen BSN. Of en hoe lang die logs
  bewaard worden: **niet vastgesteld**.
* Bij een onvolledige inschrijfdatum rondt het portaal naar boven af; het overzicht kan dan gegevens ontbreken van de maanden (of dagen) waarin de inwoner wel op het adres woonde.
* Zonder verwerkingslog is inzage achteraf niet te herleiden (#940).
* Hoe Diftar adressen matcht op huisletter en toevoeging is niet vastgesteld ([R14](../../architectuur/integraties/afval-threat-model.md#r14-adresmatch-bij-de-bron)).

**Open invulvelden voor de gemeente.** NL Portal vult deze niet in.

| Veld | Invullen door |
|---|---|
| Grondslag van de verwerking | gemeente: ____ |
| Autorisatiebesluit voor het gebruik van de BRP voor dit doel | gemeente: ____ |
| Oordeel van de functionaris gegevensbescherming (FG) | FG: ____ |
| Eigenaar van het restrisico | gemeente: ____ |
| Rolverdeling (verwerkingsverantwoordelijke, verwerker, subverwerker) voor de cloud gateway en Diftar | gemeente: ____ |
| Locatie van de backend, de cloud gateway en Diftar (binnen de EER ja/nee) | beheerder: ____ |
| Bewaartermijn van logs en back-ups bij de bronnen en de gateway | beheerder: ____ |

## Wat niet is vastgesteld

* Het gedrag tegen een echte Diftar-API, BRP en cloud gateway.
* Bewaring en logging in de BRP-module, de koppelingslaag, de cloud gateway en bij Diftar.
* De locatie van de gateway en van Diftar.
* Of de BRP-autorisatie van de gemeente dit doel dekt: de product owner meent van wel; het autorisatiebesluit legt de gemeente vast.
* De tekst van de melding bij een onvolledige inschrijfdatum (#933).
