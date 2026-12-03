# Changelog

All notable changes to the `nl-portal` chart. The chart has its own SemVer, independent of the app version; a breaking
change in the values is a major bump and comes with an upgrade note. A pull request that changes the chart adds a line
here (or updates the docs under `site/hosting-en-configuratie/kubernetes/`), see `mise run helm:docs-touched`.

## 0.1.0

First release: backend and frontend Deployments and Services, tenant files and client keys, an optional Ingress,
Pod Security "restricted" by default, the actuator on a separate management port. Published as a signed OCI artifact
on `oci://ghcr.io/pinkroccade/charts/nl-portal`.

## 0.1.2

`backend.featureFlagContext.tenant` and `.environment` set the evaluation context of the feature flags
(`NLPORTAL_FEATUREFLAGS_CONTEXT_TENANT` and `_ENVIRONMENT`), so a flag file can target per tenant and environment.
Tests now guard that the flag file is mounted as a directory (no `subPath`) and that a flag change restarts the pods
(`checksum/flags`).

## 0.1.3

De module-flags heten `permission.<module>.enabled` (was `ops.<module>.enabled`): hernoem `ops.berichten.enabled` en
`ops.documentenapis.enabled` in `backend.featureFlags` en target op de OIN van de tenant. `backend.featureFlagContext.tenant`
wordt genegeerd: de tenant komt uit het request (#521).

## 0.2.0

**Breaking (values):** `backend.featureFlagContext.tenant` is verwijderd; het schema weigert de sleutel nu. De tenant in de
evaluatiecontext is de OIN van de tenant van elk request, dus targetingregels schrijf je op de OIN en er is geen
`NLPORTAL_FEATUREFLAGS_CONTEXT_TENANT` meer. Haal de sleutel uit je values en pas `tenant == <naam>` in je flagbestand aan
naar de OIN (#175, #521). `backend.featureFlagContext.environment` blijft.

## 0.2.1

Documentatie: ook `haalcentraal-brp` wordt aan- en uitgezet met een feature flag (`permission.haalcentraal-brp.enabled` in
`backend.featureFlags`, standaard uit). Zet de flag aan voor tenants die BRP gebruiken, anders is de BRP-query na de upgrade niet
beschikbaar (#521).

## 0.3.0

**Breaking (values):** `backend.besluitenapi` kent alleen nog `enabled`. `url`, `clientId` en `secretKey` zijn verwijderd en de
backend-Deployment zet de env `NLPORTAL_CONFIG_BESLUITENAPI_PROPERTIES_*` niet meer. De Besluiten API is een koppeling in het
tenantbestand (`koppelingen.besluitenapi`) met het secret uit `NL_PORTAL_GEHEIMEN_<OIN>_BESLUITENAPI_SECRET`. Haal de sleutels uit je
values, voeg de koppeling toe aan elk tenantbestand en zet het secret; met de oude properties weigert de backend op te starten (#514).

## 0.4.0

**Breaking (values):** `backend.modules.openklant2` kent alleen nog `enabled`. `contactgegevensApiUrl`, `klantinteractiesApiUrl` en de
secret-sleutel `backend.secretKeys.openklant2Token` zijn verwijderd en de backend-Deployment zet de env
`NLPORTAL_CONFIG_OPENKLANT2_PROPERTIES_*` niet meer. OpenKlant is een koppeling in het tenantbestand (`koppelingen.openklant`, auth-type
`api-key` met header `Authorization`) met het token uit `NL_PORTAL_GEHEIMEN_<OIN>_OPENKLANT_TOKEN` (waarde `Token <token>`); de referentie van
digitale adressen en het codeRegister staan onder `modules.openklant`. Haal de sleutels uit je values, voeg koppeling en module toe aan
elk tenantbestand en zet het secret; met de oude properties weigert de backend op te starten (#515).

## 0.5.0

**Breaking (values):** `backend.modules.openproduct` kent alleen nog `enabled`. `productApiUrl`, `productTypeApiUrl` en de secret-sleutel
`backend.secretKeys.openproductToken` zijn verwijderd en de backend-Deployment zet de env `NLPORTAL_CONFIG_OPENPRODUCT_PROPERTIES_*` niet meer.
OpenProduct zijn koppelingen in het tenantbestand: `koppelingen.openproduct` (Producten API) en `koppelingen.openproduct-producttypen`
(Producttypen API), beide met auth-type `api-key` en header `Authorization`, en optioneel `koppelingen.openproduct-dmn` voor de DMN-engine
(auth-type `zgw-jwt`, of `api-key` met een `Basic`-waarde). Het token komt uit `NL_PORTAL_GEHEIMEN_<OIN>_OPENPRODUCT_TOKEN` (waarde
`Token <token>`); het objecttype van de prefill staat onder `modules.openproduct.prefillObjectTypeUrl`. De DMN-instellingen (client-id, secret,
gebruikersnaam, wachtwoord) en de SSL-sleutel van de DMN-client zijn vervallen: de cloud gateway doet de mTLS. Haal de sleutels uit je values,
voeg koppelingen en module toe aan elk tenantbestand en zet het secret; met de oude properties weigert de backend op te starten (#516).

## 0.5.1

Alleen documentatie en tests: de chart-README en de commentaren in `Chart.yaml` beschrijven dat `appVersion` de laatst gepromoveerde release volgt, en een test
borgt dat `image.tag` een build `<versie>-<sha>` kan zijn (#610). Geen wijziging in de gerenderde manifests.

## 0.5.2

Alleen documentatie en tests: `tenancy.keysDefaultMode` (standaard 0440, 288 decimaal) is bewust zo: de secretmount is van root met als groep de `fsGroup` van de pod,
en de backend leest de sleutel via die groep. De backend toetst numeriek (uid en gid, niet op naam) en weigert wereld-leesbare, groep-schrijfbare en
vreemd-groep-bestanden. Een test borgt standaardmodus en `fsGroup`; geen wijziging in de gerenderde manifests (#551).

## 0.6.0

**Breaking (values):** met `ingress.enabled: true` weigert de chart te renderen zolang `backend.trustedProxies` leeg is. Zonder die lijst telt de backend het adres van de
ingresscontroller voor de login-limiet, zodat alle burgers van een tenant één teller delen. Vul `backend.trustedProxies` met het adres of de CIDR van de ingresscontroller;
zonder ingress mag de lijst leeg blijven. Een eigen ingress buiten de chart wordt niet afgevangen: zet de lijst dan ook (#795).

## 0.7.0

**Breaking (values):** de backend versleutelt de identiteit (met het BSN) in de Redis-sessie en start buiten ontwikkeling niet zonder sessiesleutel. Zet in het Secret van
`backend.existingSecret` de sleutel `NL_PORTAL_AUTHENTICATION_BFF_SESSIE_SLEUTEL` (base64 van 32 willekeurige bytes, één per cel; de sleutelnaam is te wijzigen via
`backend.secretKeys.sessieSleutel`). Voor rotatie staat een sleutelring in hetzelfde Secret als `NL_PORTAL_AUTHENTICATION_BFF_SESSIE_SLEUTELS_<n>_VERSIE`, `_SLEUTEL` en
`_ACTIEF`, nooit samen met de enkele sleutel. De chart kan de inhoud van het Secret niet toetsen; de backend weigert op te starten zonder sleutel. Bij de uitrol
vervallen de bestaande, nog leesbare sessies in Redis: burgers moeten eenmalig opnieuw inloggen (#796).
