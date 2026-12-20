---
description: Referentie van het beheerendpoint /actuator/modulestatus, met welke velden het per module en tenant toont, hoe je het beveiligt en hoe je het lokaal uitleest.
---

# Beheerpoort: modulestatus

Het beheerendpoint `GET /actuator/modulestatus` toont per module, tenant (OIN) en API of de koppeling werkt, de reden en de laatste fout. De publieke `/api/public/frontend` toont dit bewust niet.

## Wat het toont

De status komt uit twee bronnen: de laatste echte request-uitkomst (passief) en een actieve, lichte gezondheidscontrole per koppeling van elke tenant, zodat een module zonder verkeer niet onbekend blijft (zie [het runbook](./runbook-modulegezondheid.md#de-actieve-controle) voor interval, time-out en drempel). Aan of uit komt uit de modulegate (flag en tenantconfiguratie); alle modules op de gate staan erin. Per module:

| Veld | Betekenis |
|---|---|
| `status` | Samenvatting over alle tenants met verkeer: `UP` zodra minstens één gemeente de module kan gebruiken, dus een storing bij één gemeente meldt de module niet voor iedereen als verstoord. Waarden: `UP`, `DEGRADED` (API onbereikbaar), `NOT_CONFIGURED` (configuratie ontbreekt), `UNKNOWN` (aangezet, nog geen verkeer) of `DISABLED` (uitgezet in de configuratie, geen storing) |
| `reden` | `UNREACHABLE`, `NOT_CONFIGURED` of `TOEGANG_GEWEIGERD` (de bron antwoordde 401 of 403 op de koppeling; de status is dan `DEGRADED`); leeg bij `UP` |
| `oins[]` | de stand per tenant: `oin`, `status`, `reden` en `apis[]` |
| `oins[].apis[]` | per API: `bereikbaar`, `laatstGecontroleerd`, `laatsteFout` (oorzaakcode en tijdstip) |
| `tenants[]` | de modulematrix: per tenant `geconfigureerd`, `flag`, `bruikbaar`, `gezondheid` (`UP`, `DEGRADED`, `UNKNOWN`, of `NOT_CONFIGURED` en `DISABLED` als de module niet bruikbaar is) en `laatsteFout` (de meest recente fout van de controle of een echte aanroep, ook na herstel) |

Wat een code of status betekent en wat je als eerste doet, staat in het [runbook](./runbook-modulegezondheid.md).

De kern legt de stand vast bij elke aanroep van een koppeling. De modulenaam is de eerste parameter van `register.current(module, koppeling)` en de API is de naam van de koppeling in het tenantbestand (zonder tweede parameter de modulenaam); een module met meerdere koppelingen, zoals `documenten-api` of `openproduct`, toont dus meerdere API's. Een 4xx van de bron telt als bereikbaar, behalve 401 en 403 (`TOEGANG_GEWEIGERD`). Netwerkfout, time-out, 5xx, de limiet op gelijktijdige aanroepen en een open circuit breaker zijn `UNREACHABLE`; een module of koppeling die niet in het tenantbestand staat is `NOT_CONFIGURED`.

### Wat de frontend ervan leest

De publieke `/api/public/frontend` toont per module alleen `enabled` en `status` (`up`, `degraded` of `unknown`), nooit de oorzaak. De modulenaam in de frontend (de naam van de modulegate, zoals `zaken` of `documentenapis`) is niet de naam waaronder de status hierboven staat (de bron, zoals `zakenapi` of `documenten-api`). Elke module legt die koppeling vast in `ModuleFlag.bronnen`, op één plek per module; de frontendstatus is het slechtste van alle API's van die bronnen:

| Frontendmodule | Bronnen (modulenaam in deze modulestatus) |
|---|---|
| `zaken` | `zakenapi`, `catalogiapi`, `objectenapi` |
| `documentenapis` | `documenten-api` (alle documentenAPI's van de tenant) |
| `openproduct` | `zakenapi`, `openproduct` (de API's `openproduct`, `openproduct-producttypen` en `openproduct-dmn`) |
| `taak`, `berichten` | `objectenapi` |
| `openklant`, `kvk`, `afval`, `besluiten`, `haalcentraal-brp`, `payment-direct` | de eigen bron (`openklant`, `kvk`, `afval`, `besluitenapi`, `brp`, `payment-direct`) |

- Een module is `degraded` zodra één API van één van zijn bronnen bij de laatste aanroep onbereikbaar was of de toegang weigerde (`UNREACHABLE` of `TOEGANG_GEWEIGERD`), voor die tenant. De bronnen van een module waarvan hij afhangt (`requires`) tellen niet mee.
- Een bron zonder aanroep (nog geen stand) is geen storing: de module blijft `up`.
- `NOT_CONFIGURED` leest in de frontend als `up`: een module zonder de koppelingen die hij nodig heeft staat op de gate al uit (`unknown`), en een optionele koppeling die de gemeente niet heeft is geen storing. De beheerpoort toont `NOT_CONFIGURED` wel.
- Een module met een nieuwe bron? Zet de naam van die bron in `bronnen` van zijn `ModuleFlag`, anders blijft zijn storing in de frontend onzichtbaar. Twee bewakingen houden dat dicht: een `ModuleFlag` met lege `bronnen` laat de app niet starten, tenzij de module met `zonderBronnen = true` uitdrukkelijk zegt dat hij er geen heeft (er is geen stille standaard `up`), en `KoppelingBronnenTest` in `mise run arch-check` faalt als een naam in `register.current(module, ..)` in geen enkele `bronnen` staat of als een bron in een `ModuleFlag` nergens wordt vastgelegd.
- Wat die bewakingen niet zien: een eerste argument dat niet een `const val` of tekst is (dat faalt de test, dus dichtgezet), een `ModuleFlag` die niet als top-level `val` bestaat, en of de bron daadwerkelijk wordt aangeroepen (alleen dat de naam in de code voorkomt). `verificatie` legt wel een status vast maar heeft geen eigen `ModuleFlag` en dus geen moduleregel in de frontend; hij staat bewust op de uitzonderingslijst van de test.

### Een 401 of 403 van de bron

Een bron die de machine-identiteit van de koppeling weigert (401 of 403) is een `KoppelingException` van soort `TOEGANG_GEWEIGERD`. De inwoner krijgt daarvoor altijd `KOPPELING_FOUT` (GraphQL: de code `KOPPELING_FOUT`; REST: HTTP 502 met dezelfde code) en nooit een HTTP 401: alleen de eigen sessie van de inwoner levert dat, en de frontend leest elke 401 als verlopen sessie. De oorzaak staat niet in het antwoord maar op twee plekken voor de beheerder: `reden: TOEGANG_GEWEIGERD` in deze modulestatus en een waarschuwing in de log met het `correlatieId` uit de foutmelding van de inwoner. Zie ook [ADR 0030](../development/adr/0030-koppelingen-een-implementatie-per-gedrag.md), besluit 5.

Een gemeente meldt een storing? Zoek haar OIN in `oins[]`: daar staat haar eigen stand, los van andere gemeenten.

Er staan nooit URL's, foutmeldingen, stacktraces of geheimen in. Een herstelde API wordt weer `bereikbaar`; de laatste fout blijft zichtbaar. Een koppeling is `DEGRADED` na drie opeenvolgende mislukte controles en herstelt na één geslaagde; een echte aanroep die faalt, zet de passieve stand direct op onbereikbaar.

## Zoeken op OIN en correlatie-ID

Meldingen komen meestal via de gemeente binnen, dus logs en metrics zijn per OIN te vinden. De OIN is een openbaar organisatienummer, geen persoonsgegeven; het aantal waarden is het aantal tenants van de cel.

- **Logs.** De console schrijft JSON in ECS-formaat (lokaal geeft het Spring-profiel `tekstlog` gewone tekst). Elke logregel binnen een request heeft het veld `oin`; de logregel van een fout heeft daarnaast `correlatieId`. Een gebruiker ziet dat correlatie-ID in de foutmelding (GraphQL-extensie `correlatieId`, of "referentie ..." in de tekst). Zoek in je logplatform op `correlatieId:"<id>"` voor die ene fout, of op `oin:"<oin>"` voor alles van die gemeente. De logniveaus van `io.lettuce`, `reactor.netty` en Spring Security staan vast op INFO, ook bij `LOGLEVEL=DEBUG`, zodat debuglogs geen cookies, tokens of BSN's bevatten.
- **Metrics.** Op de beheerpoort (`/actuator/metrics`) dragen de volgende metrics het label `oin`: `http.server.requests`, `http.client.requests` (uitgaande aanroepen naar bronnen) en per koppeling `nlportal.koppeling.circuitbreaker.state` (0 gesloten, 1 half open, 2 open), `nlportal.koppeling.circuitbreaker.failure.rate` en `nlportal.koppeling.bulkhead.available.calls`, die ook het label `koppeling` dragen. Andere tenant- of gebruikersgegevens zijn nooit een label. Het exporteren naar een metricssysteem volgt in #670.

## Beveiliging

- **Netwerkscheiding:** de actuator draait altijd op een eigen poort, standaard `8091` (`MANAGEMENT_SERVER_PORT`). Publiceer die poort niet via de publieke ingress. Op de applicatiepoort bestaat de actuator niet (404) en de managementpoort kent geen tenantresolutie, zodat probes en metrics niet onder een tenant vallen.
- **Authenticatie:** HTTP Basic met een beheerrol, los van de JWT van gebruikers. Zonder ingestelde gebruiker is het endpoint dicht (altijd 401).
- **Tweede laag: clientcertificaat (mTLS, optioneel).** ASVS 8.4.2 (L3) wil dat netwerklocatie niet de enige grondslag is. Met `NLPORTAL_BEHEER_MTLS=true` eist de beheerpoort naast Basic een clientcertificaat. De pod bevat dan alleen het certificaat van de client-CA (geen privésleutel van een beheerder) waartegen de TLS-laag het certificaat valideert; een overgenomen pod levert dus geen clientcertificaat op, zolang de privésleutel van de beheerclient niet in de pod staat. Een weigering zonder certificaat komt als waarschuwing in de log. Standaard staat dit uit; het gedrag zonder configuratie (poort dicht, altijd 401) blijft gelijk. Zet je het aan zonder TLS en `client-auth` `want` of `need` op de managementpoort, dan start de applicatie niet (`ManagementExposureGuard`).
  - Gebruik `client-auth=want`, niet `need`: de kubelet-probes (`/actuator/health/...`) draaien op dezelfde poort en tonen geen certificaat. Het certificaat is alleen een eis op het endpoint `modulestatus`; een certificaat dat niet bij de CA past, weigert de TLS-laag al bij het handshake.
  - **Truststore met alleen de client-CA is verplicht.** De applicatie start niet zonder (`management.server.ssl.bundle` met een truststore, of `management.server.ssl.trust-store`). Zonder truststore geldt de JVM-standaard en vertrouwt de TLS-laag elke publieke CA; dan is het clientcertificaat bijna geen drempel meer. Dat de truststore echt alleen jouw client-CA bevat, kan de applicatie niet zien: dat is jouw controle bij de uitrol.
  - Voorbeeld: `MANAGEMENT_SERVER_SSL_ENABLED=true`, `MANAGEMENT_SERVER_SSL_BUNDLE=beheer` (bundel `spring.ssl.bundle.pem.beheer` met `keystore` voor het servercertificaat en `truststore` met de client-CA), `MANAGEMENT_SERVER_SSL_CLIENT_AUTH=want`, `NLPORTAL_BEHEER_MTLS=true`.
  - **Topologie.** Loopt het beheerverkeer via een service mesh met mTLS (Istio `PeerAuthentication` `STRICT` voor de beheerpoort) of een gateway die het clientcertificaat eist, dan is dat de tweede laag en hoeft de app mTLS niet dubbel te doen: laat `NLPORTAL_BEHEER_MTLS` dan uit: de app zou dan het certificaat van de sidecar of geen certificaat zien in plaats van dat van de beheerder, en weigert daarmee ook geldig verkeer. Loopt het verkeer direct naar de pod, dan zet je het aan. Welke van de twee geldt, volgt uit de productietopologie ([#1316](https://github.com/pinkroccade/nl-portal/issues/1316)).
  - **Niet getest:** de keten met echte certificaten (TLS-handshake); getest zijn het filter en de startcontrole apart.

| Omgevingsvariabele | Betekenis |
|---|---|
| `MANAGEMENT_SERVER_PORT` | Eigen beheerpoort (standaard `8091`; verplicht anders dan de applicatiepoort) |
| `NLPORTAL_BEHEER_GEBRUIKERSNAAM` | Gebruikersnaam |
| `NLPORTAL_BEHEER_WACHTWOORDHASH` | Wachtwoordhash met prefix, bijvoorbeeld `{bcrypt}$2a$10$...` |
| `NLPORTAL_BEHEER_MTLS` | `true` eist naast Basic een clientcertificaat (standaard `false`); vraagt `management.server.ssl.enabled=true` en `client-auth` `want` of `need` |

Gebruik in productie een bcrypt-hash en lever die via een secret, nooit via een bestand in de repository. `{noop}wachtwoord` is alleen voor lokaal gebruik; de applicatie waarschuwt in de log als je dat buiten lokaal gebruikt.

Een hash maak je zo (met `htpasswd` uit apache2-utils; zet `{bcrypt}` ervoor):

```shell
htpasswd -bnBC 10 "" 'kies-een-sterk-wachtwoord' | tr -d ':\n' | sed 's/$2y/$2a/'
```

In een Compose-bestand schrijf je elke `$` in de hash als `$$`; in een `env_file` staat de hash letterlijk. In Kubernetes gebruik je een `Secret` als omgevingsvariabele.

## Health-probes, Redis en ClamAV

De readiness-groep (`/actuator/health/readiness`) bevat naast de applicatiestatus de Redis-healthindicator (`redis`, de sessieopslag uit ADR 0022). Is Redis onbereikbaar, dan geeft readiness `503` (`DOWN`) en haalt Kubernetes de pod uit de Service, in plaats van verkeer te sturen dat alleen nog fouten oplevert. Is de virusscan verplicht, dan telt ook ClamAV mee (`clamav`, een `PING` naar clamd met een timeout van 2 seconden, onder de `timeoutSeconds` van de probe). De scan is verplicht bij een tenant met `modules.taak` en het omgevingstype `productie` of `acceptatie` (zie [de deployment-gids](./deployment-guide.md)); valt ClamAV dan weg, dan geeft readiness `503` in plaats van dat uploads pas bij gebruik falen. Zonder verplichte scan (geen taakmodule, of een ander omgevingstype) is `clamav` altijd `UP` en raakt een ClamAV-storing de readiness niet. De liveness-groep (`/actuator/health/liveness`, ook de startup-probe) bevat Redis en ClamAV bewust niet: een storing daar mag de pods niet laten herstarten. De groepen staan in `backend/app/src/main/resources/config/application.yml` (`management.endpoint.health.group.*.include`); de probes zelf staan in de Helm-chart en zijn niet gewijzigd. De antwoorden bevatten geen details (`show-details` staat op de standaardwaarde `never`), en op de applicatiepoort bestaat de actuator niet.

## Wat er niet is

- **Geen throttling in de applicatie.** Een teller per pod helpt niet bij meerdere pods. De primaire maatregel is netwerkscheiding: publiceer de beheerpoort niet via de publieke ingress en beperk toegang met een netwerkpolicy. Throttling hoort bij de ingress. Mislukte aanmeldingen komen als waarschuwing in de log, zonder gebruikersnaam of wachtwoord.
- **Geen `refresh` of `restart`.** Die actuator-endpoints zijn uitgezet: configuratiewijzigingen gaan via een rolling update (ADR 0016). Alleen `health` is publiek bereikbaar via `/actuator/health`.
- **Een startfout.** De applicatie start niet als de managementpoort ontbreekt of gelijk is aan de applicatiepoort, of als `refresh`, `restart` of `*` in `management.endpoints.web.exposure.include` staat. De health-probes (`/actuator/health/liveness` en `/readiness`) horen op de managementpoort.

## Docker Compose

`docker-compose/imports/backend.env` zet de beheerpoort op `8091` met de lokale gebruiker `beheer` (alleen lokaal). Het wachtwoord staat niet in dat bestand: `mise run dev:setup` genereert het als `BACKEND_BEHEER_PASSWORD` in `docker-compose/.env`. Zet die in `BEHEER_GEBRUIKER` en `BEHEER_WACHTWOORD`. Met de backend in compose bereik je het endpoint zo:

```shell
curl -u "$BEHEER_GEBRUIKER:$BEHEER_WACHTWOORD" http://localhost:8091/actuator/modulestatus
```
