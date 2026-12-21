---
description: Naslag van de feature flags van NL Portal, met type, standaardwaarde, eigenaar en beschrijving, plus de module-flags en het frontend-antwoord.
---

# Feature flags: referentie

Hier staat welke schakelaars NL Portal kent, wat ze doen en waar je ze instelt: de lijst van flags en toggles vind je alleen hier. Hoe je een flagbestand aanwijst, de evaluatiecontext en targeting staan in de [deployment guide](./deployment-guide.md#feature-flags); de keuze achter flags staat in [ADR 0014](../development/adr/0014-feature-flags-via-openfeature.md).

Alle frontend-schakelaars zijn feature flags (flagd-bestand, zie [ADR 0014](../development/adr/0014-feature-flags-via-openfeature.md)). Ze komen samen in het antwoord van `GET /api/public/frontend` onder `toggles`. De eigenschappen `nl-portal.frontend.toggles.*` bestaan niet meer; een omgevingsvariabele voor een toggle werkt dus niet meer. Wijzigingen landen via een rolling update (pods herstarten).

## Feature flags

Evaluatie gebeurt per request met de [evaluatiecontext](./deployment-guide.md#feature-flags) (tenant, omgeving, gebruikerstype). Een flag die in je bestand ontbreekt, valt terug op de standaard in de code (uit).

### Flagtabel

Alle flags die NL Portal kent, met type, standaardwaarde, eigenaar en (voor release- en experiment-flags) vervaldatum. Het blok is gegenereerd uit de `metadata` in het meegeleverde flagbestand; zie [Metadata per flag](#metadata-per-flag).

<!-- flags:start (gegenereerd uit default.flagd.json via `mise run docs:flags`; wijzig het flagbestand, niet dit blok) -->
| Flag | Type | Standaard | Eigenaar | Vervalt | Beschrijving |
|---|---|---|---|---|---|
| `ops.afval.zoeken-op-verblijfsobject` | ops | uit | platformteam | nooit | Kiest of de afvalbevraging op de adresvelden of op het verblijfsobject-id zoekt. |
| `ops.frontend.cases-contact-moments` | ops | uit | platformteam | nooit | Haalt de contactmomenten bij een zaak op en toont ze op de zaakpagina. |
| `ops.frontend.cases-partial-search` | ops | uit | platformteam | nooit | Zoeken op zaaknummer vindt ook gedeeltelijke overeenkomsten. |
| `ops.frontend.cases-result-explanation` | ops | uit | platformteam | nooit | Toont de toelichting op het resultaat van een zaak op de zaakpagina. |
| `ops.frontend.message-count` | ops | uit | platformteam | nooit | Toont het aantal ongelezen berichten in de frontend. |
| `ops.frontend.my-inhabitant-count` | ops | uit | platformteam | nooit | Toont het aantal inwoners op het adres op de accountpagina. |
| `ops.frontend.open-product` | ops | uit | platformteam | nooit | Haalt Open Product-thema's en producten op en toont ze op het overzicht. |
| `ops.frontend.overview-intro` | ops | uit | platformteam | nooit | Toont de begroeting met de naam van de gebruiker bovenaan het overzicht. |
| `ops.frontend.overview-maintenance-alert` | ops | uit | platformteam | nooit | Toont de onderhoudsmelding op het overzicht. |
| `permission.afval.enabled` | permission | uit | platformteam | nooit | Zet de afvalmodule aan voor een tenant (afvalverbruik en belastingjaren); vereist de BRP-module. |
| `permission.berichten.enabled` | permission | uit | platformteam | nooit | Zet de module berichten aan voor een tenant (berichten ophalen, ongelezen teller en documentdownload). |
| `permission.besluiten.enabled` | permission | uit | platformteam | nooit | Zet de besluitenmodule aan voor een tenant (besluiten bij een zaak). |
| `permission.documentenapis.enabled` | permission | uit | platformteam | nooit | Afhankelijkheidsvlag van de documenten API; modules die documenten serveren vereisen hem. |
| `permission.haalcentraal-brp.enabled` | permission | uit | platformteam | nooit | Zet de BRP-module aan voor een tenant (persoonsgegevens en het aantal bewoners). |
| `permission.kvk.enabled` | permission | uit | platformteam | nooit | Zet de KvK-module aan voor een tenant (bedrijfsgegevens uit het handelsregister). |
| `permission.openklant.enabled` | permission | uit | platformteam | nooit | Zet de openklantmodule aan voor een tenant (klantcontacten en digitale adressen). |
| `permission.openproduct.enabled` | permission | uit | platformteam | nooit | Zet de openproductmodule aan voor een tenant (thema's, producten, acties en bestanden). |
| `permission.payment-direct.enabled` | permission | uit | platformteam | nooit | Zet de betaalmodule (Worldline Direct) aan voor een tenant; niet voor productie. |
| `permission.taak.enabled` | permission | uit | platformteam | nooit | Zet de taakmodule aan voor een tenant (taken, formulieren en documentupload bij een taak). |
| `permission.zaken.enabled` | permission | uit | platformteam | nooit | Zet de zakenmodule aan voor een tenant (zaken met statussen, rollen, besluiten en documenten). |
<!-- flags:einde -->

### Metadata per flag

Elke flag in een flagbestand van de repo heeft `metadata` met `owner` (team of rol), `type` (`permission`, `ops`, `release` of `experiment`) en `description`. Een release- of experiment-flag heeft ook `expires` (`JJJJ-MM-DD`); permission- en ops-flags mogen blijven. `mise run flags:check` (en CI) weigert een flag zonder die velden, een release- of experiment-flag zonder `expires`, een verlopen `expires`, een flag in de code die niet in het meegeleverde bestand staat en andersom. De flagd-provider negeert `metadata` bij het evalueren. Zie [ADR 0020](../development/adr/0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md).

Een `ops.frontend.<naam>`-flag verschijnt in het antwoord van `GET /api/public/frontend` als `toggles.<naam>Enabled` in camelCase (`ops.frontend.message-count` wordt `toggles.messageCountEnabled`). Per toggle: `ops.frontend.message-count` laat de frontend het aantal periodiek ophalen (`properties.messageCountPollingInterval`, standaard 30000 ms), `ops.frontend.cases-partial-search` zoekt op `identificatieContains` en `ops.frontend.overview-maintenance-alert` neemt titel en tekst uit `properties.overviewMaintenanceAlert{Title,Text}{Nl,En}`. Voor `ops.afval.zoeken-op-verblijfsobject` zie [Afval (Diftar)](../architectuur/integraties/afval.md#featuretoggles-en-configuratie). Flags zijn alleen aan of uit. De vrije custom-toggles (`ops.frontend.custom-toggles`, `toggles.custom`) en de vrije eigenschap `properties.custom` bestaan niet meer; staat `nl-portal.frontend.properties.custom` (ook als omgevingsvariabele) nog in de configuratie, of `ops.frontend.custom-toggles` nog in het flagbestand, dan weigert de backend op te starten met een melding die de oude sleutel noemt. `GET /api/public/frontend` levert de velden niet meer. Verwijder de oude instellingen. De controle op het flagbestand kijkt naar de sleutels onder `flags` en draait alleen bij het opstarten: een flag die later via hot-reload (flagd leest het bestand elke 5 seconden opnieuw in) wordt toegevoegd, wordt stil genegeerd. Een flagbestand dat geen geldige JSON of geen geldige UTF-8 is, weigert het opstarten met een duidelijke melding.

## Het antwoord van de frontend-configuratie

Het antwoord is per tenant (de tenant volgt uit de host) en bevat alleen de uitkomst: geen flagdefinitie, evaluatiecontext of foutdetails.

```json
{
  "modules": {
    "openklant": { "enabled": true, "status": "up" },
    "openproduct": { "enabled": false, "status": "unknown" }
  },
  "toggles": { "casesContactMomentsEnabled": true }
}
```

| Veld | Betekenis |
|---|---|
| `modules.<naam>.enabled` | De module is bruikbaar voor de tenant: flag aan **en** configuratie aanwezig. Dit veld bestond al en blijft werken voor andere frontends. |
| `modules.<naam>.status` | `up`: de module staat aan en werkt. `degraded`: hij staat aan maar is verstoord. `unknown`: hij staat uit of de gezondheid is niet te beoordelen. Een toevoeging; lees een onbekende waarde als `unknown`. De status komt uit de actieve gezondheidscontrole en de laatste echte aanroepen (zie het [runbook](./runbook-modulegezondheid.md)); zonder enige meting is een module die aan staat `up`. |

**ETag.** Het antwoord heeft een sterke `ETag` over de inhoud van die tenant en `Cache-Control: no-cache`. Een volgend verzoek met `If-None-Match` krijgt HTTP 304 zonder body zolang niets veranderd is; een wijziging van een flag, een module of een status geeft een andere `ETag`. Zo is opnieuw ophalen (bijvoorbeeld bij terugkeer naar het tabblad) goedkoop.

**Module-gebonden toggles (overgang).** `toggles.casesContactMomentsEnabled`, `toggles.openProductEnabled` en `toggles.messageCountEnabled` blijven bestaan, maar staan alleen aan als hun ops-flag aan staat **en** de module die ze bedienen bruikbaar is (`openklant`, `openproduct`, `berichten`). Staat zo'n module niet op de gate, dan beslist de ops-flag alleen. De ops-flag blijft de noodrem. Deze drie toggles vervallen later ten gunste van `modules`; de meegeleverde frontend toont onderdelen al op basis van `modules`. Volg voor het moment van vervallen [ADR 0012](../development/adr/0012-breaking-changes-tot-eerste-productie-release.md) en de release-notes.

## Module-flags

Een backendmodule staat per tenant aan of uit met een permission-flag `permission.<module>.enabled`. Eén centrale gate beslist per
request, op de tenant van het request (de OIN in de evaluatiecontext). Een module is **bruikbaar** als de flag voor die tenant aan
staat **en** het tenantbestand de configuratie van de module bevat (koppelingen en `modules.<naam>`); een flag zonder configuratie
betekent uit, configuratie zonder flag is toegestaan (dark uitrollen). De flag is fail-closed: een flag die ontbreekt of niet te
evalueren is, en een request zonder tenant, weigeren. Is een module niet bruikbaar, dan geeft een GraphQL-query een fout
`Module '<module>' is niet beschikbaar` (`extensions.code` is `MODULE_NOT_AVAILABLE`) en een REST-resource HTTP 503; de velden blijven in het
GraphQL-schema staan. Een endpoint dat niet bij de gate is geregistreerd weigert (deny by default). De `modules`-lijst van
`GET /api/public/frontend` is per tenant en toont elke module op de gate met `enabled` en `status` (zie [het antwoord van de frontend-configuratie](#het-antwoord-van-de-frontend-configuratie)). De `ops.*`-flags blijven voor noodremmen. Hoe je een module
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

De flags en hun beschrijving staan in [de flagtabel](#flagtabel). Per module:

- `permission.berichten.enabled`: Zet de module berichten aan voor een tenant: de GraphQL-queries `getBericht`, `getBerichten` en `getUnopenedBerichtenCount` en de download `GET /api/berichten/{berichtId}/document/{documentId}/content`. Bruikbaar als ook `permission.documentenapis.enabled` aan staat (zie de afhankelijkheden hieronder) en de tenant `koppelingen.objectenapi` en `modules.berichten` heeft. 
- `permission.haalcentraal-brp.enabled`: Zet de BRP-module aan voor een tenant: de GraphQL-query `getPersoonV2` (met het aantal bewoners). Bruikbaar als de tenant `koppelingen.brp` en `modules.brp` heeft.  De modulenaam voor de frontend is `haalcentraal-brp`.
- `permission.taak.enabled`: Zet de taakmodule aan voor een tenant: de GraphQL-queries en -mutaties voor taken en formulieren en de upload `POST /api/taak/{taakId}/document/content`. Bruikbaar als de tenant `koppelingen.objectenapi` en `modules.taak` heeft.
- `permission.kvk.enabled`: Zet de KvK-module aan voor een tenant: de GraphQL-query `getBedrijf`. Bruikbaar als de tenant `koppelingen.kvk` heeft (KvK heeft geen `modules.kvk`).
- `permission.afval.enabled`: Zet de afvalmodule aan voor een tenant: de module biedt de queries `afvalVerbruik`, `afvalBelastingjaren` en `afvalContactUrl`. Bruikbaar als de tenant `koppelingen.afval` heeft (`modules.afval` is optioneel en bevat alleen `contactUrl`) en vereist `permission.haalcentraal-brp.enabled` (harde afhankelijkheid: het woonadres komt uit de BRP). Alleen voor burgers; zie [Afval (Diftar)](../architectuur/integraties/afval.md#machtiging). De oude instellingen onder `nl-portal.config.afval` bestaan niet en weigeren het opstarten.
- `permission.zaken.enabled`: Zet de zakenmodule aan voor een tenant: de GraphQL-queries `getZaken` en `getZaak` (met statussen, rollen, besluiten en documenten) en de download `GET /api/zakenapi/zaakdocument/{zaakDocumentId}/content` (de zaak uit de hoofdbron) of `GET /api/zakenapi/zaakdocument/{bron}/{zaakDocumentId}/content` (de zaak uit een zaakbron, met de sleutel van die bron). Bruikbaar als ook `permission.documentenapis.enabled` aan staat (zie de afhankelijkheden hieronder) en de tenant `koppelingen.zakenapi`, `koppelingen.catalogiapi`, `koppelingen.objectenapi` en `modules.zaken` (met minstens één zaakbron onder `bronnen`, zie [Zaken in het tenantbestand](tenantbestand-flag-en-secret-store.md#zaken-zaken)) heeft. De modulenaam voor de frontend is `zaken`.
- `permission.besluiten.enabled`: Zet de besluitenmodule aan voor een tenant: het veld `Zaak.besluiten` (met audittrail, documenten en besluittype). Besluiten heeft geen eigen root-velden; de gate beslist op dat veld (`@ModuleVeld`), zonder de flag geeft het veld `MODULE_NOT_AVAILABLE` en blijft de rest van de zaak beschikbaar. Bruikbaar als ook `permission.documentenapis.enabled` aan staat. Besluiten heeft per tenant alleen een koppeling (`koppelingen.besluitenapi`, geen `modules.besluiten`): "bruikbaar" is de flag plus die koppeling plus de vereiste modules. Een tenant zonder die koppeling krijgt `MODULE_NOT_AVAILABLE` op het veld.
- `permission.openklant.enabled`: Zet de openklantmodule aan voor een tenant: de GraphQL-queries `getUserKlantContacten` en `getUserDigitaleAdressen` en de mutaties voor digitale adressen. Openklant vereist geen andere module. Per tenant heeft hij een koppeling (`koppelingen.openklant`, auth-type `api-key` met header `Authorization` en geheim `Token <token>`) en een eigen configuratie (`modules.openklant`, met de optionele `digitaleAdressenReferentie` en `klantContactCodeRegister`): "bruikbaar" is de flag plus die koppeling plus die configuratie. Een tenant zonder een van beide krijgt `MODULE_NOT_AVAILABLE`.
- `permission.openproduct.enabled`: Zet de openproductmodule aan voor een tenant: de GraphQL-queries en -mutaties voor thema's, producttypes, producten, acties, bestanden, contacten, links, locaties, organisaties en prijzen. Bruikbaar als ook `permission.taak.enabled` en `permission.documentenapis.enabled` aan staan (zie de afhankelijkheden hieronder) en de tenant `modules.zaken` heeft (OpenProduct leest via de hoofdbron; de koppeling `koppelingen.zakenapi` hoort bij die bron). Per tenant heeft hij twee koppelingen (`koppelingen.openproduct` voor de Producten API en `koppelingen.openproduct-producttypen` voor de Producttypen API, beide auth-type `api-key` met header `Authorization` en geheim `Token <token>`) en een eigen configuratie (`modules.openproduct`, met de verplichte `formulierHosts` en de optionele `prefillObjectTypeUrl`): "bruikbaar" is de flag plus de vereiste modules plus die koppelingen plus die configuratie. De DMN-engine voor de beslissingen van productacties is de optionele koppeling `openproduct-dmn` (auth-type `zgw-jwt`, of `api-key` met een `Basic`-waarde); de URL van een actie moet onder de basis-URL van die koppeling vallen. De `formulierHosts` zijn de hosts van de Open Formulieren van de gemeente (hostnamen in kleine letters, optioneel met `:poort`, zonder schema, pad of jokerteken; minstens een, anders weigert het opstarten): `getOpenProductActiePrefill` geeft een `formulierUrl` alleen terug als die `https` is, geen gebruikersinformatie bevat en een host uit die lijst heeft, anders `KOPPELING_FOUT` en wordt er geen prefill-object aangemaakt. Een tenant zonder een van de verplichte koppelingen of zonder configuratie krijgt `MODULE_NOT_AVAILABLE`.
- `permission.payment-direct.enabled`: Zet de payment-direct-module aan voor een tenant: de GraphQL-query `getDirectPaymentStatus`, de mutatie `doDirectPayment` en de postsale-webhook `POST /api/public/payment/direct/postsale` die de bank aanroept (de gate beslist per tenant, die volgt uit de host; bij een uitgeschakelde module antwoordt de webhook 503). Bruikbaar als de tenant `modules.payment-direct` heeft; elk profiel verwijst naar een koppeling onder `koppelingen`, wat de tenantvalidatie bewaakt. De webhook heeft daarnaast `koppelingen.objectenapi` nodig. **Niet voor productie:** betalen gaat voorlopig niet mee naar productie; laat de vlag daar uit. Staat de module uit, dan toont de frontend geen betaalknop bij een betaaltaak maar een neutrale melding.
- `permission.documentenapis.enabled`: Afhankelijkheidsvlag van de documenten API. Modules die documenten serveren (nu berichten) vereisen hem; de tenant moet `modules.documenten-api` hebben. De module zelf heeft geen eigen schakelaar meer.

Alle backendmodules staan op de gate: de beans van elke module zijn er altijd, en de permission-flag bepaalt of een module bruikbaar is.

### Modulematrix en overzicht

Op de beheerpoort toont `/actuator/modulestatus` per module op de gate de **modulematrix** over alle tenants: `geconfigureerd` (het
tenantbestand heeft de configuratie), `flag` (de permission-flag staat aan) en `bruikbaar` (allebei). Een tenant waar `flag` aan staat en
`geconfigureerd` uit, is een flag zonder configuratie: de module staat uit en de beheerder moet de configuratie aanvullen of de flag uitzetten.
Bij het opstarten logt de backend een waarschuwing voor elke combinatie van tenant en module waar de flag aan staat zonder configuratie. Een CI-overzicht uit tenantmap en flagbestand volgt apart.

### Afhankelijkheden tussen modules

Een module-flag declareert de flags die hij vereist. Een module is alleen bereikbaar als zijn eigen flag en alle vereiste flags (ook die van vereiste modules) aan staan. Een combinatie waarin een vereiste flag uit staat, of ontbreekt, is niet ongeldig voor de applicatie maar fail-closed: de module geeft "niet beschikbaar", ook als zijn eigen flag aan staat. De applicatie start gewoon door.

De volledige lijst staat in de [modulereferentie](./modulereferentie.md): per module de vereiste modules (ook indirect), koppelingen en moduleconfiguratie, gegenereerd uit de `ModuleFlag`-definities in de code. Een nieuwe module hoef je hier dus niet meer in een tabel te zetten. Staat een vereiste module uit of mist de tenant zijn configuratie, dan is ook de module zelf niet bruikbaar.

Het meegeleverde bestand (`backend/core/src/main/resources/feature-flags/default.flagd.json`) zet alle toggles en modules uit (ook de afhankelijkheidsvlag `permission.documentenapis.enabled`). Het compose-bestand `docker-compose/imports/flags/nl-portal.flagd.json` zet ze voor de lokale stack aan (en ook `permission.berichten.enabled` en `permission.documentenapis.enabled`), behalve `open-product`, `cases-result-explanation` en de twee afval-flags. De permission-flags staan er per tenant aan, met targeting op het OIN: De Bosrand (`00000099000000000001`) krijgt de modules van de demo en Het Wijde Veld (`00000099000000000002`) alleen `permission.haalcentraal-brp.enabled`; een ander OIN krijgt geen enkele module.
