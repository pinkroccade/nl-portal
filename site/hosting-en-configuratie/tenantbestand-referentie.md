---
description: >-
  Referentie van alle velden van het tenantbestand met pad, type, of het veld
  verplicht is, de standaardwaarde en wat het betekent, gegenereerd uit
  de KDoc van de configuratieklassen.
---

# Tenantbestand: veldreferentie

Alle velden die het tenantbestand en de moduleconfiguratie kennen. De tabel komt uit de KDoc van de configuratieklassen in de backend (via `backend/schema/referentie.json`, [ADR 0038](../development/adr/0038-configuratiereferentie-uit-kdoc-met-ksp.md)) en kan dus niet afwijken van wat de backend inleest. Hoe het tenantbestand werkt staat in [Tenantbestand, flag en secret store](./tenantbestand-flag-en-secret-store.md); welke velden elke module nodig heeft staat in de [modulereferentie](./modulereferentie.md).

- **Pad**: vanaf de wortel van het tenantbestand. Een `*` staat voor de sleutel van een map (bijvoorbeeld de naam van een koppeling) of een element van een lijst.
- **Standaard**: wat het veld heeft als je het weglaat, zoals het in het tenantbestand staat. Een streepje: het veld heeft geen standaard. "Ja, zie omschrijving": het veld mag weg, maar de waarde is niet vast te leggen (leeg, een nest, afhankelijk van een ander veld of een tenantwaarde); de omschrijving zegt wat weglaten geeft.
- **Niet erfbaar**: het veld erft niet uit de gedeelde basis en moet in het tenantbestand zelf staan.

## Machineleesbaar bestand per release

Elke release bevat dezelfde metadata als bestand, voor tools zoals de config-viewer van Pink beheer ([ADR 0039](../development/adr/0039-locatie-referentie-endpoint.md)). De applicatie serveert het niet.

| | |
|---|---|
| Plaats | bijlage `referentie.json` bij de GitHub Release van de versie |
| URL | `https://github.com/pinkroccade/nl-portal/releases/download/<versie>/referentie.json`, met `<versie>` als `x.y.z` (de naam van de tag en van de release, zonder `-<sha>`; het image-label `org.opencontainers.image.version` van de build is `<versie>-<sha>`) |
| Onveranderlijk | een gepubliceerde versie wordt nooit overschreven: de workflow uploadt zonder `--clobber` en vergelijkt een bestaand bestand byte voor byte. De GitHub-instelling voor onveranderlijke releases staat nu uit, dus die garantie komt van de workflow; haal het bestand één keer op en bewaar het |
| Inhoud | byte-gelijk aan `backend/schema/referentie.json` op de gepromoveerde commit: alleen veldmetadata (`versie`, `velden`, `enums`), nooit tenantwaarden |
| Toegang | publiek, zoals de repository |

Kies de versie die de gemeente draait (de image-tag in de ArgoCD-ConfigMap) en haal het bestand van die release op, niet van `latest`.

De sleutel `versie` in het bestand is de **vorm van het bestand** (nu `1`, [ADR 0038](../development/adr/0038-configuratiereferentie-uit-kdoc-met-ksp.md)), niet de releaseversie. Controleer hem bij het lezen: een hoger getal betekent een vorm die jouw lezer nog niet kent. Onbekende velden binnen dezelfde `versie` negeer je.

## Referentie

<!-- referentie:start (gegenereerd door scripts/referentie-tabel.mjs uit referentie.json; wijzig de KDoc, niet dit blok) -->
### Velden

