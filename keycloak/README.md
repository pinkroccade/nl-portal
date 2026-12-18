# Keycloak in NL Portal

NL Portal draait het **standaard upstream-image van Keycloak** op een vaste versie en digest. Er is geen eigen image en geen
eigen provider meer ([ADR 0034](../site/development/adr/0034-upstream-keycloak-zonder-eigen-image.md)). Het realm leunt op de
ingebouwde mappers van Keycloak; het contract tussen Keycloak en de BFF staat in
[ADR 0035](../site/development/adr/0035-claimcontract-tussen-keycloak-en-de-bff.md).

- **Image:** `quay.io/keycloak/keycloak:26.8.2@sha256:…`, de enige plek van versie en digest is `docker-compose/compose.yaml`
  (de `image`-regel van `nl-portal-keycloak`). `NL_PORTAL_KEYCLOAK_IMAGE` overschrijft die in `docker-compose/.env`.
  `scripts/keycloak-image-ref.mjs` leest de referentie voor de mise-taken; die weigert `latest` en een referentie zonder digest.
- **DigiD:** via de broker Signicat over OIDC. Native DigiD over SAML valt buiten deze repository (ADR 0034).
- **Inlogmiddelen in het realm:** fragmenten in `realm-template/inlogmiddel/` (`digid`, `yivi`, `yivi-via-verid`, `gebruikersnaam`).
  De generator `scripts/lib/realm.mjs` voegt per tenant alleen de fragmenten van de ingeschakelde inlogmiddelen toe.

## Het realm en het claimcontract

De koppeling `digid` (`realm-template/inlogmiddel/digid.json`) is een OIDC-broker. Zij zet met de ingebouwde mapper
`oidc-user-session-note-idp-mapper` de claims `acr` en `nin` in de sessienotitie, met een vaste `nin_type` = `BSN` en
`inlogmiddel` = `digid`. Elke login schrijft de notities opnieuw, dus een waarde van een eerdere login blijft niet staan.
De client `nl-portal-backend` zet die notities in het contract van ADR 0035:

