---
status: needs-review
---

# Integraties

### &#x20;Integratie-componenten

Integraties kunnen worden toegevoegd. De volgende integraties worden meegeleverd:&#x20;

1. [**OpenZaak**](https://openzaak.org/). Ingelogde gebruikers hebben inzage in hun Zaken zoals vastgelegd in OpenZaak.&#x20;
2. [**Documenten API**](https://vng-realisatie.github.io/gemma-zaken/standaard/documenten/index). Documenten worden geupload en gedownload via de Documenten API specificatie. Deze wordt ondersteund door OpenZaak en DMS-en.&#x20;
3. [**HaalCentraal Basisregistratie Persoonsgegevens**](https://haalcentraal.pleio.nl/).  Na inlog met DigiD worden BRP gegevens opgehaald.&#x20;
4. **HaalCentraal Handelregister**. Na inlog met eHerkenning worden KVK gegevens opgehaald.&#x20;
5. [**Objects API**](https://vng.nl/projecten/overige-objecten-registratie-api). Voor informatie-arm notificeren van Verzoeken, Taken en Berichten.
6. [**Keycloak**](https://www.keycloak.org/). Voor authenticatie, eventueel gekoppeld aan DigiD / eHerkenning.
7. **Een tweede zaakbron** (leesbron, vergunningen uit RX-Mission). Zaken uit meerdere zaakbronnen staan in één lijst; een ontbrekende bron geeft een melding. Gebouwd in epic [#1086](https://github.com/pinkroccade/nl-portal/issues/1086); de acceptatie bij RX (#1105) staat open. Zie [Zaak](./zaak.md#zaakbronnen).

### Later ondersteund

Deze integraties zijn nog niet in NL Portal gebouwd:

- [**OpenKlant 1.0**](https://vng-realisatie.github.io/gemma-zaken/standaard/klantinteracties/index). Voor de opslag van klantgegevens binnen een organisatiedomein. De client is nog niet gebouwd ([#681](https://github.com/pinkroccade/nl-portal/issues/681)).
- De afsprakenmodule voor MijnAgenda; die wacht op een vastgestelde API-spec ([#577](https://github.com/pinkroccade/nl-portal/issues/577)).

&#x20;