| Pad | Type | Verplicht | Standaard | Niet erfbaar | Omschrijving |
|---|---|---|---|---|---|
| `authenticatie` | object | ja | — | nee | De registratie van de portal bij de Keycloak-realm van de gemeente. |
| `authenticatie.clientId` | string | nee | `"nl-portal-backend"` | nee | De enige vertrouwelijke client van de tenant; weglaten geeft `STANDAARD_CLIENT_ID`. |
| `authenticatie.interneBasisUrl` | string | nee | ja, zie omschrijving | ja | Optioneel adres van de realm voor serververkeer (token- en JWKS-endpoint) als de publieke issuer intern niet bereikbaar is. |
| `authenticatie.issuer` | string | ja | — | ja | De publieke issuer van de realm; komt terug in het ID-token en in de `iss`-parameter van de callback. |
| `authenticatie.sleutelBestand` | string | ja | — | ja | Het pad naar de private JWK (RSA, PS256, met `kid`) voor `private_key_jwt`. |
| `domeinen` | lijst van string | ja | — | nee | De hostnamen waarop de portal van deze gemeente bereikbaar is, in kleine letters, zonder poort of IP-adres. Minstens één; een domein hoort bij precies één tenant. Staat nooit in de gedeelde basis. |
| `gemeentecode` | string | nee | ja, zie omschrijving | nee | Optioneel: de viercijferige CBS-code van de gemeente (tussen aanhalingstekens, i.v.m. de voorloopnul); verplicht voor een module die erom vraagt (`TenantModuleConfiguratie.vereistGemeentecode`). |
| `inlogmiddelen` | lijst van [Inlogmiddel](#enum-inlogmiddel) | ja | — | nee | De inlogmiddelen die deze gemeente aanbiedt. Minstens één; `gebruikersnaam` alleen buiten productie. |
| `koppelingen` | map van string naar object | nee | `{}` | nee | De bronsystemen van deze gemeente, onder een eigen naam: de modulenaam, of een eigen naam voor een tweede koppeling van dezelfde module. Weglaten geeft geen koppelingen. |
| `koppelingen.*.auth` | object | ja | — | nee | Hoe de portal zich bij dit bronsysteem authenticeert. |
| `koppelingen.*.auth.clientId` | string | nee | ja, zie omschrijving | ja | De client-ID waarmee de portal zich bij het bronsysteem aanmeldt (bij `gcs-v1-hmac` het sleutel-ID). Verplicht bij `zgw-jwt`, `oauth2-client-credentials`, `oauth2-private-key-jwt` en `gcs-v1-hmac`. |
| `koppelingen.*.auth.headerNaam` | string | nee | ja, zie omschrijving | nee | De naam van de HTTP-header waarin de API-sleutel meegaat. Verplicht bij `api-key`; een geldige headernaam, niet Host, Cookie, Content-Length of Transfer-Encoding. |
| `koppelingen.*.auth.privateKeyBestand` | string | nee | ja, zie omschrijving | ja | Het pad naar de private sleutel waarmee de portal zich aanmeldt. Verplicht bij `oauth2-private-key-jwt`; het pad staat in een map met de OIN van deze tenant en nergens in een map van een andere tenant. |
| `koppelingen.*.auth.secret` | string | nee | ja, zie omschrijving | nee | Verwijzing naar het geheim dat bij de client-ID hoort. Verplicht bij `zgw-jwt`, `oauth2-client-credentials` en `gcs-v1-hmac`; bij `zgw-jwt` minstens 32 tekens lang. |
| `koppelingen.*.auth.token` | string | nee | ja, zie omschrijving | nee | Verwijzing naar het geheim met het vaste token. Verplicht bij `bearer`. |
| `koppelingen.*.auth.tokenUrl` | string | nee | ja, zie omschrijving | nee | Het adres waar de portal een toegangstoken ophaalt, een `http(s)`-URL zonder inloggegevens (in productie en acceptatie alleen `https`). Verplicht bij `oauth2-client-credentials` en `oauth2-private-key-jwt`. |
| `koppelingen.*.auth.type` | [TenantKoppelingAuthType](#enum-tenantkoppelingauthtype) | ja | — | nee | Hoe de portal zich bij het bronsysteem bekendmaakt; bepaalt welke van de overige velden verplicht zijn. |
| `koppelingen.*.auth.waarde` | string | nee | ja, zie omschrijving | nee | Verwijzing naar het geheim met de API-sleutel zelf. Verplicht bij `api-key`. |
| `koppelingen.*.leverancier` | string | nee | ja, zie omschrijving | nee | De leverancier van het bronsysteem, ter informatie bij de koppeling. Weglaten laat het onbekend; het verandert het gedrag niet. |
| `koppelingen.*.url` | string | ja | — | nee | Het basisadres van het bronsysteem, een `http(s)`-URL met een host en zonder inloggegevens; in productie en acceptatie alleen `https`. |
| `koppelingen.*.versie` | string | nee | ja, zie omschrijving | nee | De versie van het bronsysteem of van zijn API. Weglaten laat het onbekend; het verandert het gedrag niet. |
| `minimumNiveau` | [Betrouwbaarheidsniveau](#enum-betrouwbaarheidsniveau) | nee | `"substantieel"` | nee | Het laagste betrouwbaarheidsniveau waarmee een gebruiker mag inloggen; weglaten geeft `substantieel`. In productie niet lager dan substantieel. |
| `modules` | map van string naar object | nee | `{}` | nee | De instellingen per module, onder de modulenaam. Alleen een module met een eigen configuratie hoort hier; weglaten geeft geen modulegegevens. |
| `modules.afval` | object | nee | — | nee | De afvalinstellingen van een tenant, in het tenantbestand onder `modules.afval`. Het blok is optioneel: de module is bruikbaar met alleen de koppeling `afval` (ADR 0021, 0026). De verbinding met Diftar staat onder `koppelingen.afval`; hier staat alleen wat het portaal aan de burger toont. |
| `modules.afval.contactUrl` | string | nee | ja, zie omschrijving | nee | De pagina van de gemeente waar de burger terechtkan met een vraag over haar afval (ticket #1003, #933): het portaal linkt ernaar als het overzicht mogelijk onvolledig is. Een absolute https-URL; de browser volgt de link, dus ook in ontwikkeling is alleen https geldig. |
| `modules.berichten` | object | nee | — | nee | De gegevens van Berichten voor een tenant, in het tenantbestand onder `modules.berichten`. De Objecten API waar de berichten staan is de koppeling `objectenapi`, de documenten-API van de bijlagen volgt `modules.documenten-api`. |
| `modules.berichten.berichtObjectTypeUrl` | string | ja | — | ja | De URL van het objecttype Bericht in de Objecten-register van deze gemeente. |
| `modules.brp` | object | nee | — | nee | De BRP-gegevens van een tenant onder `modules.brp` in het tenantbestand (doelbinding per gemeente). De bron zelf staat onder `koppelingen.brp` (personen) en `koppelingen.brp-bewoning` (bewoningen, optioneel); zo komt er geen URL of sleutel in de module. |
| `modules.brp.aanvullendeHeaders` | map van string naar string | nee | ja, zie omschrijving | ja | Vaste headers voor elke aanroep naar de bron (bijvoorbeeld `x-doelbinding`, `x-origin-oin`); geen geheimen, die horen bij de koppeling. Niet erfbaar: ze zijn van de gemeente (doelbinding, OIN) en mogen niet uit de gedeelde basis komen. |
| `modules.brp.toegestaneWoonplaatsenBewoning` | lijst van string | nee | `[]` | nee | Woonplaatsen waarvoor het aantal bewoners mag worden opgevraagd; leeg betekent: alle woonplaatsen. |
| `modules.brp.velden` | lijst van string | nee | `["aNummer","adressering","burgerservicenummer","datumEersteInschrijvingGBA","datumInschrijvingInGemeente","europeesKiesrecht","geboorte","gemeenteVanInschrijving","geslacht","gezag","immigratie","indicatieCurateleRegister","kinderen","leeftijd","naam","nationaliteiten","ouders","overlijden","partners","uitsluitingKiesrecht","verblijfplaats","verblijfstitel","verblijfplaatsBinnenland","adresseringBinnenland"]` | nee | De velden die bij de BRP worden opgevraagd (doelbinding). |
| `modules.documenten-api` | object | nee | — | nee | De gegevens van de Documenten API voor een tenant, in het tenantbestand onder `modules.documenten-api`. De verbinding met elke documenten-API (URL, authenticatie) staat als koppeling onder `koppelingen`; de sleutel van `documentApis` is de naam van die koppeling. |
| `modules.documenten-api.auteur` | string | nee | `"Aanvrager via NL Portal"` | nee | De auteur van een geüpload document, voor alle uploads van de tenant gelijk; weglaten geeft `STANDAARD_AUTEUR`. Het is vrije metadata die medewerkers in het zaaksysteem zien, dus nooit een identificatie van de inwoner. Hoogstens `MAXIMALE_AUTEURLENGTE` tekens (Documenten-API). |
| `modules.documenten-api.documentApis` | map van string naar object | ja | — | ja | De documenten-API's van de tenant per naam; elke naam is ook de naam van een koppeling onder `koppelingen` met de URL en authenticatie. |
| `modules.documenten-api.documentApis.*.documentTypeUrl` | string | nee | ja, zie omschrijving | ja | De URL van het informatieobjecttype voor een upload als de aanroeper er geen opgeeft; zonder type is uploaden zonder keuze niet mogelijk. |
| `modules.documenten-api.documentApis.*.rsin` | string | nee | ja, zie omschrijving | ja | Het RSIN van de organisatie die als bronorganisatie op een geüpload document komt; zonder RSIN is uploaden naar deze API niet mogelijk. |
| `modules.documenten-api.maximaleUploadgrootteBytes` | getal | nee | `10485760` | nee | De grootste upload in bytes; weglaten geeft `STANDAARD_MAXIMALE_UPLOADGROOTTE_BYTES`. |
| `modules.documenten-api.standaardDocumentApi` | string | ja | — | ja | De koppeling waar een upload naartoe gaat als de aanroeper er geen kiest. |
| `modules.documenten-api.statusWitlijst` | lijst van [DocumentStatus](#enum-documentstatus) | nee | `["definitief","gearchiveerd"]` | nee | De documentstatussen waarvan een document zichtbaar is voor de inwoner; weglaten geeft definitief en gearchiveerd. |
| `modules.documenten-api.toegestaneMimeTypes` | lijst van string | nee | `["application/pdf","image/png","image/jpeg","text/plain","application/msword","application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/vnd.ms-excel","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"]` | nee | De mimetypes die een upload mag hebben. Weglaten geeft `STANDAARD_MIME_TYPES`; een lege lijst wordt bij het opstarten geweigerd (niets toegestaan is een vergissing, geen bedoelde instelling). |
| `modules.documenten-api.vertrouwelijkheidsaanduidingWitlijst` | lijst van [Vertrouwelijkheid](#enum-vertrouwelijkheid) | nee | `["openbaar","beperkt_openbaar","intern","zaakvertrouwelijk"]` | nee | De vertrouwelijkheidsaanduidingen waarvan een document zichtbaar is voor de inwoner; een document met een andere aanduiding valt weg uit lijsten en downloads. Weglaten geeft openbaar, beperkt openbaar, intern en zaakvertrouwelijk. |
| `modules.machtigingsbereik` | object | nee | — | nee | Het machtigingsbereik van een tenant, onder `modules.machtigingsbereik` in het tenantbestand: welke zaak-, taak- en producttypen een bedrijf (een gemachtigde) mag zien, per bereik dat het inlogmiddel in het token meegeeft. Zonder deze module of zonder passend bereik ziet een bedrijf niets (deny-by-default); een burger die voor zichzelf handelt valt hier buiten. Alles hoort bij de gemeente en komt nooit uit `base.yaml` (`NietErfbaar`). |
| `modules.machtigingsbereik.alleMachtigingenUuid` | string | nee | ja, zie omschrijving | ja | Het bereik-UUID dat in het token betekent dat het bedrijf alles mag zien. |
| `modules.machtigingsbereik.bereiken` | lijst van object | nee | ja, zie omschrijving | ja | De bereiken die deze tenant kent. |
| `modules.machtigingsbereik.bereiken.*.naam` | string | ja | — | nee | Een herkenbare naam voor de beheerder; het portaal gebruikt hem nergens anders voor, maar hij mag niet leeg zijn. |
| `modules.machtigingsbereik.bereiken.*.producttypen` | lijst van string | nee | `[]` | nee | UUID's van de producttypen die een bedrijf met dit bereik mag zien; weglaten betekent geen producten. |
| `modules.machtigingsbereik.bereiken.*.taaktypen` | lijst van string | nee | `[]` | nee | De taaktypen die een bedrijf met dit bereik mag zien: het portaal vergelijkt ze met de eigenaar van de taak; weglaten betekent geen taken. |
| `modules.machtigingsbereik.bereiken.*.uuid` | string | ja | — | nee | Het bereik-UUID dat het inlogmiddel in het token meegeeft; elk bereik heeft een eigen UUID, anders dan `MachtigingsbereikConfiguratie.alleMachtigingenUuid`. |
| `modules.machtigingsbereik.bereiken.*.zaaktypen` | lijst van string | nee | `[]` | nee | UUID's van de zaaktypen die een bedrijf met dit bereik mag zien, voor de hoofdbron; weglaten betekent geen zaaktypen. |
| `modules.machtigingsbereik.bereiken.*.zaaktypenPerBron` | map van string naar lijst van string | nee | `{}` | nee | Per bronsleutel (`modules.zaken.bronnen`) de zaaktypen van die leesbron; `zaaktypen` geldt alleen voor de hoofdbron (ZB-M1). |
| `modules.openklant` | object | nee | — | nee | De OpenKlant-instellingen van een tenant, in het tenantbestand onder `modules.openklant`. De verbinding met de Klantinteracties API is de koppeling `openklant` onder `koppelingen` (URL en token); hier staat alleen hoe OpenKlant voor deze gemeente is ingericht. |
| `modules.openklant.digitaleAdressenReferentie` | string | nee | ja, zie omschrijving | nee | De referentie waaronder digitale adressen van het portaal in OpenKlant staan; zonder referentie filtert het portaal er niet op. |
| `modules.openklant.klantContactCodeRegister` | object | nee | ja, zie omschrijving | nee | Het codeRegister waaronder een zaak of product als onderwerpobject van een klantcontact is vastgelegd. |
| `modules.openklant.klantContactCodeRegister.product` | string | nee | ja, zie omschrijving | nee | Het codeRegister van een product als onderwerpobject van een klantcontact; weglaten geeft geen codeRegister bij producten. |
| `modules.openklant.klantContactCodeRegister.zaak` | string | nee | ja, zie omschrijving | nee | Het codeRegister van een zaak als onderwerpobject van een klantcontact; weglaten geeft geen codeRegister bij zaken. |
| `modules.openproduct` | object | nee | — | nee | De OpenProduct-instellingen van een tenant, in het tenantbestand onder `modules.openproduct`. De verbinding met de Producten API, de Producttypen API en (optioneel) de DMN-engine zijn koppelingen onder `koppelingen`; hier staat alleen hoe OpenProduct voor deze gemeente is ingericht. |
| `modules.openproduct.formulierHosts` | lijst van string | ja | — | ja | De hosts waarnaar een formulier-URL van een productactie mag wijzen (de Open Formulieren van deze gemeente): hostnamen in kleine letters met optioneel een poort, zonder schema, pad of jokerteken, minstens een. Een URL buiten de lijst bereikt de frontend niet (ASVS 3.7.2). |
| `modules.openproduct.prefillObjectTypeUrl` | string | nee | ja, zie omschrijving | nee | Het objecttype (Objecten API) waarin de prefill van een productactie als object wordt vastgelegd; zonder objecttype is prefill niet mogelijk. |
| `modules.payment-direct` | object | nee | — | nee | De configuratie van payment-direct voor één tenant: `modules.payment-direct` in het tenantbestand. De bron zelf (url en de ondertekening van uitgaande aanroepen) staat onder `koppelingen`, per profiel gekozen via `DirectPaymentProfiel.koppeling`. |
| `modules.payment-direct.customTemplateUrl` | string | nee | ja, zie omschrijving | ja | De URL van een eigen sjabloon (huisstijl) voor de betaalpagina van de provider; weglaten geeft de standaardpagina van de provider. |
| `modules.payment-direct.profielen` | map van string naar object | ja | — | ja | De betaalprofielen van de tenant per naam, minstens één; een betaling kiest een profiel op naam of op PSP-ID. |
| `modules.payment-direct.profielen.*.aantalPogingen` | getal | nee | `1` | nee | Hoe vaak een inwoner een mislukte betaling mag herhalen, minstens 1; weglaten geeft 1. |
| `modules.payment-direct.profielen.*.creditcardAan` | boolean | nee | `false` | nee | Of de inwoner met een creditcard mag betalen; weglaten geeft niet. |
| `modules.payment-direct.profielen.*.koppeling` | string | nee | ja, zie omschrijving | nee | De koppeling onder `koppelingen` met de url en de API-sleutel van dit profiel; standaard die met de modulenaam. |
| `modules.payment-direct.profielen.*.pspId` | string | ja | — | nee | Het PSP-ID: de merchant-identificatie van de gemeente bij de betaalprovider. |
| `modules.payment-direct.profielen.*.returnUrl` | string | ja | — | nee | De pagina waar de inwoner na de betaling terugkomt, tenzij het verzoek een eigen adres meegeeft. |
| `modules.payment-direct.profielen.*.taal` | string | nee | `"nl_NL"` | nee | De taal van de betaalpagina; weglaten geeft `nl_NL`, tenzij het verzoek een taal meegeeft. |
| `modules.payment-direct.profielen.*.valuta` | string | nee | `"EUR"` | nee | De valuta van de betaling als ISO-code; weglaten geeft `EUR`. |
| `modules.payment-direct.profielen.*.webhookGeheim` | string | nee | ja, zie omschrijving | nee | Verwijzing naar het geheim waarmee de handtekening van de postsale-webhook wordt gecontroleerd; hoort samen met `webhookSleutelId`. |
| `modules.payment-direct.profielen.*.webhookSleutelId` | string | nee | ja, zie omschrijving | ja | Het sleutel-ID waarmee de provider de postsale-webhook ondertekent; geen geheim, maar wel van één tenant. |
| `modules.payment-direct.redirectHosts` | lijst van string | ja | — | ja | De hosts waarnaar de `redirectUrl` van een betaling mag wijzen (de gehoste betaalpagina van de provider, niet zijn API-host): hostnamen in kleine letters met optioneel een poort, zonder schema, pad of jokerteken, minstens een. Een URL buiten de lijst bereikt de frontend niet (ASVS 3.7.2). |
| `modules.payment-direct.toonResultaatPagina` | boolean | nee | ja, zie omschrijving | ja | Of de betaalpagina van de provider na de betaling zelf een resultaatpagina toont; weglaten geeft niet (de inwoner gaat direct terug naar het portaal). |
| `modules.payment-direct.webhookUrl` | string | nee | ja, zie omschrijving | ja | De URL die de betaalprovider aanroept; zet hem in het verzoek zodat hij per omgeving en tenant verschilt. |
| `modules.taak` | object | nee | — | nee | De taakinstellingen van een tenant, in het tenantbestand onder `modules.taak`. De verbinding met de Objecten API is de koppeling `objectenapi` onder `koppelingen`; hier staat alleen welk objecttype de taken van deze gemeente bevat. |
| `modules.taak.formulierObjectTypeUrl` | string | ja | — | ja | De URL van het objecttype waarin de formulierdefinities van deze gemeente staan. Verplicht: een formulierdefinitie wordt alleen getoond als het object van dit type is. Het staat hier, bij de taken, omdat alleen taken formulieren gebruiken (`:form` is een bibliotheek zonder eigen module of eigen tenantsleutel). |
| `modules.taak.objectTypeUrl` | string | ja | — | ja | De URL van het objecttype waarin de taken van deze gemeente staan. |
| `modules.verificatie` | object | nee | — | nee | De verificatiegegevens van een tenant onder `modules.verificatie` in het tenantbestand. De bron zelf (url en ZGW-JWT) staat onder `koppelingen.verificatie`. Alles is van de gemeente en komt dus niet uit de gedeelde basis. |
| `modules.verificatie.apiKey` | string | nee | ja, zie omschrijving | nee | De API-sleutel die in het verzoek naar de verificatiedienst meegaat; een verwijzing naar een geheim in de naamruimte van de OIN. |
| `modules.verificatie.templateIdEmail` | string | nee | ja, zie omschrijving | ja | Template voor de verificatiecode per e-mail. |
| `modules.verificatie.templateIdTelefoonnummer` | string | nee | ja, zie omschrijving | ja | Template voor de verificatiecode per sms. |
| `modules.verificatie.typenMetVerificatie` | lijst van [VerificatieType](#enum-verificatietype) | nee | ja, zie omschrijving | ja | De typen digitaal adres die eerst geverifieerd moeten worden. |
| `modules.zaken` | object | nee | — | nee | De zaakbronnen van één tenant, onder `modules.zaken.bronnen` in het tenantbestand. Elke bron is een ZGW-zaaksysteem met eigen koppelingen; de URL en de authenticatie staan onder `koppelingen`, nooit hier (`ZaakBronKoppelingen` noemt alleen namen, ZB-O3). De bronnen staan als map met de sleutel van de bron als naam (het tenantbestand kent geen lijsten van mappen). Een tenant met één bron gedraagt zich als voorheen met `modules.zakenapi`. Deze waarden horen bij de gemeente en komen nooit uit `base.yaml` (`NietErfbaar`). |
| `modules.zaken.bronnen` | map van string naar object | ja | — | ja | De bronnen van de tenant per sleutel, minstens één. |
| `modules.zaken.bronnen.*.bronorganisatie` | string | nee | ja, zie omschrijving | nee | Het RSIN dat de zaken van deze bron dragen; is het gezet, dan laat de bron elke zaak met een andere `bronorganisatie` weg (ZB-Z6). |
| `modules.zaken.bronnen.*.cacheTtl` | duur | nee | ja, zie omschrijving | nee | Hoe lang catalogusgegevens van deze bron bewaard blijven; weglaten geeft `ZakenTenantConfiguratie.STANDAARD_CACHE_TTL`. |
| `modules.zaken.bronnen.*.deadline` | duur | nee | ja, zie omschrijving | nee | Hoe lang het ophalen van de zakenlijst bij deze bron mag duren; weglaten geeft `ZakenTenantConfiguratie.STANDAARD_DEADLINE`. Daarna is de bron een ontbrekende bron (ZB-D1). |
| `modules.zaken.bronnen.*.koppelingen` | object | ja | — | nee | De namen van de koppelingen onder `koppelingen` die bij deze bron horen. |
| `modules.zaken.bronnen.*.koppelingen.besluiten` | string | nee | ja, zie omschrijving | nee | De naam van de koppeling met de Besluiten API; weglaten betekent dat deze bron geen besluiten heeft. |
| `modules.zaken.bronnen.*.koppelingen.catalogi` | string | ja | — | nee | De naam van de koppeling met de catalogus (Catalogi API) waar de zaaktypen van deze bron in staan. |
| `modules.zaken.bronnen.*.koppelingen.documenten` | string | ja | — | nee | De naam van de documenten-API (een sleutel van `modules.documenten-api.documentApis`) waar de documenten van deze bron staan. |
| `modules.zaken.bronnen.*.koppelingen.zaken` | string | ja | — | nee | De naam van de koppeling met het zaaksysteem (Zaken API) van deze bron. |
| `modules.zaken.bronnen.*.label` | map van string naar string | ja | — | nee | De naam voor de inwoner per taal (`nl`, `en`); `nl` is verplicht en de terugval. Nooit de systeemnaam. |
| `modules.zaken.bronnen.*.nnpKvkQueryIdentificatoren` | boolean | nee | `false` | nee | Zoek een bedrijf als niet-natuurlijk persoon (`kvkNummer`) in plaats van op `annIdentificatie`. |
| `modules.zaken.bronnen.*.uitgeslotenZaaktypen` | lijst van string | nee | `[]` | nee | UUID's van zaaktypen die nooit uit déze bron komen (ZB-M5); voor een andere bron betekent dezelfde UUID niets. |
| `modules.zaken.bronnen.*.zgwVersie` | string | ja | — | nee | De ZGW-standaardversie van de bron, bijvoorbeeld `1.5`; moet in de `ZgwVersieMatrix` staan, anders weigert het opstarten. |
| `modules.zaken.hoofdbron` | string | nee | ja, zie omschrijving | ja | De sleutel van de bron die geldt voor een verwijzing zonder bron en voor `Machtigingsbereik.zaaktypen`; weglaten mag alleen bij één bron, bij meer bronnen is de keuze uitdrukkelijk (de volgorde in een bestand beslist niet). |
| `modules.zaken.maxAantal` | getal | nee | ja, zie omschrijving | ja | Het grootste `page × pageSize`: zoveel zaken leest elke bron voor één pagina; weglaten geeft `ZakenTenantConfiguratie.STANDAARD_MAX_AANTAL`. Hoogstens `ZakenTenantConfiguratie.HARDE_MAX_AANTAL`. |
| `modules.zaken.maxPaginagrootte` | getal | nee | ja, zie omschrijving | ja | Het grootste `pageSize` van de zakenlijst; weglaten geeft `ZakenTenantConfiguratie.STANDAARD_MAX_PAGINAGROOTTE`. Hoogstens `ZakenTenantConfiguratie.HARDE_MAX_PAGINAGROOTTE`. |
| `naam` | string | ja | — | nee | De naam van de gemeente, zoals die bij de inlogdienst als clientnaam verschijnt. Staat nooit in de gedeelde basis. |
| `oin` | string | ja | — | nee | Het OIN van de gemeente: twintig cijfers, tussen aanhalingstekens. Het bestand heet `<oin>.yaml`. Staat nooit in de gedeelde basis. |
| `omgevingstype` | [Omgevingstype](#enum-omgevingstype) | ja | — | nee | Soort omgeving: `productie`, `acceptatie`, `test` of `ontwikkeling`. In productie en acceptatie zijn koppelingen alleen `https`; in productie is inloggen met gebruikersnaam niet toegestaan en is het minimumniveau minstens substantieel. |
| `sessie` | object | nee | ja, zie omschrijving | nee | De sessietijden van de portaalsessie; weglaten geeft de maximale tijden (15 minuten inactiviteit, 8 uur absoluut). |
| `sessie.absoluut` | duur | nee | `"PT8H"` | nee | Hoe lang een portaalsessie hoogstens duurt, ook bij continu gebruik, gerekend vanaf het inloggen. Hoogstens 8 uur; weglaten geeft 8 uur. |
| `sessie.inactiviteit` | duur | nee | `"PT15M"` | nee | Hoe lang een ingelogde gebruiker niets mag doen voordat de portaalsessie verloopt. Hoogstens 15 minuten en niet langer dan `absoluut`; weglaten geeft 15 minuten. |
| `thema` | object | ja | — | nee | Het uiterlijk van de portal van deze gemeente. |
| `thema.favicon` | string | nee | ja, zie omschrijving | nee | Het pictogram in het browsertabblad, met dezelfde mogelijkheden en eisen als `logo`. Weglaten laat het pictogram uit het tenantbestand weg. |
| `thema.footer` | object | nee | ja, zie omschrijving | nee | De links onderaan de portal. Weglaten geeft geen footerlinks uit het tenantbestand. |
| `thema.footer.contactformulier` | string | nee | ja, zie omschrijving | nee | Verwijzing naar het contactformulier van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. |
| `thema.footer.cookies` | string | nee | ja, zie omschrijving | nee | Verwijzing naar de cookieverklaring van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. |
| `thema.footer.pers` | string | nee | ja, zie omschrijving | nee | Verwijzing naar de persinformatie van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. |
| `thema.footer.privacy` | string | nee | ja, zie omschrijving | nee | Verwijzing naar de privacyverklaring van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. |
| `thema.footer.proclaimer` | string | nee | ja, zie omschrijving | nee | Verwijzing naar de proclaimer (disclaimer) van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. |
| `thema.footer.telefoon` | string | nee | ja, zie omschrijving | nee | Het telefoonnummer van de gemeente als `tel:`-link zonder spaties. Weglaten laat de link weg. |
| `thema.footer.toegankelijkheid` | string | nee | ja, zie omschrijving | nee | Verwijzing naar de toegankelijkheidsverklaring van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. |
| `thema.footer.vacatures` | string | nee | ja, zie omschrijving | nee | Verwijzing naar de vacaturepagina van de gemeente, een `https:`-URL zonder spaties. Weglaten laat de link weg. |
| `thema.footer.voorwaarden` | string | nee | ja, zie omschrijving | nee | Verwijzing naar de gebruiksvoorwaarden, een `https:`-URL zonder spaties. Weglaten laat de link weg. |
| `thema.logo` | string | nee | ja, zie omschrijving | nee | Het logo van de gemeente: een verwijzing naar een bestand in de assetmap van de tenant (`/api/public/tenant-assets/<bestand>`, PNG, JPEG, WebP of SVG tot 256 KiB) of een `data:`-URI. Weglaten laat het logo uit het tenantbestand weg. |
| `thema.stijl` | string | nee | ja, zie omschrijving | nee | CSS-tekst die het uiterlijk van de portal aanpast (kleuren en lettertypen); de frontend zet hem in één inline stijlblok. Weglaten voegt geen eigen stijl toe. |
| `thema.titel` | string | ja | — | nee | De naam van de portal zoals de inwoner die ziet, bijvoorbeeld in de titel van het browsertabblad. |

### Enumwaarden

Een streepje bij *In het tenantbestand* betekent dat deze waarde geen eigen spelling heeft in het tenantbestand.

#### Betrouwbaarheidsniveau {#enum-betrouwbaarheidsniveau}

| In het tenantbestand | Naam in de code | Omschrijving |
|---|---|---|
| `basis` | `BASIS` |  |
| `midden` | `MIDDEN` |  |
| `substantieel` | `SUBSTANTIEEL` |  |
| `hoog` | `HOOG` |  |

#### DocumentStatus {#enum-documentstatus}

| In het tenantbestand | Naam in de code | Omschrijving |
|---|---|---|
| `in_bewerking` | `IN_BEWERKING` |  |
| `ter_vaststelling` | `TER_VASTSTELLING` |  |
| `definitief` | `DEFINITIEF` |  |
| `gearchiveerd` | `GEARCHIVEERD` |  |
| — | `GEEN_STATUS` |  |

#### Inlogmiddel {#enum-inlogmiddel}

| In het tenantbestand | Naam in de code | Omschrijving |
|---|---|---|
| `digid` | `DIGID` |  |
| `digid-machtigen` | `DIGID_MACHTIGEN` |  |
| `yivi` | `YIVI` |  |
| `eherkenning` | `EHERKENNING` |  |
| `gebruikersnaam` | `GEBRUIKERSNAAM` | Lokale gebruikersnaam en wachtwoord van Keycloak; alleen voor omgevingen die geen productie zijn. |

#### Omgevingstype {#enum-omgevingstype}

| In het tenantbestand | Naam in de code | Omschrijving |
|---|---|---|
| `productie` | `PRODUCTIE` |  |
| `acceptatie` | `ACCEPTATIE` |  |
| `test` | `TEST` |  |
| `ontwikkeling` | `ONTWIKKELING` |  |

#### TenantKoppelingAuthType {#enum-tenantkoppelingauthtype}

| In het tenantbestand | Naam in de code | Omschrijving |
|---|---|---|
| `api-key` | `API_KEY` |  |
| `bearer` | `BEARER` |  |
| `zgw-jwt` | `ZGW_JWT` |  |
| `oauth2-client-credentials` | `OAUTH2_CLIENT_CREDENTIALS` |  |
| `oauth2-private-key-jwt` | `OAUTH2_PRIVATE_KEY_JWT` |  |
| `gcs-v1-hmac` | `GCS_V1_HMAC` | Worldline Direct (`GCS v1HMAC`): elk verzoek wordt ondertekend met `clientId` (sleutel-ID) en `secret`. |
| `geen` | `GEEN` | Bewust geen authenticatie door de app: de bron zit achter de cloud gateway, die per gemeente zelf authenticeert (mTLS). |

#### VerificatieType {#enum-verificatietype}

| In het tenantbestand | Naam in de code | Omschrijving |
|---|---|---|
| — | `TELEFOONNUMMER` |  |
| — | `EMAIL` |  |
| — | `OVERIG` |  |

#### Vertrouwelijkheid {#enum-vertrouwelijkheid}

| In het tenantbestand | Naam in de code | Omschrijving |
|---|---|---|
| `openbaar` | `OPENBAAR` |  |
| `beperkt_openbaar` | `BEPERKT_OPENBAAR` |  |
| `intern` | `INTERN` |  |
| `zaakvertrouwelijk` | `ZAAKVERTROUWELIJK` |  |
| `vertrouwelijk` | `VERTROUWELIJK` |  |
| `confidentieel` | `CONFIDENTIEEL` |  |
| `geheim` | `GEHEIM` |  |
| `zeer_geheim` | `ZEER_GEHEIM` |  |
| — | `GEEN` |  |
<!-- referentie:einde -->
