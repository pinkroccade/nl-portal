# Verwerkingsregister

Deze pagina is de vindplaats voor de informatie- of privacyadviseur van de gemeente die het verwerkingsregister en de
gegevensbeschermingseffectbeoordeling (DPIA) invult voor NL Portal. Per verwerking staat hier wat NL Portal feitelijk doet
met persoonsgegevens, met een link naar de uitgewerkte beschrijving. Wat de gemeente zelf moet invullen, staat apart, zodat
beide partijen weten wie wat levert.

## Wat de gemeente zelf invult

De gemeente is verwerkingsverantwoordelijke. De gemeente legt daarom zelf vast wie verwerker is (de leverancier of de
hoster) en wat de grondslag van elke verwerking is. NL Portal legt dit niet vast en kan dit niet voor de gemeente
bepalen. De uitgewerkte pagina's geven per verwerking aan welke velden voor rekening van de gemeente of de beheerder
komen.

## Wat NL Portal levert

Per verwerking levert NL Portal een feitelijke beschrijving: welke gegevens het portaal verwerkt, uit welke bron die
gegevens komen, welke ontvanger ze krijgen en hoe lang ze bewaard worden. Elke beschrijving linkt naar een eigen pagina
met de uitwerking en de onderbouwing. Wat NL Portal niet heeft vastgesteld, staat in de beschrijving als
**niet vastgesteld**; de gemeente of de beheerder vult dat aan voor de eigen situatie.

## Verwerkingen

| Verwerking | Gegevens | Bron | Ontvanger | Bewaartermijn | Uitwerking |
|---|---|---|---|---|---|
| BSN in Keycloak | Het BSN in de `NameID` van de DigiD-assertie (twee keer in `federated_identity`), het door Keycloak aangemaakte account (willekeurige gebruikersnaam en id, geen naam of adres) en sessiegegevens (inlogmiddel, betrouwbaarheidsniveau, tijdstippen). Of de `NameID` van een echte DigiD-aansluiting het BSN is: niet vastgesteld. | De DigiD-login via de SAML-koppeling (`NameID` uit de assertion). | Binnen NL Portal: de backend (haalt het BSN uit userinfo voor de sessie) en beheerders met toegang tot de beheerconsole of de database. Vanuit de sessie door naar de zaaksystemen (buiten deze beschrijving). Wie verwerker is: vult de gemeente in. | Koppeling en account: standaard 24 uur plus het interval van de achtergrondtaak (standaard 12 uur), dus tot ongeveer 36 uur na de login. Sessie: tot uitloggen of verlopen (maximaal 8 uur absoluut) plus enkele minuten. Back-ups en replica's: niet vastgesteld. | [BSN in Keycloak](bsn-in-keycloak.md), [onderbouwing van de bewaartermijn](bsn-bewaartermijn-onderbouwing.md) |
| Afval (Diftar) | Het BSN (alleen naar de BRP), het woonadres, het verblijfsobject en de inschrijfdatum uit de BRP, en het afvalverbruik (ledigingen en stortingen) per adres uit Diftar. | Haal Centraal BRP en de Diftar Ledigingen API, via de cloud gateway. | De inwoner zelf; de BRP (BSN) en Diftar (adres of verblijfsobject en periode, nooit het BSN). Wie verwerker is: vult de gemeente in. | NL Portal bewaart niets (geen opslag, geen cache). Bewaring en logging bij de bronnen en de gateway: niet vastgesteld. | [Afval](afval.md) |

## Nog niet beschreven

- De verwerkingen van de overige modules volgen in een eigen issue.
