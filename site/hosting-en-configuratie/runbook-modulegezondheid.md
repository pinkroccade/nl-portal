---
description: Zoek een foutcode of modulestatus op, lees de meest waarschijnlijke oorzaak en de eerste actie, en zie waar je de melding in de logs terugvindt.
---

# Runbook: van foutcode naar oorzaak en eerste actie

Voor beheerders die een melding van een gemeente of een logregel krijgen. Zoek de code op, lees de meest waarschijnlijke oorzaak en doe de eerste actie. De logmeldingen over koppelingen, modules en interne fouten verwijzen naar deze pagina.

## Waar zie je wat

| Plek | Wat je er ziet | Voor wie |
|---|---|---|
| Foutmelding in de browser | Een vaste code (`MODULE_NOT_AVAILABLE`, `KOPPELING_FOUT`, ...) en bij de meeste een `correlatieId`. Nooit de oorzaak, een URL of een geheim | de inwoner, en de gemeente die doorbelt |
| Logregel | Dezelfde code of oorzaak, het `correlatieId` en het veld `oin`. Zoek op `correlatieId:"<id>"` of `oin:"<oin>"` ([zoeken op OIN en correlatie-ID](./beheer-modulestatus.md#zoeken-op-oin-en-correlatie-id)) | beheerder |
| `GET /actuator/modulestatus` | Per module en tenant: `geconfigureerd`, `flag`, `bruikbaar`, `gezondheid` en `laatsteFout` met tijdstip ([beheerpoort](./beheer-modulestatus.md)) | beheerder |
| `GET /api/public/frontend` | Per module alleen `enabled` en `status` (`up`, `degraded`, `unknown`) | frontend |
| Metrics (`/actuator/metrics`, standaard uit: zie [voor DevOps](#voor-devops-endpoint-inrichten-en-bewaken)) | Per koppeling `nlportal.koppeling.circuitbreaker.state` (0 gesloten, 1 half open, 2 open), failure rate en beschikbare aanroepen. Er is geen metric voor de modulestatus zelf | beheerder |

## Stappen bij een melding

1. Vraag de gemeente om de **OIN** en, als ze die hebben, het **`correlatieId`** uit de foutmelding.
2. Lees op `/actuator/modulestatus` de module en kijk in `tenants[]` naar de rij van die OIN: `geconfigureerd`, `flag` en `gezondheid`.
3. Zoek de code in de tabellen hieronder.
4. Staat de bron niet in de modulestatus maar de fout bleef? Zoek in de log op het `correlatieId`: daar staat de fijne oorzaak.

## Gezondheid in de modulematrix

`gezondheid` per tenant en module combineert de laatste echte aanroep (passief) en de actieve controle (zie [de controle](#de-actieve-controle)).

| Waarde | Betekenis | Eerste actie |
|---|---|---|
| `UP` | Bron antwoordt (laatste controle of echte aanroep geslaagd). `laatsteFout` kan nog een eerdere, herstelde storing tonen | geen |
| `DEGRADED` | Drie opeenvolgende controles mislukten, of de laatste echte aanroep faalde. Zie `laatsteFout.oorzaak` | zie de oorzaakcodes hieronder |
| `NOT_CONFIGURED` | De module staat in de gate, maar het tenantbestand mist de koppeling of moduleconfiguratie | zie `NOT_CONFIGURED` hieronder |
| `DISABLED` | De flag `permission.<module>.enabled` staat uit voor deze tenant (geen storing) | zet de flag aan als de gemeente de module hoort te hebben ([feature flags](./feature-flags.md)) |
| `UNKNOWN` | Aan, maar nog niets gemeten (net gestart: de eerste controle komt een interval na het opstarten; of de module heeft geen koppeling met controle) | wacht een controle-interval of kijk naar de echte aanroepen |

Het `status` van de module zelf (bovenaan) is de samenvatting over alle tenants: `UP` zodra minstens één gemeente de module kan gebruiken. Een storing bij één gemeente staat dus alleen in haar eigen rij.

## Oorzaakcodes (`laatsteFout.oorzaak` en `reden`)

| Code | Betekenis | Meest waarschijnlijke oorzaak | Eerste actie |
|---|---|---|---|
| `UNREACHABLE` | De bron antwoordde niet goed: netwerkfout, time-out of 5xx. Een open circuit breaker of de limiet op gelijktijdige aanroepen geeft deze code alleen bij echte aanroepen, niet bij de actieve controle | De bron (bijvoorbeeld Open Klant, Open Zaak) draait niet of is overbelast; een netwerkregel of de cloud gateway blokkeert; de URL in het tenantbestand klopt niet meer | Open de basis-URL van de koppeling vanaf de pod of via de gateway. Herstart de bron of herstel de route. Is de URL fout, pas het tenantbestand aan en doe een rolling update |
| `TOEGANG_GEWEIGERD` | De bron antwoordde 401 of 403 op de koppeling zelf | Het geheim of de client-id van de koppeling is verlopen, geroteerd of onjuist; de bron heeft de machine-identiteit ingetrokken | Controleer het geheim in de secret store en de rechten bij de bron. De logwaarschuwing noemt de statuscode en het `correlatieId`, nooit het geheim |
| `NOT_CONFIGURED` | De koppeling of moduleconfiguratie staat niet in het tenantbestand | Flag staat aan zonder koppeling in het tenantbestand; typefout in de koppelingsnaam | Voeg de koppeling toe in het tenantbestand ([tenantbestand](./tenantbestand-flag-en-secret-store.md), [modulereferentie](./modulereferentie.md)) en doe een rolling update. Bij het opstarten waarschuwt de log voor elke tenant en module waar de flag aan staat en de configuratie ontbreekt |

## Foutcodes in het antwoord aan de gebruiker

| Code | Waar | Wat de gebruiker ziet | Meest waarschijnlijke oorzaak | Eerste actie |
|---|---|---|---|---|
| `MODULE_NOT_AVAILABLE` | GraphQL-extensie `code` (met `module`); REST: HTTP 503 | De module is niet beschikbaar | De flag staat uit voor deze tenant, of de configuratie ontbreekt (`bruikbaar: false`) | Kijk in de matrix naar `flag` en `geconfigureerd` voor die OIN en zet het ontbrekende goed |
| `ENDPOINT_NIET_GEREGISTREERD` | GraphQL-extensie `code`; REST: HTTP 404 | Het onderdeel bestaat niet | Een endpoint zonder `@ModuleEndpoint`-registratie: een programmeerfout, geen configuratieprobleem (deny by default) | Meld het aan development met de naam uit de foutmelding |
| `KOPPELING_FOUT` | GraphQL-extensie `code` met `correlatieId`; REST: HTTP 502 | "Tijdelijk niet beschikbaar" | De bron faalde, weigerde de toegang of gaf een onbruikbaar antwoord | Zoek het `correlatieId` in de log; kijk in de modulestatus naar `laatsteFout.oorzaak` en ga naar die code hierboven |
| `MODULE_NIET_GECONFIGUREERD` | GraphQL-extensie `code` met `correlatieId`; REST: HTTP 500 | Een interne fout | De module is aangeroepen terwijl een instelling ontbreekt | Zoek het `correlatieId`: de logregel noemt de ontbrekende instelling. Vul het tenantbestand aan |
| `TENANT_ONTBREEKT` | GraphQL-extensie `code`; REST: HTTP 404 | Niet geautoriseerd of onbekend | Het verzoek liep niet via de tenantresolutie: het domein hoort bij geen tenant, of een proxy zet de verkeerde host mee | Controleer het domein van de gemeente in het tenantbestand en de `Forwarded`-headers van de ingress |
| `GEEN_TOEGANG` | GraphQL-extensie `code`; REST: HTTP 403 of 404 | Geen toegang | De ingelogde gebruiker mag het object niet zien, of het bestaat niet (bewust niet te onderscheiden), of de bron gaf een 404 of 403 | Meestal geen storing; vraag de gemeente om het geval als het onverwacht is |
| `UNAUTHENTICATED` | GraphQL-extensie `code` | De sessie is verlopen | Geen of verlopen sessie van de inwoner | Opnieuw inloggen; geen beheeractie |
| `ONBEKENDE_FOUT` | GraphQL-extensie `code` met `correlatieId`; REST: statuscode van de fout | "Er ging iets mis" | Een fout die nergens anders onder valt | Zoek het `correlatieId` in de log: daar staat de volledige fout. Meld bij development als hij blijft terugkomen |
| `VIRUSSCAN_NIET_BESCHIKBAAR` | REST (document uploaden bij een taak): HTTP 503 | "Het bestand kan nu niet worden gecontroleerd; probeer het later opnieuw" | De virusscan is verplicht (taak in productie of acceptatie) maar ClamAV staat uit of antwoordt niet. De upload faalt bewust gesloten: zonder scan gaat er niets door | Controleer ClamAV (`/actuator/health/readiness` toont `clamav`) en `NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_ENABLED` ([deployment-guide](./deployment-guide.md)). Herstel de scanner; de inwoner kan daarna opnieuw uploaden. De log noemt alleen het type van de fout |
| `VIRUS_GEVONDEN` | REST (document uploaden): HTTP 400 | "Het bestand bevat schadelijke software en is geweigerd" | ClamAV vond een virus in de upload. De virusnaam staat bewust niet in het antwoord | Geen storing: het bestand is geweigerd. Laat de inwoner een schoon bestand sturen. Vermoed je een valse melding, controleer dan de ClamAV-signaturen ([document-filtering](./document-filtering.md)) |
| `MIME_TYPE_NIET_TOEGESTAAN` | REST (document uploaden): HTTP 400 | "Dit type bestand mag niet worden geüpload" | Het bestandstype staat niet in `toegestaneMimeTypes` onder `modules.documenten-api` van de tenant (het type wordt vastgesteld op de inhoud, niet op de bestandsnaam) | Meestal geen storing. Hoort het type erbij, voeg het dan toe in het tenantbestand ([modulereferentie](./modulereferentie.md)) en doe een rolling update |
| `BESTAND_TE_GROOT` | REST (document uploaden): HTTP 413 | "Het bestand is groter dan de toegestane uploadgrootte" | De upload overschrijdt `maximaleUploadgrootteBytes` onder `modules.documenten-api` (standaard 10 MiB); de grens geldt al bij het inlezen | Meestal geen storing. Is de grens te laag, verhoog `maximaleUploadgrootteBytes` dan in het tenantbestand ([document-filtering](./document-filtering.md), [modulereferentie](./modulereferentie.md)) en let op het geheugen van de pod |
| `ZAKEN_PAGINERING_ONGELDIG` | GraphQL-extensie `code` | "Deze pagina of paginagrootte is niet toegestaan" | De frontend vroeg een pagina of paginagrootte buiten de toegestane grenzen | Geen beheeractie; meld het aan development als de gewone frontend dit veroorzaakt |
| `AFVAL_ALLEEN_VOOR_BURGER` | GraphQL-extensie `code` | "Afvalverbruik is alleen beschikbaar voor inwoners" | Er is ingelogd met een inlogmiddel dat geen burger voor zichzelf is (bijvoorbeeld een bedrijf) | Geen storing; geen beheeractie |
| `AFVAL_NIET_BIJ_MACHTIGING` | GraphQL-extensie `code` | "Niet beschikbaar als u namens iemand anders bent ingelogd" | De inwoner is ingelogd met een machtiging | Geen storing; geen beheeractie |
| `AFVAL_GEEN_ADRES` | GraphQL-extensie `code` | "Er is geen woonadres in de gemeente bekend" | De brongegevens (BRP) geven geen woonadres in deze gemeente | Geen storing; de inwoner moet het bij de gemeente laten corrigeren |
| `AFVAL_INSCHRIJFDATUM_ONTBREEKT` | GraphQL-extensie `code` | "De datum waarop u op dit adres bent ingeschreven, is niet bekend" | De bron levert geen inschrijfdatum voor het adres | Geen storing; controleer bij aanhoudende meldingen de brongegevens |
| `AFVAL_PERIODE_ONGELDIG` | GraphQL-extensie `code` | "Dit belastingjaar is niet beschikbaar" | Een belastingjaar buiten het ondersteunde bereik is gevraagd | Geen beheeractie |
| `AFVAL_ADRES_ONBEKEND` | GraphQL-extensie `code` | "Voor uw adres is geen afvalverbruik bekend" | De afvalbron kent het adres niet | Controleer of het adres bij de afvalbron bekend is; zo niet, dan is het een gegevensprobleem bij de bron |

## De actieve controle

Naast de laatste echte aanroep meet NL Portal zelf of een bron antwoordt, zodat een module zonder verkeer niet onbekend blijft:

- Per koppeling van elke tenant gaat elke 30 seconden één `GET` op de basis-URL van de koppeling, met de authenticatie van die koppeling maar bewust buiten de limiet op gelijktijdige aanroepen en de circuit breaker om: een controle neemt geen plek in de limiet in, telt niet mee in de failure rate en wordt niet geblokkeerd door een open breaker, zodat de controle het herstel van de bron ziet. Een antwoord van de bron telt als bereikbaar, ook een 404; een 401 of 403 telt als `TOEGANG_GEWEIGERD`; geen antwoord binnen de time-out (5 seconden) telt als `UNREACHABLE`.
- Een koppeling is `DEGRADED` na **drie opeenvolgende** mislukte controles (standaard dus na ruim anderhalve minuut) en herstelt na **één** geslaagde controle. De drempel voorkomt dat een enkele haperende aanroep de module verstoord meldt.
- De controle hoort bij de tenant van de koppeling: een storing bij de ene gemeente raakt de status van de andere niet.
- De controle logt alleen een waarschuwing op het moment dat de drempel wordt bereikt, met de OIN, de koppelingsnaam en de oorzaakcode. Nooit een URL, een foutmelding of een geheim, en geen persoonsgegevens.
- Instellen met `nl-portal.gezondheidscontrole.*` (omgevingsvariabelen `NLPORTAL_GEZONDHEIDSCONTROLE_*`):

| Instelling | Standaard | Betekenis |
|---|---|---|
| `enabled` | `true` | Uit: alleen de passieve stand (laatste echte aanroep) blijft |
| `interval` | `30s` | Tijd tussen twee controles |
| `timeout` | `5s` | Wachttijd per controle (korter dan de 30 seconden van een echte aanroep) |
| `drempel` | `3` | Aantal opeenvolgende mislukkingen voor `DEGRADED` |

Een module telt alleen mee voor de gezondheid van een tenant via de koppelingen die de `ModuleFlag` van de module noemt; een module zonder eigen koppelingen (zoals `documentenapis`, dat per documentenAPI een eigen koppeling heeft) valt terug op de passieve stand.

## Voor DevOps: endpoint inrichten en bewaken

Alles wat je voor bewaking nodig hebt staat op de **beheerpoort**, niet op de applicatiepoort.

| Onderdeel | Waarde |
|---|---|
| Poort | `8091` (`MANAGEMENT_SERVER_PORT`; Helm: `backend.management.port`). Nooit gelijk aan de applicatiepoort `8080` en nooit in de Service of de publieke ingress; de runtime start anders niet |
| Gezondheid per tenant en module | `GET /actuator/modulestatus` met HTTP Basic (`NLPORTAL_BEHEER_GEBRUIKERSNAAM` en `NLPORTAL_BEHEER_WACHTWOORDHASH`, uit een secret). Zonder gebruiker antwoordt het endpoint altijd 401 |
| Pod-gezondheid | `GET /actuator/health/liveness` en `/actuator/health/readiness`, zonder authenticatie. Dit zijn probes voor Kubernetes, geen modulegezondheid: een bronstoring zet een pod niet uit de Service |
| Standaard zichtbaar | Alleen `health` en `modulestatus` (`management.endpoints.web.exposure.include`). Andere endpoints, ook `metrics`, staan uit en vragen een expliciete exposure én `management.endpoint.<naam>.access`. Een `*` weigert de runtime |

**Inrichten**

1. Geef de bewaking een eigen beheeraccount (Basic) met alleen leesrechten op de beheerpoort, en zet de wachtwoordhash als secret, nooit in de values.
2. Laat een netwerkpolicy alleen de bewakingsomgeving naar poort `8091` toe. De applicatie heeft zelf geen throttling op dat endpoint.
3. Laat de bewaking elke minuut `/actuator/modulestatus` lezen. Dat is vaker dan nodig is: de controle ververst per `interval` (standaard 30 seconden).
4. Controleer na een uitrol dat de poort van de bewaking klopt: `curl -u "$BEHEER_GEBRUIKER:$BEHEER_WACHTWOORD" http://<pod>:8091/actuator/modulestatus`.

**Alarmeren**

- Per module, per rij in `tenants[]` (zie [beheerpoort](./beheer-modulestatus.md) voor de vorm): alarmeer op `gezondheid: DEGRADED` die langer dan vijf minuten duurt. Gebruik `oin` en de modulenaam als labels, zodat je per gemeente en bron kunt routeren.
- `NOT_CONFIGURED` met `flag: true` is een inrichtingsfout, geen storing: meld die als ticket, niet als alarm.
- `UNKNOWN` bij `enabled: false` of een module zonder koppeling is normaal en geen reden voor een alarm.
- Alarmeer niet op `laatsteFout` alleen: die blijft na herstel staan.
- Een logregel "is na 3 mislukte controles verstoord" met `oin` en koppelingsnaam komt precies één keer per overgang. Dat is een goed signaal voor een logalarm, naast de matrix.
- Wil je circuit-breaker-metrics (`nlportal.koppeling.circuitbreaker.state`)? Zet `metrics` dan bewust aan op de beheerpoort, achter dezelfde netwerkpolicy.

## Voorbeeld: Open Klant draait niet

Gemeente Bosrand meldt dat "contactmomenten niet laden".

1. **Wat ziet de gebruiker?** De pagina met contactmomenten toont "tijdelijk niet beschikbaar". Technisch: een GraphQL-fout met `code: KOPPELING_FOUT` en een `correlatieId`. De rest van het portaal werkt.
2. **Wat ziet de beheerder?** In `/actuator/modulestatus` bij module `openklant`, rij van de OIN van Bosrand: `gezondheid: DEGRADED` en `laatsteFout: { oorzaak: UNREACHABLE, tijdstip: ... }`. De rij van een andere gemeente blijft `UP`. In de log staat een waarschuwing "koppeling 'openklant' is na 3 mislukte controles verstoord (UNREACHABLE)" met een verwijzing naar deze pagina. `/api/public/frontend` toont voor Bosrand `modules.openklant.status: degraded`.
3. **Eerste actie.** `UNREACHABLE` betekent dat de bron niet antwoordt: controleer of Open Klant draait en bereikbaar is vanaf de backendpod (of via de cloud gateway). Herstel je de bron, dan is de module na één geslaagde controle (binnen 30 seconden) weer `UP`; `laatsteFout` blijft staan als sporen voor achteraf.
4. Meldt de status `TOEGANG_GEWEIGERD` in plaats van `UNREACHABLE`? Dan draait de bron wel, maar is het geheim van de koppeling verlopen: ga naar de secret store.

Zie ook: [Beheerpoort: modulestatus](./beheer-modulestatus.md), [Feature flags](./feature-flags.md), [Connectiviteit](./connectiviteit.md).
