---
description: Hoe je een systeem zoals Open Zaak koppelt, door eerst een API-account aan te maken in dat systeem en daarna de koppeling te configureren in het tenantbestand.
---

# Connectiviteit

NL Portal koppelt met alle common ground systemen op laag 1 zoals OpenZaak en de Open Object. Het koppelen van deze systemen verloopt altijd op ongeveer dezelfde manier:

1. In het aan te sluiten systeem moet een api account aangemaakt worden voor NL Portal
2. In NL Portal configureer je de url van het aan te sluiten systeem en de gegevens van het bij stap 1 aangemaakte account

#### Voorbeeld

Stel dat we een NL Portal instantie willen koppelen aan Open Zaak. Als eerste loggen we dan in in Open Zaak en gaan we naar Applicaties.![openzaak-beheer](./img/openzaak-beheer.png)

Vervolgens kun je daar een nieuwe applicatie toevoegen.

![openzaak-applicatie](./img/openzaak-applicatie.png)

Vul de client id van de nieuwe applicatie in en een secret key. Het vinkje "heeft alle autorisaties" mag alleen gebruikt worden op development omgevingen.

![openzaak-applicatie-clientid](./img/openzaak-applicatie-clientid.png)

Ga vervolgens naar het scherm beheer autorisatiegegevens en selecteer daar welke machtigingen NL Portal moet krijgen.

![openzaak-autorisaties](./img/openzaak-autorisaties.png)

Vervolgens configureer je de koppeling in het tenantbestand, onder `koppelingen`: daar staan de URL van het systeem, het type authenticatie (bijvoorbeeld `zgw-jwt`) en de client id. Het secret staat niet in het tenantbestand: dat verwijst op naam naar een secret in de secret store. Zie [Tenantbestand, flag en secret store](./tenantbestand-flag-en-secret-store.md) en het voorbeeld in [Document filtering](./document-filtering.md#voorbeeld).
