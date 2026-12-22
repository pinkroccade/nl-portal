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

## 0.8.0

**Breaking (values):** de oude opstartschakelaars zijn vervallen. `backend.modules.<module>.enabled` bestaat niet meer voor `zakenapi`, `catalogiapi`,
`documentenapis`, `objectenapi`, `besluitenapi`, `openklant2`, `openproduct`, `haalcentraalBrp`, `kvk`, `verificatie`, `taak` en `berichten`: het schema weigert de
sleutels en de chart rendert `NLPORTAL_CONFIG_<MODULE>_ENABLED` voor deze modules niet meer (de backend weigert op te starten als er nog een staat, ook via
`backend.extraEnv`). Een module staat nu per tenant aan met de flag `permission.<module>.enabled` in `backend.featureFlags` en de koppelingen en modules in het
tenantbestand. De afhankelijkheidscontrole van de chart (`taak` heeft `objectenapi` nodig, enzovoort) vervalt: de backend bewaakt de afhankelijkheden zelf. Haal de
sleutels uit je values, zet per tenant de flag aan en haal `NLPORTAL_CONFIG_*_ENABLED` uit `backend.extraEnv`. `backend.modules.clamav` (met
`NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_ENABLED`), `formulieren`, `product`, `prefill` en `dmn` blijven; de chart rendert de werkingsloze
`NLPORTAL_CONFIG_{PRODUCT,PREFILL,DMN}_ENABLED` niet meer (#162).

## 0.9.0

**Breaking (values):** `backend.modules.product`, `backend.modules.prefill` en `backend.modules.dmn` zijn vervallen: de backend las `NLPORTAL_CONFIG_PRODUCT_*`,
`NLPORTAL_CONFIG_PREFILL_*` en `NLPORTAL_CONFIG_DMN_*` niet meer, dus de chart zette env-variabelen zonder werking. Het schema weigert de sleutels en de chart rendert die
variabelen niet meer. Haal de drie blokken uit je values; de producttypen, de prefill en de DMN-engine staan in het tenantbestand (`koppelingen.openproduct*`,
`modules.openproduct`). `backend.modules.formulieren` blijft: de formuliermodule leest de objecttype-URL nog (#842).

## 0.9.1

Alleen documentatie: een leeg `REDIS_PASSWORD` of een lege `backend.redis.host` laat de backend in een cel voor `productie` of
`acceptatie` niet starten (#841).

## 0.10.0

**Breaking (values):** `backend.modules.formulieren` (`enabled` en `formDefinitionObjectTypeUrl`) is vervallen: het schema weigert de sleutel en de chart rendert
`NLPORTAL_CONFIG_FORM_PROPERTIES_FORMDEFINITIONOBJECTTYPEURL` niet meer. De backend weigert op te starten zolang die omgevingsvariabele (of
`nl-portal.config.form.*`) nog staat, ook via `backend.extraEnv`. Het objecttype van de formulierdefinities is nu per tenant: zet
`modules.taak.formulierObjectTypeUrl` in het tenantbestand (verplicht naast `modules.taak.objectTypeUrl`) en haal `backend.modules.formulieren` uit je values en de
env-variabele uit `backend.extraEnv`. De typecontrole op formulierdefinities valt niet meer weg bij een lege waarde (#865, #846).

## 0.10.1

Alleen documentatie: elke chartversie die `values.yaml` of het schema wijzigt, krijgt in deze changelog drie labels: **Toevoegen:** (nieuwe sleutels, secrets en
flags, met voorbeeldwaarde), **Wijzigen:** (hernoemd of van betekenis veranderd) en **Opruimen:** (wat het cloud team moet verwijderen, ook buiten de values:
secrets in Vault, gateway-regels, Keycloak-clients en redirect-URI's, verlopen flags). Schrijf "niets" als er niets te doen is. De controle
`mise run helm:upgrade-notes-check` waarschuwt als een label ontbreekt (#869).

## 0.11.0

Via de frontend-nginx (quickstart, of een uitrol zonder de backendpaden op de Ingress) telt de login-limiet het adres van de burger, niet dat van de ingresscontroller.
De nginx las tot nu toe nooit de keten uit `X-Forwarded-For` en stuurde het adres van de verbinding door (#812).

**Toevoegen:** `frontend.trustedProxies` (lijst van IP's of CIDR-blokken van de ingress vóór de frontend-nginx, bijvoorbeeld `[10.0.0.0/8]`). De chart zet er
`NL_PORTAL_FRONTEND_TRUSTED_PROXIES` mee; leeg volgt `backend.trustedProxies`, dus met een Ingress en `backend.trustedProxies` hoef je niets te zetten.
Loopt het verkeer voor `/graphql`, `/api`, `/oauth2`, `/login` of `/logout` door de frontend-nginx, zet dan ook het podnetwerk van de frontend (het adres waar de backend de
nginx vandaan ziet) in `backend.trustedProxies`: de backend leest `X-Forwarded-For` alleen van zijn vertrouwde proxy's.
De chart weigert te renderen als `frontend.trustedProxies` (of de terugval) iets bevat wat de frontend-nginx weigert: een hostnaam, of een te breed blok (prefix onder /8 voor IPv4, onder /16 voor IPv6).
Let op de terugval: de frontend krijgt via `backend.trustedProxies` ook de adressen die de backend vertrouwt, en omgekeerd vertrouwt de backend daardoor het podnetwerk van de frontend. Dat podnetwerk kan dan ook
`X-Forwarded-For`, `Forwarded` en `X-Forwarded-Host` zetten. Beperk het met een NetworkPolicy, of zet een eigen `frontend.trustedProxies` met alleen de adressen van de ingress.
**Wijzigen:** niets in de bestaande values. Een nieuw frontend-image is nodig voor de werking; de ConfigMap-checksum herstart de frontend-pods.
**Opruimen:** niets.

## 0.12.0

De terugval van `frontend.trustedProxies` op `backend.trustedProxies` blijft, maar is nu zichtbaar: `NOTES.txt` (bij `helm install` en `helm upgrade`) waarschuwt als
`frontend.trustedProxies` leeg is en `backend.trustedProxies` een blok breder dan één adres bevat (alles behalve een los adres, IPv4 `/32` of IPv6 `/128`). Het podnetwerk in dat blok
kan dan `X-Forwarded-For`, `Forwarded` en `X-Forwarded-Host` zetten. De waarschuwing laat de uitrol slagen en wijzigt geen resource (geen herstart van pods) (#906).

Een kapot flagbestand liet de rollout slagen: de pod startte en werd ready, de provider logde `Invalid flag configuration` en de flag telde als afwezig (een ops-flag viel dan stil
terug op zijn standaard in de code). De chart weigert dat nu bij het renderen (`helm template`, `helm install`, `helm upgrade`), dus vóór de uitrol (#630). Bewust geen readiness die
faalt: die zou bij een noodrem juist de rollout blokkeren.

**Toevoegen:** niets in de values voor de waarschuwing in `NOTES.txt`. Het schema van `backend.featureFlags` kent nu het flagd-formaat: `flags` (per flag verplicht `state` ENABLED of DISABLED, een niet-lege `variants` en een
`defaultVariant`; verder alleen `targeting` en `metadata`), `metadata`, `$schema` en `$evaluators`. De chart controleert ook dat `defaultVariant` in `variants` staat.
**Wijzigen:** `backend.featureFlags` met een andere topsleutel dan hierboven, of een flag met een onbekende sleutel (bijvoorbeeld de typefout `targetting`), een ongeldige `state`, zonder `variants` of `defaultVariant`, of met een `defaultVariant` die niet in
`variants` staat, rendert niet meer en geeft een foutmelding met de naam van de flag. Pas je flagbestand aan; `defaultVariant: null` (flagd laat de code-default bepalen) wordt ook geweigerd.
Wil je de waarschuwing in `NOTES.txt` weg: zet een eigen `frontend.trustedProxies` met alleen de adressen van de ingress (bijvoorbeeld `[10.1.2.3]`), of beperk het verkeer naar de pods met een NetworkPolicy en laat de waarschuwing bewust staan.
**Opruimen:** niets.

## 0.13.0

De standaard image-tag (`appVersion`) is nu 0.2.0: de gepromoveerde release. Geen wijziging in de values of het contract.

## 0.14.0

**Breaking (values):** `frontend.idleTimeoutMinutes` (`IDLE_TIMEOUT_MINUTES` in de frontend-ConfigMap) is vervallen: de backend is leidend voor de inactiviteitstijd van een sessie, per tenant uit `sessie.inactiviteit` in het tenantbestand (hoogstens 15 minuten). De frontend leest die tijd uit het sessie-endpoint en waarschuwt alleen (#898).

**Toevoegen:** niets.
**Wijzigen:** een open tabblad verloopt nu echt na de inactiviteitstijd van de tenant: de poll naar ongelezen berichten en de verversing van de frontend-configuratie houden de sessie niet meer open (header `X-NLP-Achtergrond`). Voor wie `frontend.idleTimeoutMinutes` leeg liet verandert verder niets; het schema kent de waarde niet meer.
**Opruimen:** verwijder `frontend.idleTimeoutMinutes` uit je eigen values; het schema weigert de sleutel nu. Wil je een kortere inactiviteitstijd, zet `sessie.inactiviteit` in het tenantbestand.

## 0.15.0

De standaard image-tag (`appVersion`) is nu 0.2.1: de gepromoveerde release. Geen wijziging in de values of het contract.

## 0.16.0

De standaard image-tag (`appVersion`) is nu 0.2.2: de gepromoveerde release. Geen wijziging in de values of het contract.

## 0.17.0

De standaard image-tag (`appVersion`) is nu 0.2.3: de gepromoveerde release. Geen wijziging in de values of het contract.

## 0.18.0

De standaard image-tag (`appVersion`) is nu 1.0.0: de gepromoveerde release. Geen wijziging in de values of het contract.

## 1.0.0

De chart gaat samen met de app naar 1.0.0 (ADR 0036): vanaf nu geldt de compatibiliteitsbelofte voor de Helm-values en het schema, met
deprecation-periode en verplichte upgrade-notes. De standaard image-tag (`appVersion`) blijft 1.0.0. Geen wijziging in de values of het contract.
