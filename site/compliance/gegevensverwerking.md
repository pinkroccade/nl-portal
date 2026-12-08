# Gegevensverwerking en koppelingen

Overzicht voor de Functionaris Gegevensbescherming (FG) van een gemeente: welke persoonsgegevens NL Portal via welke koppeling verwerkt, wat NL Portal zelf bewaart en waar de gemeente rekening mee houdt bij de DPIA en het verwerkingsregister.

::: warning Status: inventarisatie, nog niet beoordeeld
Deze pagina is opgesteld uit de code, de configuratie en de bestaande documentatie op peildatum 8 december 2026 (commit `f869be880`). Ze is nog niet gereviewd door de eigenaar. Ze is geen juridisch advies.
:::

## Wat deze pagina wel en niet is

- NL Portal is software. De gemeente is verwerkingsverantwoordelijk en bepaalt doel, grondslag, bewaartermijnen en de verwerkersovereenkomsten. Die keuzes staan hier niet.
- De pagina beschrijft alleen wat uit de code, de configuratie of de documentatie van dit project blijkt. Wat daaruit niet te halen is, staat als **niet vastgesteld**. Dat betekent niet dat het er niet is.
- De koppelingen worden per gemeente ingericht (tenantbestand). Welke koppelingen actief zijn, bepaalt de gemeente.
- Bestaande detailpagina's worden niet herhaald: [BSN in Keycloak](../hosting-en-configuratie/bsn-in-keycloak.md) (met voorgevulde velden voor DPIA en verwerkingsregister) en [onderbouwing bewaartermijn BSN](../hosting-en-configuratie/bsn-bewaartermijn-onderbouwing.md).

## In het kort

- NL Portal heeft **geen eigen database**. De enige eigen opslag is de sessie in Redis, met een vervaltijd op elke sleutel en zonder persistentie naar schijf.
- NL Portal haalt gegevens op bij de bronnen van de gemeente en geeft ze door aan de ingelogde inwoner. Het BSN of KvK-nummer van de ingelogde gebruiker gaat als zoekwaarde naar de bronnen. Dat nummer komt uit de sessie en nooit uit invoer van de browser.
- Er is geen analyse- of trackingcode in de frontend aangetroffen (zoekactie, geen volledige audit).
- Inloggen werkt nu alleen voor burgers (DigiD). Een KvK-identiteit en vertegenwoordiging worden bij het inloggen geweigerd. De bedrijfspaden in de koppelingen zijn dus aanwezig in de code, maar nu niet bereikbaar via de standaardinlog.

## Koppelingen per bron

Alle koppelingen lopen via één gedeelde laag. Die controleert de tenant, volgt alleen verwijzingen binnen het adres van de koppeling en logt geen inhoud (alleen koppelingsnaam, foutsoort, status en correlatie-ID).

