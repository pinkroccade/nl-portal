# Bewaartermijn van burgeraccounts in Keycloak: onderbouwing

Deze pagina onderbouwt de standaardwaarde van 24 uur voor `accountBewaartermijn` (ticket
[#797](https://github.com/pinkroccade/nl-portal/issues/797)), zodat een functionaris gegevensbescherming (FG) of een CISO de keuze kan beoordelen. Wat
er in de database staat, beschrijft [BSN in Keycloak: input voor verwerkingsregister en DPIA](./bsn-in-keycloak.md).

## De keuze

Per realm verwijdert de workflow `bsn-opruimen` het burgeraccount (en daarmee `federated_identity` met het BSN) `accountBewaartermijn` na de login.
Standaard `PT24H`. De achtergrondtaak van Keycloak voert verlopen stappen standaard één keer per 12 uur uit.

## Waarom langer dan de sessieduur

* De absolute sessieduur is in de realm-template begrensd op 8 uur (tenantregel; het onderzoek mat 10 uur in de testrealm). Verdwijnt het account tijdens een
  sessie, dan vervalt die sessie mee en wordt de burger midden in een handeling uitgelogd.
* De generator van de workflow weigert daarom een termijn die korter is dan de absolute sessieduur van de tenant.

## Waarom niet korter

* Onder de sessieduur kan niet. Daarboven levert korter weinig op: het interval van de achtergrondtaak (12 uur) bepaalt hoe snel er daadwerkelijk wordt
  verwijderd, niet de termijn. Een termijn van 9 uur is in de praktijk niet veel anders dan 24 uur.
* Binnen de termijn blijft de Keycloak-`sub` stabiel: een burger die dezelfde dag opnieuw inlogt, krijgt hetzelfde account, en de audit-actor in het
  logboek van de backend blijft binnen die termijn aan één burger te koppelen. Dat helpt bij het onderzoek van een incident op dezelfde dag.
* Het is een keuze en geen afgeleide waarde: de AVG vraagt om niet langer te bewaren dan nodig, en de gemeente beoordeelt zelf wat nodig is. De standaard is
  een redelijk uitgangspunt; pas hem aan met de FG.

## Effectieve maximale bewaartijd

Termijn plus het interval van de achtergrondtaak: standaard 24 + 12 uur, dus **tot ongeveer 36 uur** na de login. Het interval is instelbaar met
`spi-events-listener--workflow-event-listener--step-runner-task-interval` op de Keycloak-server; de integratietest zet het op 3 seconden, productie laat het op 12 uur.

**Niet vastgesteld:** vanaf welk moment de termijn telt als iemand binnen de termijn opnieuw inlogt, en of een tweede login de verwijdering opschuift. Een
account dat 24 uur na de eerste login wordt verwijderd, kan dan midden in een tweede sessie vallen. Beoordeel dit voordat u de termijn dicht bij de
sessieduur zet; met 24 uur tegen een sessie van maximaal 8 uur is de kans klein, maar niet uitgesloten.

## Wat dit niet afdekt

* **Back-ups en replica's** van de Keycloak-database: wat in de database stond, staat ook in back-ups tot die verlopen. Niet onderzocht.
* **Logboeken** van de database, de reverse proxy of de beheerder: niet onderzocht (het Keycloak-logboek bevat bij standaard logniveau het BSN niet).
* **De sessierij** in `offline_user_session`: die volgt de sessie, niet de workflow.
* Het BSN dat de backend zelf in de Redis-sessie bewaart ([#796](https://github.com/pinkroccade/nl-portal/issues/796)).

## Afgewogen alternatieven

| Alternatief | Uitkomst |
|---|---|
| Tijdelijke gebruikers (`doNotStoreUsers`, feature `transient-users`) | Getest: er wordt niets in `federated_identity` bewaard. Afgevallen: de feature is in 26.8.2 experimenteel, het is een extra buildpad voor het image, en de `sub` is bij elke login anders, zodat de audit-actor niet meer aan een burger te koppelen is. Mogelijk een proef na een besluit over de audit-actor. |
| Persistente gebruikerssessies uitzetten | Afgevallen: Keycloak noemt volatiele sessies verouderd sinds 26.8 en wil ze verwijderen; alle sessies gaan verloren bij een herstart; het dekt alleen het sessie-BSN en niet `federated_identity`. Niet getest. |
| Pseudoniem als koppelsleutel (ander principal-attribuut) | Afgevallen voor nu: hangt af van wat de DigiD-aansluiting meelevert; niet onderzocht. Het BSN moet toch in `acting_subject_id`. |
| Eigen SPI die bij uitloggen verwijdert | Niet onderzocht; eigen onderhoud op een interne Keycloak-interface. |

## Gevolg voor audit-actor en `sub`

De backend gebruikt de `sub` als `Gebruiker.subject` en als actor in beveiligingsgebeurtenissen en logregels. Na de termijn heeft dezelfde burger een
andere `sub`: gebeurtenissen over meer dan een termijn heen zijn niet aan één burger te koppelen. Toegang tot zaken gaat op het BSN uit userinfo, niet
op `sub`, dus functioneel breekt er niets (alleen gelezen in `backend/zgw/common-ground-authentication` en `portal-authentication`; de frontend is niet bekeken).
Back-channel logout werkt op `sid` en niet op `sub`.

## De termijn aanpassen

Zet `accountBewaartermijn` (ISO-8601, bijvoorbeeld `PT48H`) in het tenantbestand en draai `mise run keycloak:workflows` opnieuw; de taak
vervangt de bestaande workflow en is herhaalbaar. De generator weigert een termijn korter dan de absolute sessieduur.
