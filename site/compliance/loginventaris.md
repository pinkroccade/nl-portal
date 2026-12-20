# Loginventaris

Wat elk onderdeel van NL Portal logt, waar dat terechtkomt en wat het nooit bevat. Dit is de loginventaris van ASVS 5.0 eis 16.1.1 (L2) en onderdeel van epic [#1311](https://github.com/pinkroccade/nl-portal/issues/1311) (issue [#1318](https://github.com/pinkroccade/nl-portal/issues/1318)).

::: warning Status: opgesteld uit de code, niet op een draaiende omgeving getoetst
De inventaris komt uit de code en de configuratie van dit repository. Wat de afnemer erachter zet (logverzameling, bewaartermijn, alarmering) valt buiten deze repo en staat als **niet vastgesteld**.
:::

## Algemene regels

- **Formaat.** Standaard structured logging in ECS-formaat naar de console (`application.yml`, profiel `!tekstlog`); profiel `tekstlog` geeft platte tekst voor ontwikkeling. De afnemer verzamelt de console-uitvoer van de pod.
- **Niveau.** `LOGLEVEL` (standaard `INFO`). `io.lettuce`, `reactor.netty` en `org.springframework.security(.oauth2)` staan vast op `INFO`, ook bij `LOGLEVEL=DEBUG`: op debug loggen die bibliotheken cookies, tokens en BSN's.
- **Tenant.** Tijdens een request staat de OIN van de tenant in de MDC (`OinMdcBridge`), zodat een regel aan een gemeente toe te wijzen is.
- **Nooit in een logregel:** BSN, tokens (ID-, access- of refreshtoken), sessie-ID, sessiesleutels, clientsleutels, wachtwoorden. Waarden uit een request die in een beveiligingsevent komen (`iss`, `sub`) worden gesaneerd tegen log-injectie (`LogBeveiligingsgebeurtenissen.schoon`).

## Per component

| Component | Wat het logt | Waar | BSN of geheim? |
|---|---|---|---|
| BFF, beveiligingsevents (`bff-authentication`) | Elk beveiligingsrelevant besluit als één regel met vaste velden: type, OIN, actor (`iss` en `sub`), uitkomst, reden, correlatie-ID. Logger `nl.nlportal.beveiliging`, niveau `WARN`. Dekt geslaagde en geweigerde logins, sessie-afwijzing (tenant, verlopen, protocol), limieten, back-channel logout. | stdout | Nee; `InloggenTest` bewaakt dit |
| BFF, sessieopslag | Uitval van Redis bij de sessiebewaking (sessie laden of register raadplegen): één `ERROR`-regel met OIN en fouttype, nooit sessie-ID, `sid`, identiteit of de foutmelding; het request eindigt als 500 (fail-closed). Redis-geheugengebruik is een meter; een onleesbare meting is een `WARN`. | stdout, `/actuator/metrics` | Nee; getest in `SessieEnUitlogUnitTest` (HTTP-status, OIN, geen sid of BSN) |
| BFF, uitloggen en JWKS | Mislukte `end_session` en JWKS-ophaling als `WARN` met tenant of fouttype. | stdout | Nee |
| Tenantbeheer (`core`) | Startcontroles op tenantbestanden en sleutelrechten (zonder pad of sleutelinhoud), module- en koppelingsstatus, circuit breakers. | stdout | Nee |
| Koppelingen (`zgw/*`, `haalcentraal-brp`, `kvk`, `afval`, `payment-direct`) | Fouten en weigeringen van bronnen met status en tenant (OIN). Een 401 of 403 van een bron is nog geen beveiligingsevent (zie het [assume-breach-onderzoek](../development/research/assume-breach-impactanalyse.md), gat 3-A). | stdout | Nee; koppelingen mogen geen BSN in een logregel zetten |
| Spring WebFlux (foutafhandeling) | Onverwachte 5xx met stacktrace (standaardgedrag van Spring Boot). | stdout | **Niet uitputtend getoetst**: de foutmelding van een bron kan in een stacktrace terechtkomen |
| Actuator | `/actuator/health` (readiness en liveness) en `modulestatus` op de managementpoort; Redis zit in readiness, niet in liveness. | managementpoort (standaard 8091) | Nee |
| Redis | Eigen serverlog van de afnemer; NL Portal beïnvloedt die niet. | afnemer | **Niet vastgesteld** |
| Keycloak (broker) | Serverlog, adminevents (aan, zonder representaties) en mapper-weigeringen (de mappers loggen hun eigen weigering, zie #801). Gebruikersevents: zie het besluit hieronder. | stdout van Keycloak, adminevent-opslag | Geen BSN bij standaard logniveau (zie [BSN in Keycloak](verwerkingsregister/bsn-in-keycloak.md)); debug-niveau **niet getoetst** |
| Ingress, gateway, Redis-proxy | Toegangslogs van de afnemer. | afnemer | **Niet vastgesteld** |

## Redis-uitval is zichtbaar

Uitval van de sessieopslag gaat niet stil voorbij:

1. **Health.** Redis zit in de readiness-groep: bij uitval antwoordt `/actuator/health/readiness` met 503 en gaat de pod uit de Service; liveness blijft `UP`, zodat een Redis-storing geen herstarts veroorzaakt. Getest in `RedisReadinessOnbereikbaarIT`.
2. **Log.** Een request met een sessiecookie dat de sessieopslag niet kan raadplegen geeft een `ERROR`-regel met OIN en fouttype en eindigt als 500; het request wordt niet doorgelaten als ware het ingelogd of anoniem. Getest voor twee uitvalplekken in `SessieEnUitlogUnitTest`: het laden van de sessie en het raadplegen van het register (de test controleert HTTP-status 500, dat de keten niet is bereikt, de OIN in de regel en dat sessie-ID, `sid` en BSN ontbreken).
3. **Schrijven van de sessie en de pre-auth-opslag.** Fouten van `RedisEenmaligeOpslag` (pre-auth, `neem`/`zet`) bereiken de aanroeper en worden niet ingeslikt (`RedisEenmaligeOpslagTest`). Het opslaan van de sessie aan het einde van een request en de pre-auth-opslag hebben geen eigen logregel: zo'n fout valt terug op de standaardfoutafhandeling van Spring (5xx met stacktrace op `ERROR`) en op de readiness-probe. De stacktrace noemt het fouttype van Redis (bijvoorbeeld een verbindingsfout); of de foutmelding van een bibliotheek daarin ooit een waarde uit Redis bevat is **niet getoetst**. Een eigen regel voegt weinig toe: de oorzaak is dezelfde als bij punt 1 en 2.

**Logvolume tijdens een storing.** Elk request met een sessiecookie logt tijdens een Redis-storing één `ERROR`-regel. Er is geen begrenzing in de code; de log-verzameling van de afnemer hoort die te ontdubbelen of te beperken. De readiness-probe haalt de pod uit de Service, dus het volume duurt hooguit tot die is bijgewerkt.

Niet gedekt: een alarm. De afnemer moet zelf alarmeren op een falende readiness-probe of op de `ERROR`-regel.

## Besluit: Keycloak-gebruikersevents blijven uit

**Besluit (voorlopig, niet getoetst, ter bevestiging door de eigenaar):** `eventsEnabled` blijft `false` in het realm-template.

**Waarom.** Een gebruikersevent van een DigiD-login bevat naar verwachting de NameID (het BSN) en het IP-adres. Dat is niet in Keycloak getoetst; zolang dat niet vaststaat is "aan" een risico op persistente BSN-opslag buiten wat functioneel nodig is (epic #1311, criterium 5). `scripts/lib/realm.test.mjs` bewaakt de huidige keuze.

**Waar staan mislukte inlogpogingen dan wel?**

- Elke geslaagde en geweigerde login bij de backend staat als beveiligingsevent (ASVS 16.3.1 voor de BFF).
- Een weigering door de ingebouwde mapper (bijvoorbeeld de NameQualifier-controle) logt de mapper zelf in de Keycloak-serverlog.
- Brute-force-detectie staat aan in het realm; of een blokkade in de serverlog verschijnt is **niet getoetst**.

**Wat ontbreekt.** Mislukte logins in Keycloak die de mapper niet raakt (verkeerd wachtwoord op het testinlogmiddel) staan nergens als event. Voor productie met DigiD is dat acceptabel omdat de IdP van de gemeente die logins registreert; voor een Keycloak-eigen inlogmiddel (`gebruikersnaam`) is dat een restrisico.

**Voorwaarden om ze aan te zetten.** Eerst vaststellen op de gebruikte Keycloak-versie welke velden een `LOGIN_ERROR` en `LOGIN` bevatten (NameID, `identity_provider_identity`, IP). Alleen aanzetten met een beperkte set eventtypen, `eventsExpiration` van enkele dagen en zonder persoonsgegevens in de details. Daarna past `realm.test.mjs` aan en volgt een besluit in dit document.

## Wat deze inventaris niet doet

- De correlatie van beveiligingsevents met de trace (ASVS 16.2.1) loopt in [#801](https://github.com/pinkroccade/nl-portal/issues/801).
- Een meter of alarm per eventtype staat als voorstel in het assume-breach-onderzoek (gat 1-C).
- Het logbeleid van de afnemer (bewaartermijn, toegang, onweerlegbaarheid) is niet vastgesteld.