| Koppeling | Richting | Gegevens naar de bron | Gegevens terug | NL Portal bewaart |
|---|---|---|---|---|
| **BRP** (Haal Centraal Bevragen, optioneel Bewoning) | Alleen ophalen | BSN van de ingelogde burger; bij Bewoning adresseerbaar-object-ID en peildatum | Tot 24 configureerbare persoonskenmerken, onder meer naam, geboorte, adres, nationaliteit, kinderen, ouders, partners, gezag, verblijfstitel, curatele, kiesrecht. Bewoning: BSN's van de bewoners worden opgehaald, maar alleen het aantal gaat verder | Niets |
| **KvK** (Handelsregister) | Alleen ophalen | KvK-nummer, eventueel vestigingsnummer | Bedrijfsgegevens: naam, handelsnamen, adres, RSIN, rechtsvorm, aantal werkzame personen | Niets |
| **Zaken** (Zaken-, Catalogi-, Besluiten-API, via de zaakweergave) | Alleen ophalen | BSN of KvK/vestiging als filter op de rol van de initiator | Zaakinhoud, rollen, statussen, resultaat, besluiten en bijbehorende documenten. De audittrail van een besluit (gebruiker en wijzigingen) komt ongefilterd mee | Niets |
| **Documenten** | Ophalen, uploaden | Bij upload: het bestand, bestandsnaam, een vaste auteur uit de tenantconfiguratie | Metadata en inhoud van documenten | Alleen tijdelijk in het geheugen; optioneel virusscan met ClamAV |
| **Taken** (Objecten-API) | Ophalen, bijwerken | BSN of KvK als zoekwaarde; bij afronden de formulierinzending en `correctedBy` met BSN of KvK | Taken, formulierdefinities, bijlagen | Niets |
| **Berichten** (Objecten-API) | Ophalen, markeren als geopend | BSN of KvK als zoekwaarde; bij openen `correctedBy` met het kale nummer | Berichten en bijlagen | Niets |
| **Open Klant** | Ophalen, aanmaken, wijzigen, verwijderen | BSN of KvK als identificator; e-mailadres en telefoonnummer bij wijzigen | Partij, digitale adressen, klantcontacten met betrokkenen | Niets |
| **Open Product** (en optioneel DMN-engine) | Ophalen, product bijwerken, prefill aanmaken | BSN of KvK als eigenaarsfilter; bij DMN gegevens uit het product volgens de mapping van de gemeente | Producten, producttypen, thema's, bestanden | Niets. Een prefill-object in de Objecten-API wordt niet door NL Portal opgeruimd |
| **Verificatie** (e-mail/telefoon) | Alleen schrijven | E-mailadres of telefoonnummer en verificatiecode | Resultaat van de verificatie | Niets |
| **Betalen** (Worldline Direct) | Starten, status ophalen, webhook ontvangen | Bedrag, valuta, referentie, order-ID, taal, terugkeer-URL. Geen BSN, naam of adres | Status en redirect-URL naar de gehoste betaalpagina | Niets. Kaartgegevens lopen niet door NL Portal. Status: in ontwikkeling, niet voor productie |
| **Machtigingsbereik** | Geen externe partij | Verwerkt geen persoonsgegevens, alleen UUID's van zaak-, product- en taaktypen | n.v.t. | Niets |

## Wat NL Portal zelf bewaart

| Onderdeel | Inhoud | Bewaartermijn | Beveiliging |
|---|---|---|---|
| Sessie in Redis | Identiteit (BSN of KvK, issuer, subject, inlogmiddel, niveau) en ID-token; geen access- of refreshtoken. Tenant-OIN, tijdstippen en IdP-sessie-ID staan in klaartekst | Maximaal 15 minuten inactiviteit en 8 uur absoluut (de gemeente mag alleen strenger instellen), plus 2 minuten | De identiteit is versleuteld (AES-256-GCM, gebonden aan sessie en tenant). Redis draait zonder persistentie, met ACL en TLS. Hosting van Redis in productie: niet vastgesteld |
| Inlogstatus (pre-auth, logout-tokens) | State, nonce, return-pad; token-ID's | 5 en 10 minuten, eenmalig leesbaar | Zie hierboven |
| Rate-limit | Teller per tenant en **IP-adres van de bezoeker** in de Redis-sleutel | 1 minuut (standaard) | Zie hierboven |
| Cookies | Sessiecookie (HttpOnly, Secure, SameSite Strict), flow-cookie (5 min), CSRF-cookie | Sessiecookie: sessieduur | Geen tracking- of voorkeurscookie in de backend |
| Browseropslag | `localStorage`: terug-navigatie (routepaden) en taalvoorkeur. Geen tokens | Geen vervaltijd; wissen bij uitloggen niet vastgesteld | Paden met een zaak-ID kunnen een identificerend ID bevatten: niet onderzocht |
| Keycloak | BSN en pseudoniem-account, inlogmiddel, tijdstippen | Ongeveer 36 uur voor de koppeling, sessie-BSN tot einde sessie | Zie [BSN in Keycloak](../hosting-en-configuratie/bsn-in-keycloak.md) |

## Logging, metrics en tracing

