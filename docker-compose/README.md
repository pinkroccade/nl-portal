# NL Portal met Docker Compose

NL Portal is een open source portaal waarin inwoners en ondernemers hun zaken, taken, berichten en
persoonsgegevens bij de gemeente inzien. Deze map start de portal lokaal, met Keycloak als
inlogvoorziening en een fictieve gemeente: **Gemeente De Bosrand**.

## Snel starten

Vereist: Docker met Compose 2.24 of hoger en [mise](https://mise.jdx.dev/) (of Node.js 24).

```shell
mise run dev:setup          # eenmalig, in de repo-root: willekeurige secrets, realm en sleutelpaar
mise run keycloak:image     # eenmalig: het eigen Keycloak-image (met de NL Portal-mappers)
cd docker-compose
docker compose up -d --build
```

Open <http://localhost:3000> en log in als `burger` / `burger` (BSN 999993847). Het inloggen loopt via de
backend (BFF): de browser krijgt alleen een `HttpOnly`-sessiecookie en nooit een token. De host bepaalt de
tenant: open het portaal via `localhost` of `debosrand.localhost` (de domeinen van de tenant). De beheerder
van Keycloak (<http://localhost:8082/admin>) is `admin` met `KEYCLOAK_ADMIN_PASSWORD` uit `.env`.

Backend en frontend worden hier lokaal gebouwd. Liever de gepubliceerde images (`ghcr.io/pinkroccade`, met de BFF)? Zet dan
`NL_PORTAL_BACKEND_IMAGE`, `NL_PORTAL_FRONTEND_IMAGE` en `NL_PORTAL_KEYCLOAK_IMAGE` in `docker-compose/.env`; dan vervalt `--build`
en ook `mise run keycloak:image`.
De standaardopzet is frontend, backend, Keycloak en de sessiestore (Redis met ACL). Persoonsgegevens verschijnen
met de BRP-mock:

```shell
docker compose --profile brp-mock up -d
```

## Twee gemeenten: De Bosrand en Het Wijde Veld

Dezelfde stack bedient twee fictieve gemeenten, elk op een eigen domein en logisch gescheiden:

| | Gemeente De Bosrand | Gemeente Het Wijde Veld |
|---|---|---|
| Portaal | <http://debosrand.localhost:3000> (ook `localhost`) | <http://hetwijdeveld.localhost:3000> |
| Tenantbestand | `imports/tenants/00000099000000000001.yaml` | `imports/tenants/00000099000000000002.yaml` |
| Keycloak-realm | `nlportal` | `00000099000000000002` (het OIN) |
| Demo-burger (`burger` / `burger`) | Merel Kooyman, BSN 999993847 | Pieter Veldkamp, BSN 999993653 |
| Modules (flagd, per OIN) | alle modules van de demo | alleen de BRP |
| BRP-bron | `nl-portal-haalcentraal-personen` (5010) | `nl-portal-haalcentraal-personen-wijdeveld` (5012), eigen demodata |

Browsers lossen `*.localhost` zelf op naar 127.0.0.1. De modules staan per tenant aan met targeting op het OIN in
`imports/flags/`; een tenant die er niet in staat krijgt geen enkele module. Elke gemeente heeft een eigen sleutelpaar
(`mise run dev:setup` maakt het) en een eigen realm: een sessie, login, flowcookie of ID-token van de ene gemeente werkt niet op
het domein van de andere en geeft een securityevent. Het bewijs staat in de tests `TenantBindingTest`, `CallbackTest` en
`TweeDemoTenantsAppTest` (backend).

## Inloggen met DigiD (lokale simulator)

De inlogpagina toont naast "Gebruikersnaam en wachtwoord" de kaart **DigiD**. Echte DigiD is lokaal niet bereikbaar (aansluiting en
PKIo-certificaat nodig); de kaart stuurt daarom naar een nep-DigiD: een tweede realm `digid-sim` in dezelfde Keycloak
(<http://localhost:8082/realms/digid-sim>). Het pad is hetzelfde als bij echte DigiD: kaart, `kc_idp_hint=digid`, de koppeling `digid` van het
realm van de gemeente, een SAML-assertion met handtekening (het certificaat staat vastgepind in de koppeling), de mappers van het eigen Keycloak-image
en de BFF die niveau en BSN toetst. `mise run dev:setup` genereert het realm (`.generated/keycloak/digid-sim.json`, met een eigen sleutelpaar) en
`docker compose run --rm nl-portal-keycloak-config` laadt het. Het realm komt alleen bij tenants met `omgevingstype: ontwikkeling`; de generator
weigert het in elk ander omgevingstype.

| Gebruikersnaam / wachtwoord | Naam | BSN | Gedrag |
|---|---|---|---|
| `merel` / `merel` | Merel Kooyman | 999993847 | De demo-burger van De Bosrand: de BRP-mock heeft haar en haar gezin |
| `martin` / `martin` | Martin Gerard Maassen | 999990184 | Tweede persoon in de BRP-mock van De Bosrand |
| `vera` / `vera` | Vera Veenstra | 999994001 | Woont op een adres van de Diftar-mock met veel ledigingen |
| `lieke` / `lieke` | Lieke Leegwater | 999994013 | Woont op een adres van de Diftar-mock zonder ledigingen of stortingen |
| `stijn` / `stijn` | Stijn Storm | 999994025 | Woont op een adres van de Diftar-mock met alleen stortingen in een verzamelcontainer |
| `hugo` / `hugo` | Hugo Hoekstra | 999994037 | Woont op een adres van de Diftar-mock met huisletter en toevoeging |
| `petra` / `petra` | Petra Pronk | 999994049 | Twee zaken bij de zaakbron-mock (normaal) |
| `fenna` / `fenna` | Fenna Falen | 999994050 | De zaakbron-mock geeft een fout (503) |
| `tim` / `tim` | Tim Trager | 999994062 | De zaakbron-mock antwoordt na 20 seconden |
| `leon` / `leon` | Leon Leeg | 999994074 | De zaakbron-mock heeft geen zaken voor deze persoon |
| `pieter` / `pieter` | Pieter Veldkamp | 999993653 | De demo-burger van Het Wijde Veld |
| `ongeldig` / `ongeldig` | Onno Ongeldig | 999990008 | BSN die de elfproef niet haalt: de BFF weigert de login (reden `BSN_ONGELDIG`); om de weigering te zien |

Elke gebruiker levert het BSN als `ActingSubjectID` met de sectorprefix `s00000000:`, zoals DigiD in de `NameID`; de BFF haalt die prefix eraf en toetst
negen cijfers met de elfproef. De simulator werkt op elk portaal (De Bosrand en Het Wijde Veld): kies de gebruiker bij de tenant waar zijn BSN in de BRP-mock staat.
De niveaus volgen de `AuthnContextClassRef`-volgorde Basis, Midden, Substantieel, Hoog; de demo-tenants vragen minimaal Basis (`minimumNiveau: basis`). Een
hoger minimum laat de simulator opschalen tot dat niveau (opnieuw wachtwoord).

Een gewone burger heeft geen `legal_subject_id`: Keycloak zet die claim als lege tekst in de userinfo en `Inlogbeslisser` telt een lege claim niet als vertegenwoordiging, dus de DigiD-login van een gewone burger slaagt.

**DigiD Machtigen is niet gesimuleerd.** De kaart toont de knop "Inloggen als gemachtigde" alleen als de tenant `digid-machtigen` aan heeft. De BFF
weigert `digid-machtigen` nu nog (`Inlogbeslisser`: geen ondersteuning, ook geen `legal_subject_id`); zolang dat zo is bouwt de simulator er niets voor. Zodra de BFF
machtigen ondersteunt, komt er een tweede koppeling `digid-machtigen` en een gebruiker met `legal_subject_id` bij.

Op dev en acceptatie gebruikt NL Portal geen simulator maar DigiD-preproductie; zie de [deployment-guide](../site/hosting-en-configuratie/deployment-guide.md#inlogmiddelen-per-omgeving).

## Demo: zaken en taken

```shell
docker compose -f compose.yaml -f compose.demo.yaml up -d
```

Start daarnaast Open Zaak, Open Object en Open Notificaties met demo-fixtures en zet de modules voor zaken en
taken aan (`imports/flags/nl-portal.demo.flagd.json`). Het laden van de fixtures duurt de eerste keer een paar minuten.
De demo start ook Open Klant (contactgegevens), de BRP- en Bewoning-mock en een mock van het Sociaal Portaal (<http://localhost:8095>).
De mocks gebruiken eigen demodata (`imports/haalcentraal/`): Merel Kooyman (BSN 999993847) woont met haar partner en drie
minderjarige kinderen op één adres, dus Mijn gegevens toont vijf inwoners.

### Taak-demo: externe taak naar de backoffice

Een externe taak komt in Open Object en verschijnt voor de burger in NL Portal. De link in de taak opent de mock van het
Sociaal Portaal, een statische landingspagina die de backoffice voorstelt (`imports/sociaal-portaal-mock/index.html`).

```shell
bash voorbeelden/taak/taak-aanmaken.sh                       # vanuit docker-compose/
bash voorbeelden/taak/taak-aanmaken.sh "Eigen titel" 999993847   # eigen titel en BSN
```

Log daarna in op <http://localhost:3000> als `burger` / `burger` (BSN 999993847) en open de taak. Het script leest
`OBJECTS_API_TOKEN` uit `.env` en maakt een Taak V2 met `soort: url` aan.

## Afval (Diftar-mock)

De module afval leest de afvalgegevens van een Diftar-api. Lokaal staat daar de Diftar-mock (`nl-portal-diftar-mock`) voor: in de
demo-opzet draait hij altijd, en bij `mise run dev:diensten` via het profiel `afval`. Hij luistert op poort 1080 (`DIFTAR_MOCK_PORT`).
De dataset van de mock zit ingebakken in het image: hij kent alleen de adressen hieronder, elk ander adres geeft een 404 (adres
onbekend). De koppeling `afval` staat in het tenantbestand van De Bosrand (`imports/tenants/00000099000000000001.yaml`) en de module
staat daar aan via `permission.afval.enabled` (`imports/flags/`).

| Testpersoon (DigiD-simulator) | BSN | Adres | Scenario |
|---|---|---|---|
| Vera Veenstra (`vera`) | 999994001 | Diftarstraat 12, 1234AB | Veel ledigingen |
| Lieke Leegwater (`lieke`) | 999994013 | Diftarstraat 14, 1234AB | Bekend adres, maar geen ledigingen en geen stortingen |
| Stijn Storm (`stijn`) | 999994025 | Diftarstraat 16, 1234AB | Alleen stortingen (in een verzamelcontainer), geen ledigingen |
| Hugo Hoekstra (`hugo`) | 999994037 | Diftarstraat 18 A bis, 1234AB | Huisletter en toevoeging; zonder huisletter en toevoeging kent de mock het adres niet |
| Merel Kooyman (`merel`) | 999993847 | King Olivereiland 64, 2551JV | Adres onbekend: de mock kent dit adres niet |

Deze BRP-testpersonen bestaan alleen in de demo-opzet: alleen `compose.demo.yaml` mount `imports/haalcentraal/personen-test-data.json`
in de BRP-mock van De Bosrand. De bevraging zelf volgt in epic #616; zolang die er niet is, toont het portaal nog geen afvalgegevens.

## Tweede zaakbron (zaakbron-mock)

Epic #1086 laat het zakenscherm zaken uit meer dan één ZGW-bron samenvoegen. Lokaal staat de tweede bron als mock
(`nl-portal-zaakbron-mock`, een MockServer met vaste verwachtingen in `imports/zaakbron-mock/expectations.json`): in de demo-opzet
draait hij altijd, en bij `mise run dev:diensten` via het profiel `zaakbron`. Hij luistert op poort 1081 (`ZAAKBRON_MOCK_PORT`).
In het tenantbestand van De Bosrand is hij de bron `vergunningen` naast de hoofdbron `zaken` (Open Zaak); de drie koppelingen heten
`zaken-vergunningen`, `catalogi-vergunningen` en `documenten-vergunningen`.

> **Niet geverifieerd tegen RX.**
> De antwoorden zijn vastgelegd in de vorm die de publieke ZGW-specificatie (ZRC 1.5, ZTC 1.3) beschrijft, en niet overgenomen van een
> echt RX-antwoord: er is nog geen toegang tot RX preprod (zie
> [onderzoek RX-zaken-API](../site/development/research/rx-zaken-api-en-baseline.md)). Alle gegevens zijn verzonnen en elk antwoord draagt de header
> `X-Fixture-Herkomst` met die waarschuwing. Ordering, paginagrootte en `expand` van RX zijn dus niet nagebootst. De mock geeft altijd één pagina
> (`next: null`) en negeert `ordering`, `pageSize`, `expand` en het filter open of gesloten, en geeft bij elk zaaktype dezelfde drie statustypen; de rolcontrole (`/rollen`) beslist hij niet per BSN, de toegang volgt hier alleen uit het zoeken per BSN.

Het scenario volgt uit de testpersoon, zodat je niet hoeft te herstarten:

| Testpersoon (DigiD-simulator) | BSN | Scenario van de bron |
|---|---|---|
| Petra Pronk (`petra`) | 999994049 | Normaal: een open (bouw) en een afgeronde zaak (evenement, met resultaat) |
| Merel Kooyman (`merel`) | 999993847 | Normaal: één open kapvergunning, naast haar zaken in Open Zaak (samengestelde lijst) |
| Fenna Falen (`fenna`) | 999994050 | Fout: het zoeken geeft een 503 (`problem+json`) |
| Tim Trager (`tim`) | 999994062 | Traag: het zoeken antwoordt na 20 seconden. De bron `vergunningen` heeft een deadline van 5 seconden (`deadline: PT5S`): na 5 seconden telt de bron als ontbrekend (reden `TE_TRAAG`) en wacht de lijst niet de volle 20 seconden. Dat gedrag staat in de backend-test `ZakenLijstTest`; de e2e-suite toetst dit scenario niet |
| Leon Leeg (`leon`) | 999994074 | Leeg: de bron antwoordt zonder zaken |

Een eigen scenario zet je tijdelijk bij een draaiende mock via de MockServer-API
(`PUT http://localhost:1081/mockserver/expectation`, dashboard op `/mockserver/dashboard`); een herstart laadt weer het bestand. Voor een
blijvend scenario pas je `expectations.json` aan. Deze BRP-testpersonen en gebruikers bestaan alleen in de demo-opzet
(`imports/haalcentraal/personen-test-data.json`, `keycloak/realm-template/ontwikkeling/digid-sim.json`); `mise run dev:setup` genereert het realm opnieuw.

## Optionele profielen

| Profiel | Start | Poort |
|---|---|---|
| `brp-mock` | BRP Personen-mocks (De Bosrand en Het Wijde Veld) | 5010, 5012 |
| `bewoning` | Bewoning-mock | 5011 |
| `openzaak` | Open Zaak met fixtures | 8001 |
| `objecten` | Open Object en Open Notificaties met fixtures | 8010, 8012 |
| `openklant` | Open Klant met fixtures | 8014 |
| `openproduct` | Open Product met fixtures | 8015 |
| `zaakbron` | Zaakbron-mock: de tweede zaakbron van De Bosrand (vergunningsysteem) | 1081 |
| `clamav` | ClamAV-virusscanner | 3310 |

Profielen combineer je vrij: `docker compose --profile openzaak --profile clamav up -d`. De koppelingen
(URL's en verwijzingen naar secrets) staan in het tenantbestand `imports/tenants/00000099000000000001.yaml`.

## Poorten en netwerk

Elke service publiceert zijn eigen poorten op `127.0.0.1`; `docker compose ps` toont ze.

| Poort | Service | Variabele |
|---|---|---|
| 3000 | frontend | `FRONTEND_PORT` |
| 8080 | backend (API en GraphQL) | `BACKEND_PORT` |
| 8091 | backend-beheerpoort (actuator, modulestatus) | `BEHEER_PORT` |
| 8082 | Keycloak | `KEYCLOAK_PORT` |
| 6379 | sessiestore (alleen voor een `bootRun` op de host) | |
| 8000 | debugger van de backend, alleen dev-variant | `JDWP_PORT` |

Binnen de stack bereiken services elkaar via hun naam op het netwerk `mijngemeente` (`NL_PORTAL_NETWORK`), bijvoorbeeld
`http://nl-portal-open-object:8010`. Open Zaak is de uitzondering: het weigert zaak-URL's met een hostnaam zonder punt, dus de
koppelingen gebruiken zijn alias `http://nl-portal-openzaak.test:8001`. De browser bereikt Keycloak op `localhost:8082`; de backend bereikt het via het
netwerk (`interneBasisUrl` in het tenantbestand) en valideert de issuer van de tenant, ook als het token intern is opgehaald.

## Eigen URL's en mocks

Wijs een koppeling naar een eigen API door de `url` in het tenantbestand te wijzigen en de backend te herstarten.
Een eigen mock sluit als extern netwerk aan op `mijngemeente`; zie [voorbeelden/mockserver](voorbeelden/mockserver/compose.yaml) en de [beheerpagina](../site/hosting-en-configuratie/lokaal-draaien-met-compose.md).

## Dev-variant en bootRun

```shell
docker compose -f compose.yaml -f compose.dev.yaml up -d --build
```

Bouwt backend en frontend uit deze werkboom met een debugger op poort 8000; combineer met `-f compose.demo.yaml`.
Wie de apps buiten Docker draait (`./gradlew :app:bootRun`, `pnpm dev`), start de diensten zonder app-containers met
`mise run dev:diensten`; `dev:setup` schrijft daarvoor een tenantbestand met localhost-adressen naar `.generated/tenants-host`.

## Smoke-poort (CI)

`mise run smoke:images` bouwt backend, frontend en Keycloak als `nl-portal-*:smoke` (in CI uit de stage-bundels van de run met
`SMOKE_BUILD_MODE=ci`); `mise run smoke:stack` start deze compose ermee onder projectnaam `nlp-smoke`, wacht op health en draait
de login van `burger` op De Bosrand met een GraphQL-verzoek erachteraan. De images zijn in te stellen met
`NL_PORTAL_BACKEND_IMAGE`, `NL_PORTAL_FRONTEND_IMAGE` en `NL_PORTAL_KEYCLOAK_IMAGE`. De poorten zijn vast: stop een draaiende
quickstart eerst. In CI: `.github/workflows/_smoke-stack.yml` (#524); in `build-once.yml` draait de poort op de digests van de ene image-build per stack (`SMOKE_BUILD_MODE=extern`, #646), dezelfde digests die daarna getagd en ondertekend worden.

## Configuratie

| Wat | Waar |
|---|---|
| Backend | `imports/backend.env` |
| Frontend | `imports/frontend.env` |
| Tenant: domeinen, inlog, koppelingen | `imports/tenants/` ([uitleg](../site/hosting-en-configuratie/tenantbestand-flag-en-secret-store.md)) |
| Feature flags | `imports/flags/` ([referentie](../site/hosting-en-configuratie/feature-flags.md)) |
| Secrets | `.env`, gegenereerd door `mise run dev:setup` |

`mise run dev:setup` opnieuw draaien geeft nieuwe secrets en een nieuw sleutelpaar; start de stack daarna leeg met
`docker compose down -v`.

## Meer

- Keycloak, realm en inlogmiddelen: [keycloak.md](../site/hosting-en-configuratie/keycloak.md)
- Demo-fixtures bijwerken: [demo-fixtures.md](../site/development/demo-fixtures.md)
- Performancetesten (`compose.perf.yaml`; `mise run perf:stack-up` bouwt het Keycloak-image zelf, een aparte `keycloak:image` is daar niet nodig): [performance-testing.md](../site/development/workflows/performance-testing.md)
- Productie-inrichting: [deployment guide](../site/hosting-en-configuratie/deployment-guide.md)
- Op Windows: zet `core.autocrlf` op `false`, anders falen de init-scripts op `\r`.