| Claim | Waar | Betekenis |
|---|---|---|
| `inlogmiddel`, `acr` | ID-token | het inlogmiddel en het betrouwbaarheidsniveau (`basis`, `midden`, `substantieel`, `hoog`; de simulator levert die namen, voor Signicat ontbreekt de mapping, #1285) |
| `nin`, `nin_type` | userinfo | het nummer van de burger en het soort (`BSN`); nooit in het ID-token |

De BFF is leidend. Hij weigert een login met een ontbrekende of onbekende `acr`, een ontbrekende `nin_type` of een `nin` dat
de elfproef niet haalt, met een vaste reden (`Inlogbeslisser`). Het BSN staat dus niet in het ID-token, dat als
`id_token_hint` de browser in gaat.

**Vóór elke login beëindigt de BFF de Keycloak-sessie** (`SessieBeeindiger`, ADR 0034). Zonder die stap zou een tweede login
zonder `acr` het niveau van de eerste houden. De login gaat alleen door als Keycloak met 2xx bevestigt (gemeten in `integratietest/end-session.test.mjs`); een 4xx, 5xx of time-out geeft een 503.

## DigiD-simulator (alleen lokaal)

`realm-template/ontwikkeling/digid-sim.json` is een tweede realm `digid-sim` in dezelfde Keycloak. Die gedraagt zich als
DigiD via Signicat: een OIDC-broker die `acr`, `nin` en `nin_type` levert. Testgebruikers en wachtwoorden staan in de
[README van `docker-compose/`](../docker-compose/README.md#inloggen-met-digid-lokale-simulator).

- `scripts/lib/digid-sim.mjs` voegt per tenantrealm een OIDC-client `digid-<realm>` toe. De koppeling `digid` van dat realm
  gebruikt het gedeelde clientgeheim `KEYCLOAK_DIGID_CLIENT_SECRET`, dat `mise run dev:setup` willekeurig maakt.
- De generator weigert elk omgevingstype behalve `ontwikkeling`.
- `integratietest/realms/idp-sim-realm.json` is de testvariant met vaste poorten (zie hieronder).

Echte DigiD-preproductie en -productie zijn lokaal niet bereikbaar. Wat Signicat bij een echte login levert (`acr`, `nin` in
het ID-token of userinfo, het gedrag van de sessie bij logout) is nog niet vastgesteld (ADR 0035, #1285).

## Mise-taken

Alles via mise, vanuit de repo-root (`mise tasks` toont ze):

```shell
mise run keycloak:image              # haal het standaard Keycloak-image op (vaste versie en digest; vereist Docker)
mise run keycloak:realm-baseline     # toets de realm-invarianten op de realms uit het template en de demo-tenants
mise run keycloak:integration-test   # het image tegen een echte Keycloak met gesimuleerde DigiD (OIDC) en wallet (vereist Docker)
mise run keycloak:bff-login-test     # echte BFF-login: backend (bootRun) tegen Keycloak uit de dev-compose, gedreven door een Node-browser (vereist Docker)
mise run keycloak:workflows          # zet de bsn-opruimworkflow in het realm van elke tenant van een draaiende Keycloak
mise run sbom:keycloak-image         # CycloneDX-SBOM van het image
mise run security:keycloak-vuln-scan # grype op de SBOM (faalt op high/critical met een beschikbare fix)
```

De integratietest en de BFF-login-test draaien niet in `mise run test` (Docker). De integratietest gebruikt vaste hostpoorten
(18080 Keycloak, 18081 BFF-callback): de realms noemen die poorten in hun URL's, dus draai er één per machine. De BFF-login-test
vraagt de poorten 8080, 8082 en 6379 vrij.

## CI

De job `keycloak` in `.github/workflows/ci.yml` draait bij een wijziging onder `keycloak/`, `mise-tasks/keycloak/`,
`scripts/keycloak-image-ref*` of de compose-stack (dus ook bij elke bump van het image). Hij draait `keycloak:realm-baseline`,
`keycloak:integration-test` en `security:keycloak-vuln-scan`, en bewaart de SBOM als artifact `keycloak-image-sbom`.
De smoke-stack (`keycloak-stack`) draait het upstream-image met de images van de PR. Er is geen build-, ondertekenings- of
publicatiestap voor Keycloak: het image wordt niet door NL Portal gebouwd.

## Renovate

Renovate leest versie en digest uit de `image`-regel van `docker-compose/compose.yaml` (regex-manager, datasource `docker`).
Minor-, patch- en digestupdates komen in de groep `keycloak`, buiten de wekelijkse bundel; een major krijgt een eigen PR
(`.github/renovate.json`). Die PR draait de CI-job `keycloak`.

## Bij een bump

1. Lees de release notes. Het realm leunt op de ingebouwde mappers, en ook een patch kan hun gedrag wijzigen.
2. Draai `mise run keycloak:integration-test`, `keycloak:realm-baseline` en `keycloak:bff-login-test`, en
   `security:keycloak-vuln-scan`. De CI-job doet de eerste drie en de scan ook.
3. Controleer de uitzonderingen in `keycloak/.grype.yaml`. De bevindingen voor `sqlite-libs` en `glibc` vervallen op
   **2026-12-31**; guava op 2027-01-31. Na de vervaldatum faalt de job tot de uitzondering is herzien. Herzie bij elke bump.
4. Rol de nieuwe versie eerst uit op de ontwikkelomgeving en doorloop een login per inlogmiddel voordat het naar een hogere
   omgeving gaat.

Breekt een Keycloak-release het realm-contract, dan weigert de BFF de logins tot er een fix is. Het niveau wordt nooit
overgeslagen. Er is geen eigen provider-jar als vangnet; ADR 0034 laat die optie open als functionaliteit later niet met
inrichting te dekken is.

## Map `proef/`

`keycloak/proef/` bevat de proef van #527 (de eigen provider in een eigen image). Dat image bestaat niet meer, en de proef
wordt niet door mise of CI aangeroepen. De map staat nog in de repository; opruimen is een aparte taak.

## Nog niet bewezen

- Het gedrag van de echte Signicat: welke `acr` en `nin` zij levert, en of de claims in het ID-token of in de userinfo staan (#1285). De realm-template normaliseert de `acr` niet zelf; de mapping per echte waarde ontbreekt en blokkeert de livegang.
- Een Signicat-specifiek realm-fragment en de BSN-kwalificatie (`nin_type`) tegen echt verkeer (#550). Dit blokkeert de livegang.
- Echte DigiD en een echte wallet zijn niet getest. De simulator en de eigen IdP van de integratietest zijn dat niet.