- Logs zijn JSON naar de console met alleen de tenant (OIN) en een correlatie-ID. Beveiligingsgebeurtenissen loggen type, tenant, actor (`issuer|sub`, een Keycloak-pseudoniem), uitkomst en reden, geen BSN.
- Bibliotheken die op DEBUG cookies, tokens en BSN's loggen staan vast op INFO.
- Metrics dragen alleen het tenantlabel. Persoonsgegevens in metrics zijn niet gevonden. Tracing zit niet in het image; voegt een gemeente een agent toe, dan is de inhoud van spans niet onderzocht.
- De frontend-nginx logt standaard pad en query, IP-adres, user-agent, referer en `X-Forwarded-For`. Bewaartermijn en afvoer: niet vastgesteld.
- **Bewaartermijn van logs en wie ze ontvangt, bepaalt de hosting van de gemeente.**

## Aandachtspunten voor de DPIA

Dit zijn waarnemingen uit de inventarisatie, geen beoordeling of verplichting.

1. **Bijzondere en gevoelige gegevens**: de BRP-koppeling kan nationaliteit, curatele, gezag en kiesrecht ophalen. De veldenlijst is per tenant te beperken.
2. **Gegevens van derden**: BRP-gezag bevat BSN's van ouders, derden en minderjarigen. Bewoning haalt BSN's van medebewoners op, die niet worden doorgegeven.
3. **BSN naar de bronnen**: het BSN gaat als zoekwaarde naar Zaken, Objecten-API, Open Klant en Open Product. Een zoekopdracht met BSN in de URL kan in logs van een proxy of gateway terechtkomen.
4. **Audit-spoor in de bron**: bronnen zien alleen de systeemgebruiker `nl-portal`. De burger staat alleen in `correctedBy` bij taken (met type-prefix) en berichten (kaal nummer). Die twee vormen verschillen.
5. **Klantcontacten**: Open Klant-klantcontacten worden niet op het kenmerk vertrouwelijk gefilterd en alleen de eerste pagina wordt opgehaald.
6. **Besluiten**: de audittrail met medewerker- en systeemgegevens wordt onverkort doorgegeven aan de browser.
7. **Prefill-objecten** in de Objecten-API worden niet door NL Portal opgeruimd; bewaartermijn daar: niet vastgesteld.
8. **Bestandsnamen en vrije invoer**: bestandsnamen van uploads, betaalreferenties en vrije JSON-velden in producten en taken kunnen persoonsgegevens bevatten. De inhoud is niet onderzocht.
9. **Documentatie die achterloopt**: de pagina [authenticatie en autorisatie](../architectuur/authentication-en-authorization.md) noemt het BSN nog onversleuteld in de Redis-sessie (#796). In de code is de identiteit versleuteld.

## Niet vastgesteld

- Wat de bronsystemen, de cloud gateway, de DigiD-leverancier en de betaalprovider zelf loggen en bewaren.
- Back-ups, replica's en versleuteling in rust voor Keycloak en Redis in productie.
- Hostinglocatie en subverwerkers; of de DigiD-NameID een BSN is (zie [BSN in Keycloak](../hosting-en-configuratie/bsn-in-keycloak.md)).
- Retentie van applicatie-, nginx-, ingress- en gateway-logs.
- Of fouttekst van een bron persoonsgegevens kan bevatten bij een onverwachte fout (de browser krijgt alleen een vaste melding met correlatie-ID).
- Welke GraphQL-velden de frontend feitelijk opvraagt per scherm.
- Of een betaling aan de ingelogde burger is gebonden, en replay-bescherming van de betaalwebhook.

## Gebruik door de gemeente

Neem per actieve koppeling een regel op in het verwerkingsregister met de bron, de gegevenscategorieën, de ontvangers en de bewaartermijn, en leg de grondslag en doelbinding vast. Voor de BRP-koppeling geeft het tenantbestand de doelbindingsheaders mee aan de bron (zie [tenantbestand](../hosting-en-configuratie/tenantbestand-flag-en-secret-store.md)).
