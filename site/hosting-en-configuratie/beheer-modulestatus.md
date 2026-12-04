# Beheerpoort: modulestatus

Het beheerendpoint `GET /actuator/modulestatus` toont per module en API of de koppeling werkt, de reden en de laatste fout. De publieke `/api/public/frontend` toont dit bewust niet.

## Wat het toont

De status is passief: hij komt uit de laatste echte request-uitkomst, er is geen eigen polling. Aan of uit komt uit de modulegate (flag en tenantconfiguratie); alle modules op de gate staan erin. Per module:

| Veld | Betekenis |
|---|---|
| `status` | `UP`, `DEGRADED` (API onbereikbaar), `NOT_CONFIGURED` (configuratie ontbreekt), `UNKNOWN` (aangezet, nog geen verkeer) of `DISABLED` (uitgezet in de configuratie, geen storing) |
| `reden` | `UNREACHABLE` of `NOT_CONFIGURED`; leeg bij `UP` |
| `apis[]` | per API: `bereikbaar`, `laatstGecontroleerd`, `laatsteFout` (oorzaakcode en tijdstip) |

Er staan nooit URL's, foutmeldingen, stacktraces of geheimen in. Een herstelde API wordt weer `bereikbaar`; de laatste fout blijft zichtbaar.

## Beveiliging

- **Netwerkscheiding:** de actuator draait altijd op een eigen poort, standaard `8091` (`MANAGEMENT_SERVER_PORT`). Publiceer die poort niet via de publieke ingress. Op de applicatiepoort bestaat de actuator niet (404) en de managementpoort kent geen tenantresolutie, zodat probes en metrics niet onder een tenant vallen.
- **Authenticatie:** HTTP Basic met een beheerrol, los van de JWT van gebruikers. Zonder ingestelde gebruiker is het endpoint dicht (altijd 401).

| Omgevingsvariabele | Betekenis |
|---|---|
| `MANAGEMENT_SERVER_PORT` | Eigen beheerpoort (standaard `8091`; verplicht anders dan de applicatiepoort) |
| `NLPORTAL_BEHEER_GEBRUIKERSNAAM` | Gebruikersnaam |
| `NLPORTAL_BEHEER_WACHTWOORDHASH` | Wachtwoordhash met prefix, bijvoorbeeld `{bcrypt}$2a$10$...` |

Gebruik in productie een bcrypt-hash en lever die via een secret, nooit via een bestand in de repository. `{noop}wachtwoord` is alleen voor lokaal gebruik; de applicatie waarschuwt in de log als je dat buiten lokaal gebruikt.

Een hash maak je zo (met `htpasswd` uit apache2-utils; zet `{bcrypt}` ervoor):

```shell
htpasswd -bnBC 10 "" 'kies-een-sterk-wachtwoord' | tr -d ':\n' | sed 's/$2y/$2a/'
```

In een Compose-bestand schrijf je elke `$` in de hash als `$$`; in een `env_file` staat de hash letterlijk. In Kubernetes gebruik je een `Secret` als omgevingsvariabele.

## Health-probes en Redis

De readiness-groep (`/actuator/health/readiness`) bevat naast de applicatiestatus de Redis-healthindicator (`redis`, de sessieopslag uit ADR 0022). Is Redis onbereikbaar, dan geeft readiness `503` (`DOWN`) en haalt Kubernetes de pod uit de Service, in plaats van verkeer te sturen dat alleen nog fouten oplevert. De liveness-groep (`/actuator/health/liveness`, ook de startup-probe) bevat Redis bewust niet: een Redis-storing mag de pods niet laten herstarten. De groepen staan in `backend/app/src/main/resources/config/application.yml` (`management.endpoint.health.group.*.include`); de probes zelf staan in de Helm-chart en zijn niet gewijzigd. De antwoorden bevatten geen details (`show-details` staat op de standaardwaarde `never`), en op de applicatiepoort bestaat de actuator niet.

## Wat er niet is

- **Geen throttling in de applicatie.** Een teller per pod helpt niet bij meerdere pods. De primaire maatregel is netwerkscheiding: publiceer de beheerpoort niet via de publieke ingress en beperk toegang met een netwerkpolicy. Throttling hoort bij de ingress. Mislukte aanmeldingen komen als waarschuwing in de log, zonder gebruikersnaam of wachtwoord.
- **Geen `refresh` of `restart`.** Die actuator-endpoints zijn uitgezet: configuratiewijzigingen gaan via een rolling update (ADR 0016). Alleen `health` is publiek bereikbaar via `/actuator/health`.
- **Een startfout.** De applicatie start niet als de managementpoort ontbreekt of gelijk is aan de applicatiepoort, of als `refresh`, `restart` of `*` in `management.endpoints.web.exposure.include` staat. De health-probes (`/actuator/health/liveness` en `/readiness`) horen op de managementpoort.

## Docker Compose

`docker-compose/imports/backend.env` zet de beheerpoort op `8091` met de lokale gebruiker `beheer` (alleen lokaal). Het wachtwoord staat niet in dat bestand: `mise run dev:setup` genereert het als `BACKEND_BEHEER_PASSWORD` in `docker-compose/.env`. Zet die in `BEHEER_GEBRUIKER` en `BEHEER_WACHTWOORD`. Met de backend in compose bereik je het endpoint zo:

```shell
curl -u "$BEHEER_GEBRUIKER:$BEHEER_WACHTWOORD" http://localhost:8091/actuator/modulestatus
```
