---
description: Hoe je lokaal een tweede gemeente toevoegt, een eigen API of mock op het mijngemeente-netwerk aansluit en de virusscan of Yivi via Ver.iD test.
---

# Lokaal draaien met Compose

Voor beheerders en ontwikkelaars die NL Portal lokaal opzetten en er eigen API's of mocks op aansluiten. Starten, inloggen, profielen en poorten staan in de [README van `docker-compose/`](https://github.com/pinkroccade/nl-portal/blob/main/docker-compose/README.md); deze pagina beschrijft wat daarna komt.

## Twee gemeenten

De stack bedient twee fictieve gemeenten, De Bosrand en Het Wijde Veld, elk met een eigen tenantbestand in `docker-compose/imports/tenants/`, een eigen Keycloak-realm en clientsleutel en een eigen BRP-bron. De host bepaalt de tenant: `debosrand.localhost` (ook `localhost`) of `hetwijdeveld.localhost`, beide op poort 3000. Een tenant meer toevoegen is een tenantbestand `<OIN>.yaml` erbij, zet de modules van de tenant aan in `imports/flags/` (zonder vermelding krijgt een tenant geen module), draai `mise run dev:setup` (genereert realm en sleutelpaar) en herstart; draai ook de `nl-portal-keycloak-config`-service opnieuw. Tabel, demogebruikers en bewijs: [README van `docker-compose/`](https://github.com/pinkroccade/nl-portal/blob/main/docker-compose/README.md#twee-gemeenten-de-bosrand-en-het-wijde-veld). Controleer een tenantbestand met de [validator](./tenantbestand-flag-en-secret-store.md#validator-en-controles).

## Het netwerk `mijngemeente`

De stack hangt standaard aan het Docker-netwerk `mijngemeente`. Andere applicaties uit het mijngemeente-ecosysteem draaien op hetzelfde netwerk, zodat ze elkaar op hostnaam bereiken, bijvoorbeeld `http://nl-portal-openzaak:8001`.

- **Wie het netwerk aanmaakt:** de eerste stack die start zonder `external: true`, dus de NL Portal-stack zelf. Een stack die als extern netwerk aansluit (zoals de mockserver hieronder) maakt het niet aan en faalt als het netwerk er nog niet is. Bestaat het netwerk al, gemaakt door een andere stack of met de hand, dan gebruikt `docker compose up` het toch en toont een waarschuwing dat het niet door deze stack is aangemaakt. Dat is geen fout.
- **Opruimen:** `docker compose down` probeert het netwerk te verwijderen, maar dat lukt niet zolang er containers van een andere applicatie op zitten; Compose meldt dan dat het netwerk nog in gebruik is.
- **Een ander netwerk:** zet `NL_PORTAL_NETWORK` in `docker-compose/.env`. De taken `mise run dev:diensten` en de `perf:*`-taken zetten zelf een eigen netwerk, zodat ze een draaiende quickstart niet raken.

## Een eigen API of mock aansluiten

1. **Zet de API op het netwerk.** Een eigen Compose-bestand sluit aan als extern netwerk:

   ```yaml
   networks:
       default:
           name: ${NL_PORTAL_NETWORK:-mijngemeente}
           external: true
   ```

   De containernaam is de hostnaam. [`voorbeelden/mockserver`](https://github.com/pinkroccade/nl-portal/tree/main/docker-compose/voorbeelden/mockserver) is een werkend voorbeeld met MockServer.

2. **Wijs de koppeling ernaar.** Zet de `url` van de koppeling in het tenantbestand (`docker-compose/imports/tenants/00000099000000000001.yaml`, onder `koppelingen.<naam>`) op de hostnaam van de container. Voor een API zonder authenticatie is `auth.type: geen`. Zie [Tenantbestand, flag en secret store](./tenantbestand-flag-en-secret-store.md) voor alle velden en authenticatietypes.

3. **Lever het geheim aan.** Het tenantbestand bevat alleen de *naam* van een geheim, nooit de waarde; hoe een naam een omgevingsvariabele wordt staat in [Tenantbestand, flag en secret store](./tenantbestand-flag-en-secret-store.md). Lokaal zet je de variabele onder `nl-portal-backend` in `compose.yaml`; de waarden komen uit `docker-compose/.env`, dat `mise run dev:setup` genereert (bijvoorbeeld `OPENZAAK_NLPORTAL_SECRET`). Als filemount kan het ook: een bestand onder `docker-compose/imports/koppelingen/` met het pad `nl-portal/geheimen/<naam>` en de waarde als inhoud, zie de [README van die map](https://github.com/pinkroccade/nl-portal/blob/main/docker-compose/imports/koppelingen/README.md). Een clientsleutel (`privateKeyBestand`, `authenticatie.sleutelBestand`) staat in de sleutelmap: `NL_PORTAL_SLEUTELMAP`, lokaal `docker-compose/.generated/tenants`.

4. **Herstart de backend** vanuit `docker-compose/`, zodat hij het tenantbestand opnieuw leest:

   ```shell
   docker compose restart nl-portal-backend
   ```

5. **Controleer de koppeling** in de [modulestatus](#modulestatus-uitlezen).

## Modulestatus uitlezen

Werkt een koppeling niet, kijk dan eerst naar de modulestatus op de beheerpoort. Die toont per module en API of de koppeling bereikbaar is, en de laatste foutcode:

```shell
curl -u "beheer:$BACKEND_BEHEER_PASSWORD" http://127.0.0.1:8091/actuator/modulestatus
```

`BACKEND_BEHEER_PASSWORD` staat in `docker-compose/.env`. De gebruikersnaam is `beheer` (`NLPORTAL_BEHEER_GEBRUIKERSNAAM` in `imports/backend.env`) en de poort volgt `BEHEER_PORT`. De statussen, velden en beveiliging staan in [Beheerpoort: modulestatus](./beheer-modulestatus.md). Een module die aan staat zonder koppeling faalt bij het eerste gebruik en toont dan `NOT_CONFIGURED`. Bij sommige modules (bijvoorbeeld KvK en BRP) weigert de backend zelfs te starten; de melding in de log noemt dan de ontbrekende koppeling.

## ClamAV (virusscan) lokaal

Lokaal is de virusscan optioneel: in `ontwikkeling` en `test` neemt de taakmodule uploads ook zonder scanner aan. Wil je het scanpad testen, start dan de scanner met het compose-profiel `clamav`:

```shell
docker compose --profile clamav up -d nl-portal-clamav
```

De eerste start downloadt de signature-database en kan enkele minuten duren; de container is klaar zodra de healthcheck slaagt (`docker compose ps`). De scanner luistert op `127.0.0.1:3310` (`CLAMAV_PORT`).
`docker-compose/imports/backend.env` heeft de verbinding al ingesteld; zonder draaiende scanner faalt een upload pas als er gescand wordt. Controleer de waarden en herstart de backend als je ze wijzigt:

```shell
NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_ENABLED=true
NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_PROPERTIES_HOSTNAME=nl-portal-clamav
NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_PROPERTIES_PORT=3310
```

Draait de backend met `bootRun` op de host in plaats van in compose, gebruik dan `localhost` als hostnaam. De backend logt bij de start `ClamAV virusscan is loaded with host: …`.
Een testbestand dat de scanner afwijst is het EICAR-testbestand. In Kubernetes: zie [ClamAV draaien in Kubernetes](./kubernetes/how-to-clamav.md).

## Inloggen met Yivi via Ver.iD (demo)

Het inlogmiddel dat de inwoner ziet is **Yivi**; Ver.iD is de broker waarlangs dat binnenkomt. Dat staat alleen in het realm (fragment `inlogmiddel/yivi-via-verid.json`), de IdP heet `yivi`. Alleen voor de lokale demo (`omgevingstype: ontwikkeling`): de realm-generator weigert Yivi via Ver.iD in elke andere omgeving. Het niveau staat vast op laag (`acr` `http://eidas.europa.eu/LoA/low`), want Ver.iD levert geen betrouwbaarheidsniveau (zie [#529](https://github.com/pinkroccade/nl-portal/issues/529)). Biedt Ver.iD later meer wallets met een BSN aan, dan wordt het middel generiek (#529).

1. **Ver.iD Studio**: maak een authentication voor de acceptatieomgeving, voeg Yivi toe met alleen de scope `nin`, voeg een merk toe en een OAUTH-secret, en activeer de flow. Zet onder *Redirect URIs* `http://localhost:8082/realms/nlportal/broker/yivi/endpoint` en, voor de testtool van Studio, `https://test.ver.id/authentication/callback`. Redirect URI's wijzig je alleen bij een gedeactiveerde flow.
2. **Test de flow in Studio** met scope `openid nin`. Het ID-token moet `nin.identifier` en `nin.identifier_type` (`NL_BSN`) bevatten.
3. **Zet in `docker-compose/.env`** (gitignored) `KEYCLOAK_VERID_CLIENT_ID`, `KEYCLOAK_VERID_CLIENT_SECRET` (de *Key as base64url* van het OAUTH-secret, niet het key-ID) en `DEMO_BSN` (jouw eigen BSN). Het BSN komt nooit in git.
4. **Genereer en laad het realm**: `mise run dev:setup`, daarna `docker compose run --rm nl-portal-keycloak-config`. `dev:setup` zet Yivi via Ver.iD in het realm en genereert onder `.generated/` een tenantvariant met `yivi` erbij en `haalcentraal/personen-test-data.json` (de demodata plus Merel Kooyman onder jouw BSN).
5. **Start de stack met de overlay**: `docker compose -f compose.yaml -f compose.demo.yaml -f compose.verid.yaml up -d`. Draaide de stack al, dan eerst `docker compose down -v`: `dev:setup` maakt nieuwe secrets.

Het BSN verlaat Keycloak als claim `nin` in de userinfo (ADR 0035, met `nin_type` = `BSN`); het staat niet in het ID-token en niet in het gebruikersprofiel. De BFF accepteert Yivi pas na [#677](https://github.com/pinkroccade/nl-portal/issues/677); tot dan test je alleen de Keycloak-kant (de accountconsole staat uit). Open in een privévenster deze autorisatie-URL van de client `nl-portal-backend`:

```text
http://localhost:8082/realms/nlportal/protocol/openid-connect/auth?client_id=nl-portal-backend&response_type=code&scope=openid&redirect_uri=http://localhost:3000/login/oauth2/code/00000099000000000001&kc_idp_hint=yivi&state=test&nonce=test&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256
```

Keycloak stuurt je door naar Ver.iD en na het goedkeuren in Yivi terug naar `http://localhost:3000/login/oauth2/code/...?code=...`. Dat adres geeft een fout, want de BFF handelt de login niet af; een `code=` in de adresbalk betekent dat de Keycloak-kant werkt. Krijg je het gewone gebruikersnaamscherm, dan staat `yivi` niet in het gegenereerde realm: draai `dev:setup` vanuit dezelfde checkout als de stack. Een fout op de Keycloak-pagina zelf staat in `docker compose logs nl-portal-keycloak`.

### Login eindigt op `?inloggen=mislukt`

De pagina noemt bewust geen reden. De BFF logt die als beveiligingsevent in de backend; de `reden` (bijvoorbeeld `vertegenwoordiging`, `niveau_te_laag`, `bsn_ongeldig`, `auth_time`) staat zonder BSN in:

```shell
docker compose logs nl-portal-backend | grep beveiligingsevent
```

## Zie ook

- [Feature flags: referentie](./feature-flags.md): modules aan of uit zetten in `imports/flags/nl-portal.flagd.json`.
- [Connectiviteit](./connectiviteit.md): een API-account aanmaken in het aan te sluiten systeem.
