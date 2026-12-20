# E2E-suite en cross-tenant-rapport

Een Playwright-suite draait tegen de quickstart-compose met de twee demo-tenants, Gemeente De Bosrand en
Gemeente Het Wijde Veld ([#524](https://github.com/pinkroccade/nl-portal/issues/524) deel 2). Ze toetst wat
alleen een browser en twee tenants naast elkaar kunnen bewijzen, en levert per run het cross-tenant-rapport:
scenario, verwachting, uitkomst.

## Wat de suite toetst en wat ze niet dubbel doet

De smoke-poort (`smoke:stack`) en `keycloak:bff-login-test` toetsen het protocol zonder browser: de login als
`burger`, het authorization-request (PS256, PKCE), het sessiecookie, uitloggen met `id_token_hint` en een verkeerd
wachtwoord. Dat herhaalt de suite niet. Ze voegt toe:

| Scenario | Project | Verwachting |
|---|---|---|
| Inloggen per tenant | `login-chromium`, `login-firefox`, `login-webkit` | Het inlogformulier staat in het realm van de tenant, het overzicht verschijnt, het sessiecookie (`__Host-Http-NLP`) is `Secure`, `HttpOnly` en `SameSite=Strict`, en het eerste document-verzoek na de tussenpagina (`meta refresh`) stuurt het mee. |
| Cookie van de ene tenant bij de andere | `tenants` | De browser stuurt het niet naar de andere host; een handmatig meegestuurd cookie geeft `ingelogd: false` en `UNAUTHENTICATED` op GraphQL, in beide richtingen. |
| Beide tenants in één browser | `tenants` | Elke host heeft een eigen sessie; kruislings gebruik geeft niets. |
| Modules per tenant | `tenants` | De modulelijst (`/api/public/frontend`) verschilt: Het Wijde Veld heeft alleen `haalcentraal-brp` aan (naast het oude `product`). |
| Uitgeschakelde module onbereikbaar | `tenants` | De taak-query op Het Wijde Veld geeft `MODULE_NOT_AVAILABLE`, op De Bosrand komt dezelfde query door de gate. |
| Uitloggen | `tenants` | De portaalsessie is weg én de Keycloak-sessie van die login is beëindigd, per tenant. |
| Onbekende host | `tenants` | Elk backendpad geeft een kale 404 zonder cookies en zonder OIN, naam of domein van een tenant; een meegestuurde `X-Forwarded-Host` of `Forwarded` verandert dat niet. |
| Thema op de inlogpagina ([#915](https://github.com/pinkroccade/nl-portal/issues/915), [#1396](https://github.com/pinkroccade/nl-portal/issues/1396)) | `tenants` | Zonder sessie op `/inloggen`: de `<style id="nl-portal-frontend-theme">` is gelijk aan `theme.style` van de eigen host (en verschilt per tenant), de kop toont `theme.logo` van de eigen host (`alt=""`, link met `aria-label`) en het logo van de andere tenant staat nergens. Per tenant staat er één `<link rel="icon">` met `href` gelijk aan `theme.favicon` van de eigen host, en de favicon van de andere tenant staat nergens; zonder `theme.favicon` (route-onderschepping) blijft de standaardfavicon uit `index.html`. Zonder `theme.logo` (route-onderschepping) toont de kop het standaardlogo zonder fout; een falende configuratie (500) geeft het foutscherm (`role="alert"`) en "Opnieuw proberen" herstelt de pagina. De themaklasse is een globale property, geen tenantinstelling: de test toetst dat de klasse uit de configuratie van de host op `html` staat en dat er geen klasse van de andere tenant bijkomt. De demotenants hebben hiervoor een eigen `thema.logo`, `thema.favicon` en `thema.stijl` in `docker-compose/imports/tenants`. |
| Zaken uit meer dan één bron ([#1103](https://github.com/pinkroccade/nl-portal/issues/1103), epic [#1086](https://github.com/pinkroccade/nl-portal/issues/1086)) | `tenants` | Merel ziet de zaak uit Open Zaak (hoofdbron) en de kapvergunning uit de zaakbron-mock (`vergunningen`) in één lijst, zonder melding; het detail heeft de bronsleutel in het adres en toont "Afkomstig uit"; bij Fenna geeft de tweede bron een 503 en toont de pagina de melding "onvolledig" met de bronnaam en nooit "Er zijn geen zaken.". Niet gedekt: de trage bron (Tim, 20 seconden; de deadline van 5 seconden per bron is wel in de backend en heeft zijn eigen test in `ZakenLijstTest`) en alle bronnen falend (dat zou de gedeelde stack voor de andere scenario's verstoren). |

De cross-tenant-scenario's draaien in één browser (Chromium): het is server-gedrag. Alleen de login draait in drie
browsers, omdat de cookie-regels van de browser daar meetellen.

### Bekende beperkingen

Het rapport laat ze zien als `overgeslagen` of `bekende beperking`, met de reden.

- **WebKit en http.** WebKit stuurt `Secure`-cookies niet over http, ook niet naar `*.localhost` (getoetst met Playwright WebKit 27
  op Windows en op Ubuntu 24.04). De BFF zet alleen `__Host-`-cookies, dus de login slaagt in WebKit pas als de stack https
  spreekt. De WebKit-test staat als verwachte mislukking (`test.fail`): zodra de quickstart https biedt, meldt Playwright dat hij
  onverwacht slaagt en haal je de regel weg. Chromium en Firefox slagen. Een https-route in de CI-stack is beoordeeld en bewust
  niet gebouwd: ze vraagt TLS-terminatie met een vertrouwd certificaat voor beide tenanthosts, https-origins in de dev-realms
  (ontwikkeling gebruikt nu `http://<domein>:3000`), `KC_HOSTNAME` en de redirect-URI's, en `ignoreHTTPSErrors` of een CA in de
  browser. Dat is een eigen wijziging van de quickstart (vervolgissue, zie #524).
- **Menu van de SPA.** De frontend verbergt menu-items van een uitgeschakelde module (sinds [#921](https://github.com/pinkroccade/nl-portal/pull/921),
  [#666](https://github.com/pinkroccade/nl-portal/issues/666)). De suite toetst dat in de DOM: De Bosrand toont "Mijn taken",
  Het Wijde Veld niet.
- **Back-channel logout** is bewezen (geen beperking meer). Keycloak stuurt het logout-token in ontwikkeling naar `http://debosrand.localhost:8081/api/public/backchannel-logout`: het frontend-netwerkalias per tenanthost in `docker-compose/compose.yaml` en de interne poort 8081 (`scripts/lib/realm.mjs`) maken dat bereikbaar vanuit de Keycloak-container. De e2e-toets vond ook een fout in de backend: Keycloak ondertekent met `typ: logout+jwt`, terwijl Springs standaardvalidatie alleen `JWT` toeliet; elk echt logout-token werd als claimfout geweigerd. `JwksLogoutTokenDecoders` laat nu `JWT`, `logout+jwt` en een ontbrekend `typ` toe.

## Draaien

De suite staat in `frontend/packages/e2e` (pnpm-workspacepackage, `@playwright/test` exact gepind) en draait niet mee in
`mise run test`: ze vraagt Docker en images.

```shell
mise run smoke:images      # de drie images (lang: Docker compileert backend en frontend), of laat de CI ze bouwen
mise run e2e:browsers      # eenmalig: Chromium, Firefox en WebKit
mise run e2e:test          # stack starten via smoke:stack, smoke-controles, dan de suite; stack weer weg
```

De stack bevat naast de BRP-mock en de Diftar-mock ook Open Zaak (met de demo-fixtures) en de zaakbron-mock, voor het scenario met meer dan één zaakbron; de smoke-taak wacht dan ook op het laden van de Open Zaak-fixtures, dus een start duurt langer. De stackstart is die van de smoke-poort: `e2e:test` roept `smoke:stack` aan met `SMOKE_NA="mise run e2e:run"`, zodat de suite
draait terwijl de stack nog staat. Er is geen tweede stackstart. Tegen een stack die al draait (bijvoorbeeld
`SMOKE_KEEP=1 mise run smoke:stack`):

```shell
mise run e2e:run                              # alles
mise run e2e:run -- --project=tenants         # alleen de cross-tenant-scenario's
mise run e2e:run -- --project=login-firefox --headed
```

Op Linux moeten de tenanthosts voor Firefox en WebKit resolven: `echo "127.0.0.1 debosrand.localhost hetwijdeveld.localhost" | sudo tee -a /etc/hosts`
(Chromium doet dit zelf). `E2E_FRONTEND_POORT` en `E2E_KEYCLOAK_URL` overschrijven poort en Keycloak-adres.

## Het rapport lezen

`frontend/packages/e2e/rapport/` bevat `cross-tenant-rapport.md` en `.json` (scenario, omgeving, verwachting, waargenomen, uitkomst),
het HTML-rapport van Playwright en de traces van mislukte tests. Elke test legt zijn verwachting vooraf vast
(`verwacht()`) en noteert wat hij waarnam (`neemWaar()`); de uitkomst komt van Playwright zelf, dus het rapport kan geen groen
melden voor een test die faalde.

## In CI

De job `e2e-tenants` in `ci.yml` roept `_smoke-stack.yml` aan met `prebuilt: true` en `e2e: true`: dezelfde images als de job
`keycloak-stack` (uit `helm-image-*-build`), dezelfde stackstart. Hij is onderdeel van `ci-required` en draait ([#953](https://github.com/pinkroccade/nl-portal/issues/953)):

- op de PR bij elke wijziging die ook de smoke-stack raakt (`keycloak/`, `docker-compose/`, de smoke- en e2e-taken en -package,
  `scripts/dev-setup.mjs` en de realm-, clientsleutel- en tenantbestand-scripts, en de workflowbestanden zelf);
- op de PR bij elke wijziging onder `backend/`. De job loopt parallel aan `validate / build-be` en maakt de run hooguit ongeveer een minuut langer;
- in de merge queue bij een wijziging onder `frontend/`. Op de PR zou het backendimage de run van ~3,5 naar ~9 minuten brengen; in de queue
  komt er toch niets ongetest op `main`. Een fout zie je dan pas in de queue, die de PR eruit haalt. Het rapport staat in
de samenvatting van de job en als artefact `e2e-cross-tenant-rapport` (14 dagen).

## Een scenario toevoegen

Zet een `*.spec.ts` in `frontend/packages/e2e/tests`, begin elke test met `verwacht(info, "...")`, eindig met
`neemWaar(info, "...")` en gebruik `verzoek()` voor aanroepen met een eigen `Host` en eigen cookies. Houd de scenario's
onafhankelijk: ze draaien met één worker en delen de Keycloak-gebruiker `burger`, waarvan de suite het wachtwoord zelf zet.
