# NL-Portal x.x.x

requiredChartVersion: x.y.z (minimale versie van de Helm-chart `nl-portal` voor deze app-versie)

## Nieuwe Functionaliteit

De volgende functionaliteiten zijn nieuw toegevoegd:


## Bugfixes

De volgende bugs zijn opgelost

## Breaking changes

Er zijn geen breaking changes

## Deprecations

Er zijn geen deprecations

## Migratie-instructies

Voor het cloud team. Schrijf bij elk label "niets" als er niets te doen is, en zet erbij wie het doet (app-team of cloud team).

**Toevoegen:** nieuwe sleutels, secrets, flags of tenantvelden, met voorbeeldwaarde.

**Wijzigen:** hernoemde of van betekenis veranderde sleutels.

**Opruimen:** wat weg moet, ook buiten de values: secrets in Vault, gateway-regels en clientcertificaten, Keycloak-clients en redirect-URI's, verlopen flags.
Verwijder pas in productie nadat de nieuwe versie daar draait, zodat een rollback mogelijk blijft.

## Bekende problemen

Er zijn geen bekende problemen
