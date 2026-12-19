# BSN in Keycloak: input voor verwerkingsregister en DPIA

Deze pagina beschrijft wat NL Portal en Keycloak feitelijk doen met het BSN in de Keycloak-database, zodat een gemeente het kan overnemen in haar
verwerkingsregister en in een gegevensbeschermingseffectbeoordeling (DPIA). De velden volgen de uitleg van de Autoriteit Persoonsgegevens over de
[verantwoordingsplicht](https://www.autoriteitpersoonsgegevens.nl/themas/basis-avg/avg-algemeen/verantwoordingsplicht) (pagina bijgewerkt 24 december 2024,
gelezen op 3 december 2026; eigen samenvatting). De onderbouwing van de bewaartermijn staat in
[Bewaartermijn van burgeraccounts in Keycloak: onderbouwing](./bsn-bewaartermijn-onderbouwing.md). Het ticket is
[#797](https://github.com/pinkroccade/nl-portal/issues/797).

::: warning Wat deze pagina niet doet
De gemeente is verwerkingsverantwoordelijke; wie verwerker is (leverancier of hoster) en wat de grondslag is, vult de gemeente zelf in. Alles hieronder
is vastgesteld op Keycloak 26.8.2 met een nep-BSN in een testomgeving. Wat niet is vastgesteld, staat onderaan en is in de tekst gemarkeerd met
**niet vastgesteld**.
:::

## Wat er staat en hoe lang

Bij een DigiD-login via de SAML-koppeling bewaart Keycloak de `NameID` van de assertion. Als die het BSN is, staat het BSN op deze plekken:

| Plek | Inhoud | Hoe lang |
|---|---|---|
| `federated_identity` (kolommen `federated_user_id` en `federated_username`) | het BSN, twee keer | tot het burgeraccount wordt verwijderd (zie hieronder); zonder maatregel: voor altijd |
| `user_entity` | de gebruiker `digid-handmatig.<uuid>` of vergelijkbaar; geen BSN in de naam | idem |
| `offline_user_session.data` (gewone SSO-sessie, `offline_flag = 0`) | het BSN op drie plekken: `brokerUserId`, de sessienotitie `acting_subject_id` en `SAML_FEDERATED_SUBJECT_NAME_ID` | tot uitloggen of verlopen van de sessie, plus de opruimvertraging van Keycloak (gemeten: de rij was na ruim 5 minuten weg bij een sessie van 2 minuten) |

Niet gevonden: het BSN als gebruikersattribuut van de burger in het portal-realm, het BSN in het Keycloak-logboek (standaard logniveau) en het BSN
in het ID-token (het staat alleen in userinfo).

## Wat NL Portal hiertegen doet

Per realm staat de workflow `bsn-opruimen` (Keycloak-functie *workflows*, standaard aan in 26.8): na een login verwijdert de workflow het
burgeraccount, en daarmee de koppeling, na de bewaartermijn (ISO-8601-duur, standaard `PT24H`, minimaal de absolute sessieduur; per realm in te stellen via `KEYCLOAK_BEWAARTERMIJN` bij `mise run keycloak:workflows`, niet in het tenantbestand). De
workflow wordt per realm gezet met `mise run keycloak:workflows` (zie [Keycloak configuratie](../../hosting-en-configuratie/keycloak.md#bsn-in-de-keycloak-database)).
In productie staan persistente gebruikerssessies uit (`--features-disabled=persistent-user-sessions`, [#1317](https://github.com/pinkroccade/nl-portal/issues/1317)): het sessie-BSN staat dan alleen in het geheugen van Keycloak en niet in de database; de rij `offline_user_session` in de tabel hierboven bestaat dan niet. Acceptatie mag persistente sessies aan houden; de tabel hierboven geldt dan daar. Bij de OIDC-koppeling (Signicat, ADR 0034) bewaart `federated_identity` de `sub` van de broker en niet het BSN; of die `sub` bij echt Signicat-verkeer het BSN is, is niet vastgesteld ([#550](https://github.com/pinkroccade/nl-portal/issues/550)).

## Invoer voor het verwerkingsregister

Veldnamen volgens de AP-uitleg. Overnemen mag; pas aan waar uw situatie afwijkt.

| Veld | Wat NL Portal/Keycloak hier feitelijk doet |
|---|---|
| Categorieën persoonsgegevens | Het BSN in de `NameID`, plus het door Keycloak aangemaakte account (willekeurige gebruikersnaam en id, geen naam of adres). Daarnaast sessiegegevens: inlogmiddel, betrouwbaarheidsniveau, tijdstippen. **Niet vastgesteld:** of de `NameID` van een echte DigiD-aansluiting het BSN bevat of een sectornummer of pseudoniem. De repository dwingt bij DigiD de `NameQualifier` `urn:nl-eid-gdi:1.0:id:legacy-BSN` af en laat de login anders falen, maar dat is niet getoetst tegen echt DigiD-verkeer ([#550](https://github.com/pinkroccade/nl-portal/issues/550)). Bij de OIDC-koppeling via Signicat is niet onderzocht of de `sub` het BSN is. |
| Categorieën betrokkenen | Burgers die met DigiD inloggen bij het portaal van de gemeente. Gemachtigden en vertegenwoordigden: het onderzoek betrof alleen een login met één BSN; `legal_subject_id` komt alleen in de sessie als het attribuut er is. |
| Doeleinden | Het identificeren van de burger bij het inloggen. Keycloak heeft het BSN daarvoor niet blijvend nodig; het bewaart het als bijwerking van het koppelen van een externe identiteit. De grondslag vult de gemeente in. |
| Bewaartermijn | Koppeling en account: de bewaartermijn (standaard 24 uur, gerekend vanaf de eerste login binnen een termijn) plus het interval van de achtergrondtaak (standaard 12 uur), dus effectief tot ongeveer 36 uur na de login. Sessie: tot uitloggen of verlopen (maximaal 8 uur absoluut) plus enkele minuten. Back-ups en replica's: **niet vastgesteld**, die volgen het beleid van de beheerder. |
| Categorieën ontvangers | Binnen NL Portal: de backend (haalt het BSN uit userinfo voor de sessie) en beheerders met toegang tot de beheerconsole of de database. Het BSN gaat vanuit de sessie door naar de zaaksystemen (zie [authenticatie](../../architectuur/authentication-en-authorization.md)); dat valt buiten deze pagina. |
| Doorgifte buiten de EER | NL Portal zelf stuurt het BSN niet buiten de EER. Waar Keycloak en de database draaien, bepaalt de beheerder; dat is niet vastgesteld voor uw hosting. Bij de OIDC-koppeling via Signicat is de locatie van die dienst niet onderzocht. |
| Beveiligingsmaatregelen | Opruiming van het account (hierboven); geen gebruikersevents (`eventsEnabled: false`; ze bevatten naar verwachting de NameID, niet getoetst); BSN niet in het ID-token; toegang tot beheerconsole en database beperkt (de gemeente of hoster regelt dit; niet getoetst in deze repository); versleuteling van de database en het transport: niet vastgesteld. |

## Invoer voor de DPIA

**Risico.** Wie de Keycloak-database of een back-up ervan kan lezen, ziet BSN's van burgers die zich ooit aanmeldden. Zonder opruiming groeit dat
bestand met elke nieuwe burger en blijft het bestaan; de blootstelling is dan niet begrensd in tijd.

**Getroffen maatregelen.**

1. Opruiming van het burgeraccount en de koppeling na de bewaartermijn (workflow `bsn-opruimen`, standaard 24 uur). Aangetoond op Keycloak 26.8.2: na de
   workflow zijn `federated_identity` en de gebruiker verwijderd, en de integratietest `bsn-opruimen.test.mjs` bewaakt dat.
2. De sessierij met het BSN verdwijnt bij uitloggen en kort na verlopen van de sessie.
3. Gebruikersevents staan uit; het BSN staat niet in het ID-token; geen BSN in het Keycloak-logboek bij standaard logniveau.

**Restrisico.**

* Tussen login en verwijdering (tot ongeveer 36 uur) staat het BSN in de database, en in elke back-up die in die periode is gemaakt, zolang die back-up bestaat.
* Het sessie-BSN staat in de database zolang de sessie bestaat.
* Na de termijn is het account weg en geeft een nieuwe login een nieuwe Keycloak-`sub`: gebeurtenissen in het logboek zijn over de termijn heen niet aan
  een burger te koppelen. Dat is privacy-vriendelijk maar beperkt het onderzoek van een incident.
* Een tweede login binnen de termijn schuift de verwijdering niet op: de termijn telt vanaf de eerste login (afgeleid uit de Keycloak-bron van 26.8.2, zonder `concurrency` in de workflow; niet zelf getoetst). De BFF houdt een eigen sessie en bewaart geen refreshtoken, dus de burger wordt hierdoor naar verwachting niet midden in een handeling uitgelogd.

**Open invulvelden voor de gemeente.** NL Portal vult deze niet in.

| Veld | Invullen door |
|---|---|
| Eigenaar van het restrisico (voor de periode tot de opruiming en voor back-ups); de verwerkingsverantwoordelijke is de logische kandidaat | gemeente: ____ |
| Grondslag van de verwerking | gemeente: ____ |
| Oordeel van de functionaris gegevensbescherming (FG) | FG: ____ |
| Gekozen bewaartermijn (standaard `PT24H`) en reden bij afwijking | gemeente/beheerder: ____ |
| Bewaartermijn van back-ups en replica's van de Keycloak-database | beheerder: ____ |
| Locatie van Keycloak, database en back-ups (binnen de EER ja/nee) | beheerder: ____ |
| Rolverdeling (verwerkingsverantwoordelijke, verwerker, subverwerker) | gemeente: ____ |

## Wat niet is vastgesteld

* Of de `NameID` van een echte DigiD-aansluiting (Logius, Toegang of Signicat) het BSN is. Alles hierboven gaat ervan uit dat het zo is, zoals het
  ticket aanneemt.
* Back-ups, replica's en databaselogboeken van de beheerder.
* De exacte opruimvertraging van sessies bij de standaardinstellingen en de inhoud van admin-events.
* Het Keycloak-logboek op debug-niveau.
* Gedrag van back-channel logout wanneer Keycloak een gebruiker verwijdert.
* Of de workflow ook werkt in andere realms dan de testrealm `portal`.
* Dat keycloak-config-cli 6.5.1 geen workflows importeert, is afgeleid uit de versie en niet zelf uitgeprobeerd.
