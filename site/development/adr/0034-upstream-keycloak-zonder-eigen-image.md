# 34. Upstream Keycloak op een vaste versie, zonder eigen image of provider

## Status

Geaccepteerd op 2026-12-20 (epic [#1280](https://github.com/pinkroccade/nl-portal/issues/1280)). Draait het besluit van #527 ("eigen provider in een eigen
image") terug. Sluit aan op [ADR 0022](./0022-backend-for-frontend-als-authenticatiepatroon.md) (BFF); de sessieregels daar blijven staan.

## Context

Het eigen image `nl-portal-keycloak` voegt aan Keycloak 26.8.2 één provider-jar toe met drie identity-provider-mappers
(`nlportal-saml-authncontext-note-mapper`, `nlportal-saml-attribute-note-mapper`, `nlportal-oidc-claim-note-mapper`) en verhardt het
image (code alleen leesbaar, setuid-bits eraf). Het image is niet bruikbaar op acceptatie en productie. Daar draait het ops-team eigen,
geharde images, en de omgevingen gebruiken het upstream-image. Het eigen image kost een bouwketen (provider-build, scan, SBOM,
ondertekening, smoke-test) en onderhoud bij elke Keycloak-versie, omdat de mapper-SPI intern is (`KC-SERVICES0047`).

DigiD loopt via een broker (Signicat) over OIDC. Native DigiD over SAML vraagt een eigen jar en valt buiten dit besluit.

## Besluit

- NL Portal gebruikt het upstream-image `quay.io/keycloak/keycloak` op een **vaste versie of digest**, nooit `latest`. Renovate bumpt de
  versie. Hardening is aan het ops-team; de repo dient test en ontwikkeling.
- Het betrouwbaarheidsniveau (`acr`) en het BSN komen met de **ingebouwde** mapper `oidc-user-session-note-idp-mapper` in een
  sessienotitie: `claims` = `acr` en `nin` (claimcontract, [ADR 0035](./0035-claimcontract-tussen-keycloak-en-de-bff.md); eerder `acting_subject_id`) met waarde `.+`, `are.claim.values.regex` aan. De mapper werkt als filter op
  claimnaam en -waarde, niet als kopie.
- De BFF beëindigt de Keycloak-sessie (OIDC `end_session` met `id_token_hint`) **vóór elke nieuwe login**. De ingebouwde mapper zet een
  notitie alleen als de claim aanwezig is; in een hergebruikte Keycloak-sessie blijft dan de waarde van de eerdere login staan.
  Bewezen met een simulator tegen 26.8.2: zonder logout houdt een tweede login zonder `acr` het eerdere niveau, met logout niet.
  Uitwerking (#1281): server-naar-server `GET` op het interne `end_session`-adres met `id_token_hint` en `client_id`, in `SessieBeeindiger`. Zonder portaalsessie
  (geen hint) gaat de login door. De login gaat alleen verder als de sessie aantoonbaar weg is; elke andere uitkomst start de login niet (503, securityevent `login_start_geweigerd` met reden `end_session`, fail closed): een 4xx, een 5xx, een time-out (2 seconden verbinden, 3 seconden lezen) en onbereikbaar.
  Gemeten tegen Keycloak 26.8.2 (`keycloak/integratietest/end-session.test.mjs`, zonder cookies zoals de BFF het doet): een geldige, een verlopen maar correct ondertekende en een al beëindigde hint geven 200 en de sessie bestaat daarna niet meer; een rommelhint, een hint met een ongeldige handtekening en een hint met een andere `client_id` geven 400 en laten de sessie bestaan, met het oude niveau en BSN. Een 4xx bewijst dus niet dat de sessie weg is. Gevolg: een portaalsessie met een hint die Keycloak niet meer aanvaardt (bijvoorbeeld na sleutelrotatie van het realm) kan niet opnieuw inloggen tot die portaalsessie verloopt; dat is een bewuste keuze boven een mogelijk oud niveau of BSN.
  Restrisico: een Keycloak-sessie waarvan de portaalsessie al is verlopen heeft geen hint en blijft buiten bereik; de SSO-tijden van het realm zijn daarom niet langer dan de portaaltijden (ADR 0022).
- De BFF toetst de kwalificatie van het BSN (`nin_type` = `BSN`, #550). De ingebouwde mapper doet dat niet.
- Is er later functionaliteit die inrichting niet dekt, dan komt er een eigen provider-jar die de omgeving importeert. Nu is dat niet nodig.

## Gevolgen

- Het eigen image, de provider (`keycloak/provider/`), de CI-keten voor het image (job `keycloak`, `stage-kc` tot `image-kc`, Sonar-job, Renovate-groep) en de
  integratietests van de mappers vervallen. De smoke-stack haalt het upstream-image op de vaste versie.
- Het realm-template (`digid.json`, `yivi*.json`) en de realmtests verwijzen naar de ingebouwde mapper in plaats van `nlportal-*`.
- De veiligheid van het niveau en BSN rust op de BFF (logout en kwalificatietoets) in plaats van op de mapper. De BFF-test moet de
  herauthenticatie bewijzen, ook tegen een echte Signicat-omgeving.
- **Signicat:** de architect beschouwt het gedrag van de echte Signicat-omgeving (levert zij bij elke login `acr` en `nin`, wat doet haar eigen sessie bij de logout) als bewezen (besluit 2026-12-20). Er is geen meting of testrun in de repo die dit aantoont; het besluit rust op de uitspraak van de architect.
- ASVS 5.0 en de assume-breach-aanpak (ADR 0032) blijven gelden; de vertrouwensgrens van de SAML-mappers (gepinde handtekening) vervalt met
  de SAML-koppeling uit dit image.

## Overwogen alternatieven

- **Eigen OIDC-mapper als losse jar.** Wist de notitie bij elke login en toetst de kwalificatie, maar kost onderhoud bij elke Keycloak-bump
  en een importstap in elke omgeving. Verworpen zolang de BFF hetzelfde afdekt.
- **BSN als gebruikersattribuut.** Zet het BSN in de Keycloak-database; botst met ADR 0022, besluit 11 (geen inloghistorie per BSN).
- **`latest`.** Niet herleidbaar en niet te testen; een nieuwe major kan de realm-import of de mapper-SPI breken.
