# Feature flags: referentie

Hier staat welke schakelaars NL Portal kent, wat ze doen en waar je ze instelt: de lijst van flags en toggles vind je alleen hier. Hoe je een flagbestand aanwijst, de evaluatiecontext en targeting staan in de [deployment guide](./deployment-guide.md#feature-flags); de keuze achter flags staat in [ADR 0014](../development/adr/0014-feature-flags-via-openfeature.md).

Alle frontend-schakelaars zijn feature flags (flagd-bestand, zie [ADR 0014](../development/adr/0014-feature-flags-via-openfeature.md)). Ze komen samen in het antwoord van `GET /api/public/frontend` onder `toggles`. De eigenschappen `nl-portal.frontend.toggles.*` bestaan niet meer; een omgevingsvariabele voor een toggle werkt dus niet meer. Wijzigingen landen via een rolling update (pods herstarten).

## Feature flags

Evaluatie gebeurt per request met de [evaluatiecontext](./deployment-guide.md#feature-flags) (tenant, omgeving, gebruikerstype). Een flag die in je bestand ontbreekt, valt terug op de standaard in de code (uit).

| Flag | Type | Standaard | Effect |
|---|---|---|---|
| `ops.frontend.message-count` | ops | uit | Toont het aantal ongelezen berichten in de frontend. De frontend haalt het aantal dan periodiek op (`properties.messageCountPollingInterval`, standaard 30000 ms). Via `toggles.messageCountEnabled`. |
| `ops.frontend.cases-partial-search` | ops | uit | Zoeken op zaaknummer vindt ook gedeeltelijke overeenkomsten (`identificatieContains`) in plaats van alleen een exacte. Via `toggles.casesPartialSearchEnabled`. |
| `ops.frontend.open-product` | ops | uit | Haalt Open Product-thema's en producten op en toont ze op het overzicht. Via `toggles.openProductEnabled`. |
| `ops.frontend.cases-result-explanation` | ops | uit | Toont de toelichting op het resultaat van een zaak op de zaakpagina. Via `toggles.casesResultExplanationEnabled`. |
| `ops.frontend.my-inhabitant-count` | ops | uit | Toont het aantal inwoners op het adres op de accountpagina. Via `toggles.myInhabitantCountEnabled`. |
| `ops.frontend.cases-contact-moments` | ops | uit | Haalt de contactmomenten bij een zaak op en toont ze op de zaakpagina. Via `toggles.casesContactMomentsEnabled`. |
| `ops.frontend.overview-intro` | ops | uit | Toont de begroeting met de naam van de gebruiker (en de volmachtgever) bovenaan het overzicht. Via `toggles.overviewIntroEnabled`. |
| `ops.frontend.overview-maintenance-alert` | ops | uit | Toont de onderhoudsmelding op het overzicht; titel en tekst komen uit `properties.overviewMaintenanceAlert{Title,Text}{Nl,En}`. Via `toggles.overviewMaintenanceAlertEnabled`. |
| `ops.frontend.custom-toggles` | ops (object) | leeg | Vrije eigen toggles: een object met booleans, bijvoorbeeld `{ "betaBanner": true }`. De frontend ontvangt het als JSON-tekst in `toggles.custom`. Waarden die geen boolean zijn worden genegeerd. Staat niet in de meegeleverde bestanden; voeg hem toe aan je eigen bestand als je custom toggles nodig hebt. |

## Module-flags

Een backendmodule staat per tenant aan of uit met een permission-flag `permission.<module>.enabled`. Eén centrale gate beslist per
request, op de tenant van het request (de OIN in de evaluatiecontext). Een module is **bruikbaar** als de flag voor die tenant aan
staat **en** het tenantbestand de configuratie van de module bevat (koppelingen en `modules.<naam>`); een flag zonder configuratie
betekent uit, configuratie zonder flag is toegestaan (dark uitrollen). De flag is fail-closed: een flag die ontbreekt of niet te
evalueren is, en een request zonder tenant, weigeren. Is een module niet bruikbaar, dan geeft een GraphQL-query een fout
`Module '<module>' is niet beschikbaar` (`extensions.code` is `MODULE_NOT_AVAILABLE`) en een REST-resource HTTP 503; de velden blijven in het
GraphQL-schema staan. Een endpoint dat niet bij de gate is geregistreerd weigert (deny by default). De `modules`-lijst van
`GET /api/public/frontend` is per tenant en toont alleen de bruikbare modules. De `ops.*`-flags blijven voor noodremmen. Hoe je een module
hierop overzet staat in [het patroon](../development/workflows/module-gate-patroon.md).

Zet de flag voor een tenant aan met targeting op de OIN (zie de [deployment guide](./deployment-guide.md#feature-flags)):

```json
"permission.berichten.enabled": {
  "state": "ENABLED",
  "variants": { "on": true, "off": false },
  "defaultVariant": "off",
  "targeting": { "if": [{ "in": [{ "var": "tenant" }, ["00000099000000000001"]] }, "on", "off"] }
}
```

| Flag | Type | Standaard | Effect |
|---|---|---|---|
| `permission.berichten.enabled` | permission | uit | Zet de module berichten aan voor een tenant: de GraphQL-queries `getBericht`, `getBerichten` en `getUnopenedBerichtenCount` en de download `GET /api/berichten/{berichtId}/document/{documentId}/content`. Bruikbaar als ook `permission.documentenapis.enabled` aan staat (zie de afhankelijkheden hieronder) en de tenant `koppelingen.objectenapi` en `modules.berichten` heeft. Daarnaast heeft hij nog `nl-portal.config.documentenapis.enabled` nodig (blijft een opstartinstelling tot #162). De eigenschap `nl-portal.config.berichten.enabled` bestaat niet meer. |
| `permission.haalcentraal-brp.enabled` | permission | uit | Zet de BRP-module aan voor een tenant: de GraphQL-query `getPersoonV2` (met het aantal bewoners). Bruikbaar als de tenant `koppelingen.brp` en `modules.brp` heeft. Daarnaast heeft hij nog `nl-portal.config.haalcentraal-brp.enabled` nodig (blijft een opstartinstelling tot #162). De modulenaam voor de frontend is `haalcentraal-brp`. |
| `permission.taak.enabled` | permission | uit | Zet de taakmodule aan voor een tenant: de GraphQL-queries en -mutaties voor taken en formulieren en de upload `POST /api/taak/{taakId}/document/content`. Bruikbaar als de tenant `koppelingen.objectenapi` en `modules.taak` heeft. Daarnaast heeft hij nog `nl-portal.config.taak.enabled` en `objectenapi.enabled` nodig (opstartinstellingen tot #162). |
| `permission.kvk.enabled` | permission | uit | Zet de KvK-module aan voor een tenant: de GraphQL-query `getBedrijf`. Bruikbaar als de tenant `koppelingen.kvk` heeft (KvK heeft geen `modules.kvk`). Daarnaast heeft hij nog `nl-portal.config.kvk.enabled` nodig (blijft een opstartinstelling tot #162). |
| `permission.zaken.enabled` | permission | uit | Zet de zakenmodule aan voor een tenant: de GraphQL-queries `getZaken` en `getZaak` (met statussen, rollen, besluiten en documenten) en de download `GET /api/zakenapi/zaakdocument/{zaakDocumentId}/content`. Bruikbaar als ook `permission.documentenapis.enabled` aan staat (zie de afhankelijkheden hieronder) en de tenant `koppelingen.zakenapi`, `koppelingen.catalogiapi`, `koppelingen.objectenapi` en `modules.zakenapi` heeft. Daarnaast heeft hij nog `nl-portal.config.zakenapi.enabled` (met `catalogiapi.enabled` en `objectenapi.enabled`) nodig (opstartinstellingen tot #162). De modulenaam voor de frontend is `zaken`. |
| `permission.besluiten.enabled` | permission | uit | Zet de besluitenmodule aan voor een tenant: het veld `Zaak.besluiten` (met audittrail, documenten en besluittype). Besluiten heeft geen eigen root-velden; de gate beslist op dat veld (`@ModuleVeld`), zonder de flag geeft het veld `MODULE_NOT_AVAILABLE` en blijft de rest van de zaak beschikbaar. Bruikbaar als ook `permission.documentenapis.enabled` aan staat. Besluiten heeft per tenant alleen een koppeling (`koppelingen.besluitenapi`, geen `modules.besluiten`): "bruikbaar" is de flag plus die koppeling plus de vereiste modules. Een tenant zonder die koppeling krijgt `MODULE_NOT_AVAILABLE` op het veld. Daarnaast heeft hij nog `nl-portal.config.besluitenapi.enabled` (met `documentenapis.enabled` en `zakenapi.enabled`) nodig (opstartinstellingen tot #162); staat die aan en heeft geen enkele tenant de koppeling, dan weigert het opstarten. Geen frontend-sleutel: de module staat niet in de `modules-whitelist`. |
| `permission.openklant.enabled` | permission | uit | Zet de openklantmodule aan voor een tenant: de GraphQL-queries `getUserKlantContacten` en `getUserDigitaleAdressen` en de mutaties voor digitale adressen. Openklant vereist geen andere module. Per tenant heeft hij een koppeling (`koppelingen.openklant`, auth-type `api-key` met header `Authorization` en geheim `Token <token>`) en een eigen configuratie (`modules.openklant`, met de optionele `digitaleAdressenReferentie` en `klantContactCodeRegister`): "bruikbaar" is de flag plus die koppeling plus die configuratie. Een tenant zonder een van beide krijgt `MODULE_NOT_AVAILABLE`. Daarnaast heeft hij nog `nl-portal.config.openklant2.enabled` nodig (opstartinstelling tot #162); staat die aan en heeft geen enkele tenant de configuratie of de koppeling, dan weigert het opstarten. |
| `permission.openproduct.enabled` | permission | uit | Zet de openproductmodule aan voor een tenant: de GraphQL-queries en -mutaties voor thema's, producttypes, producten, acties, bestanden, contacten, links, locaties, organisaties en prijzen. Bruikbaar als ook `permission.taak.enabled` en `permission.documentenapis.enabled` aan staan (zie de afhankelijkheden hieronder) en de tenant `koppelingen.zakenapi` heeft. Per tenant heeft hij twee koppelingen (`koppelingen.openproduct` voor de Producten API en `koppelingen.openproduct-producttypen` voor de Producttypen API, beide auth-type `api-key` met header `Authorization` en geheim `Token <token>`) en een eigen configuratie (`modules.openproduct`, met de optionele `prefillObjectTypeUrl`): "bruikbaar" is de flag plus de vereiste modules plus die koppelingen plus die configuratie. De DMN-engine voor de beslissingen van productacties is de optionele koppeling `openproduct-dmn` (auth-type `zgw-jwt`, of `api-key` met een `Basic`-waarde); de URL van een actie moet onder de basis-URL van die koppeling vallen. Een tenant zonder een van de verplichte koppelingen of zonder configuratie krijgt `MODULE_NOT_AVAILABLE`. Daarnaast heeft hij nog `nl-portal.config.openproduct.enabled` (met `objectenapi`, `taak`, `zakenapi` en `documentenapis`) nodig (opstartinstellingen tot #162); staat die aan en heeft geen enkele tenant de configuratie of de koppelingen, dan weigert het opstarten. |
| `permission.payment-direct.enabled` | permission | uit | Zet de payment-direct-module aan voor een tenant: de GraphQL-query `getDirectPaymentStatus`, de mutatie `doDirectPayment` en de postsale-webhook `POST /api/public/payment/direct/postsale` die de bank aanroept (de gate beslist per tenant, die volgt uit de host; bij een uitgeschakelde module antwoordt de webhook 503). Bruikbaar als de tenant `modules.payment-direct` heeft; elk profiel verwijst naar een koppeling onder `koppelingen`, wat de tenantvalidatie bewaakt. De webhook heeft daarnaast `koppelingen.objectenapi` en `nl-portal.config.objectenapi.enabled` nodig. De eigenschap `nl-portal.config.payment.direct.enabled` bestaat niet meer. |
| `permission.documentenapis.enabled` | permission | uit | Afhankelijkheidsvlag van de documenten API. Modules die documenten serveren (nu berichten) vereisen hem; de tenant moet `modules.documenten-api` hebben. De module zelf wordt er nog niet door aan- of uitgezet; dat gebeurt nog met `nl-portal.config.documentenapis.enabled`. |

Alle backendmodules staan op de gate. De oude opstartinstelling
`nl-portal.config.<module>.enabled` bepaalt nog of de beans van een module er zijn, tot #162 haar verwijdert.

### Modulematrix en overzicht

Op de beheerpoort toont `/actuator/modulestatus` per module op de gate de **modulematrix** over alle tenants: `geconfigureerd` (het
tenantbestand heeft de configuratie), `flag` (de permission-flag staat aan) en `bruikbaar` (allebei). Een tenant waar `flag` aan staat en
`geconfigureerd` uit, is een flag zonder configuratie: de module staat uit en de beheerder moet de configuratie aanvullen of de flag uitzetten.
Bij het opstarten logt de backend een waarschuwing voor elke combinatie van tenant en module waar de flag aan staat zonder configuratie. Een CI-overzicht uit tenantmap en flagbestand volgt apart.

### Afhankelijkheden tussen modules

Een module-flag declareert de flags die hij vereist. Een module is alleen bereikbaar als zijn eigen flag en alle vereiste flags (ook die van vereiste modules) aan staan. Een combinatie waarin een vereiste flag uit staat, of ontbreekt, is niet ongeldig voor de applicatie maar fail-closed: de module geeft "niet beschikbaar", ook als zijn eigen flag aan staat. De applicatie start gewoon door.

| Module | Vereist |
|---|---|
| `berichten` | `documentenapis` |
| `documentenapis` | (geen) |
| `haalcentraal-brp` | (geen) |
| `taak` | (geen) |
| `kvk` | (geen) |
| `zaken` | `documentenapis` |
| `payment-direct` | (geen) |
| `besluiten` | `documentenapis` |
| `openklant` | (geen) |
| `openproduct` | `taak`, `documentenapis` |

De graaf staat in de code bij de module-flag (`BERICHTEN_MODULE`, `DOCUMENTENAPIS_MODULE`, `BRP_MODULE`, `TAAK_MODULE`, `ZAKEN_MODULE`, `KVK_MODULE`, `BESLUITEN_MODULE`, `OPENKLANT_MODULE`, `OPENPRODUCT_MODULE`); voeg bij een nieuwe module een regel toe aan deze tabel. Staat een vereiste module uit of mist de tenant zijn configuratie, dan is ook de module zelf niet bruikbaar.

Het meegeleverde bestand (`backend/core/src/main/resources/feature-flags/default.flagd.json`) zet alle toggles en modules uit (ook de afhankelijkheidsvlag `permission.documentenapis.enabled`). Het compose-bestand `docker-compose/imports/flags/nl-portal.flagd.json` zet ze voor de lokale stack aan (en ook `permission.berichten.enabled` en `permission.documentenapis.enabled`), behalve `open-product` en `cases-result-explanation`. De permission-flags staan er per tenant aan, met targeting op het OIN: De Bosrand (`00000099000000000001`) krijgt de modules van de demo en Het Wijde Veld (`00000099000000000002`) alleen `permission.haalcentraal-brp.enabled`; een ander OIN krijgt geen enkele module.
