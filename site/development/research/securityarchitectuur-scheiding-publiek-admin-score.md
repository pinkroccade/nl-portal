# Scheiding publiek en administratief (assume breach): hoe scoort NL Portal op een externe lijst aanbevelingen?

Geraadpleegd op: 2026-12-18. Voorbereiding op een voorgenomen epic bij een externe open source repository (concept: "Securityarchitectuur: publieke en administratieve component van elkaar isoleren (assume breach)", 12 acceptatiecriteria, 8 subissues). Doel: vooraf weten waar NL Portal zelf sterk en zwak is op precies die lijst, zodat een tegenwerping van maintainers of lezers ons niet verrast. Bouwt voort op [BIO2 en ASVS 5.0 L3: eisen aan logische tenantscheiding](./multitenancy-bio-asvs-tenantscheiding.md), [Keycloak bij ~50 tenants](./multitenancy-keycloak-realms.md) en het [ASVS 5.0-verificatierapport](../../compliance/asvs-5-verificatierapport-bff.md).

## Vraag

Hoe scoort NL Portal Pink Edition (backend Kotlin/Spring in `backend/`, frontend in `frontend/`, Keycloak als ID-broker, Helm-chart in `helm/`) op elk van de 12 acceptatiecriteria en 8 subissues van het concept-epic? Welke formuleringen in het epic zijn voor ons risicovol, en welke eigen gaten moeten we vóór publicatie dichten of als issue vastleggen?

## Samenvatting

- **NL Portal heeft een andere vorm dan de applicatie waarvoor de lijst is geschreven.** Er is geen beheer-UI, geen lokale beheerdersaccounts, geen eigen database en geen achtergrondworkers in de backend (bronnen: [arc42 8.1](../../architectuur/arc42/08-dwarsdoorsnede-concepten.md), "Medewerker: bestaat niet"; [ADR 0013](../adr/0013-stateless-backend-zonder-database.md); zoekopdracht naar `@Scheduled`, `Schedulers`, coroutine-`launch` in `backend/` vond alleen `Schedulers.boundedElastic()` in `JwkSetBron.kt`, geen worker). Daardoor is een deel van de criteria niet van toepassing of "triviaal waar". Dat is een architectuurkeuze, geen verdienste van het beveiligingsontwerp, en een lezer zal dat zeggen.
- **Sterk** (geverifieerd in code of config): sessiecookie `__Host-Http-NLP` met `SameSite=Strict`; BSN in de sessie versleuteld met AES-256-GCM; actuator op een eigen poort die de runtime afdwingt; Redis in de readiness-probe en geen stil negeren van Redis-fouten in de BFF-code; beveiligingsevents zonder BSN en met OIN; geen lokale gebruikers, registratie of wachtwoordgrant in het realm-sjabloon.
- **Zwak** (geverifieerd): het beheer-oppervlak steunt op netwerkscheiding plus één lokale Basic-auth-gebruiker; één Redis, één sessiesleutel en één Secret met alle tenantgeheimen per cel; publieke beschikbaarheid hangt bewust aan Keycloak en Redis; de chart levert geen NetworkPolicy en er is geen productietopologiedocument; er is geen assume-breach-test.
- **Eigen documenten spreken elkaar tegen** over de versleuteling van het BSN in Redis (#796): vier pagina's zeggen "open" terwijl code, ADR 0022 en verificatierapport zeggen "gebouwd". Dat is de makkelijkste boomerang.
- **Normverwijzingen:** ASVS 5.0 V6.3.3 geverifieerd (het gaat over meerfactorauthenticatie, niet over architectuur); ISO 27002:2022-titels en SSDF PW.1 alleen via secundaire bronnen bevestigd; zie [Normverwijzingen](#4-normverwijzingen-uit-het-epic).

Aanduidingen in dit document: **Geverifieerd** = gelezen in code, config of docs van deze repository of in een primaire webbron. **Afgeleid** = redenering uit het geverifieerde. **Niet vast te stellen** = niet gezien, of buiten deze repository (gemeente-deployment, cloud gateway, platform). Onbekend is niet nul.

## 1. Bronnen en werkwijze

| Bron | Pad of link | Opmerking |
|---|---|---|
| Concept-epic | `epic-security-architectuur-nl.md` (scratchpad van de opdrachtgever; niet in de repository) | Volledig gelezen. De met **[te verifiëren]** gemarkeerde punten gaan over de externe applicatie en zijn hier niet getoetst, behalve de normverwijzingen. |
| Backend-config | `backend/app/src/main/resources/config/application.yml` | Regelnummers hieronder zijn gelezen in dit bestand. |
| BFF-code | `backend/bff-authentication/src/main/kotlin/nl/nlportal/bff/` | Klassen en methoden genoemd; regelnummers alleen waar het verificatierapport ze al noemt of ze direct gelezen zijn. |
| Beveiligingsketen | `backend/core/src/main/kotlin/nl/nlportal/core/security/OauthSecurityAutoConfiguration.kt` | `authorizeExchange`: `/graphql` en `/actuator/health` open, `unsecured` uit config, rest `authenticated()`. |
| Tests | `backend/app/src/test/kotlin/nl/nlportal/app/security/RestEndpointAuthorizationIT.kt`, `backend/architecture-test/.../AuthenticatiePadRules.kt`, `ShippedConfigurationTest.kt`, `ManagementExposureGuard.kt` | Gelezen (kop en opzet), niet uitgevoerd. |
| Realm-sjabloon | `keycloak/realm-template/realm.json` (regels 6, 12, 14, 32, 34, 40, 51), `scripts/lib/realm.mjs:154` | Gelezen. |
| Helm | `helm/nl-portal/values.yaml`, `helm/nl-portal/templates/` (geen NetworkPolicy-template), [uitleg securitymodel](../../hosting-en-configuratie/kubernetes/uitleg-securitymodel.md) | Gelezen. |
| ADR's | [0012](../adr/0012-breaking-changes-tot-eerste-productie-release.md), [0013](../adr/0013-stateless-backend-zonder-database.md), [0017](../adr/0017-vluchtige-state-toegestaan.md), [0021](../adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md), [0022](../adr/0022-backend-for-frontend-als-authenticatiepatroon.md), [0024](../adr/0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md), [0026](../adr/0026-least-functionality-in-een-gedeelde-runtime.md) | Gelezen (0021 en 0022 gericht op de passages over broker, beheer, Redis, BSN). |
| Docs | [beheer-modulestatus](../../hosting-en-configuratie/beheer-modulestatus.md), [keycloak](../../hosting-en-configuratie/keycloak.md), [deployment-guide](../../hosting-en-configuratie/deployment-guide.md), [arc42 hoofdstuk 8 en 11](../../architectuur/arc42/08-dwarsdoorsnede-concepten.md) | Gelezen. |
| ASVS 5.0.0 | https://github.com/OWASP/ASVS/tree/v5.0.0_release/5.0/en (V6, V8) | Eisentekst opgehaald op 2026-12-18. |
| ISO/IEC 27002:2022, NIST SP 800-218 | Zie paragraaf 4 | Alleen secundair of via mirror bevestigd. |

Niet gedaan: geen code uitgevoerd, geen tests gedraaid, geen live-omgeving of cloud gateway bekeken, geen pentest. Het epic zelf is niet tegen de code van de externe applicatie getoetst.

## 2. Score per acceptatiecriterium

Vertaling: "publieke component" is bij ons de backend (BFF, GraphQL, `/api/public/**`) met de frontend; "administratieve component" bestaat niet als eigen applicatie. De equivalenten zijn: de beheerpoort van de backend (actuator, poort 8091), de Keycloak-beheerconsole en het platform (Helm, tenantbestanden, secret store, ArgoCD).

| # | Criterium (kort) | Score | Kern |
|---|---|---|---|
| 1 | Geen lokale beheerlogin | Deels | Geen lokale accounts voor burgers in productie; wel een lokale Basic-auth-gebruiker op de beheerpoort |
| 2 | Publiek oppervlak bevat geen beheer | Deels | Geen beheer-UI en actuator apart; maar 401 in plaats van 404 en geen component-indeling van routes |
| 3 | Administratief oppervlak isoleerbaar | Voldoet (backend); Niet vast te stellen (Keycloak-console) | Eigen poort, afgedwongen bij opstart |
| 4 | Assume-breach-test | Deels | Geen beheerderssessies of IdP-adminsecrets in de backend; wel alle burgersessies en tenantgeheimen van de cel |
| 5 | Onafhankelijke sessies | Deels (n.v.t. voor admin) | Cookie en opslag goed; één sleutel en één Redis per cel voor alle tenants |
| 6 | Beschikbaarheidsisolatie | Deels | Publiek inloggen hangt bewust aan Keycloak en Redis |
| 7 | Geen stille cache-uitval | Voldoet | Redis in readiness; geen negeren van fouten gevonden |
| 8 | Gedocumenteerde referentie-deployment | Deels | Chartdocs bestaan; geen topologie, geen NetworkPolicy, geen verificatiehandleiding |
| 9 | Compatibiliteit | Voldoet niet (bewust) | Breaking changes toegestaan tot eerste productie-release |
| 10 | Privacy by design | Deels | Sterk (stateless, BSN versleuteld); BSN in Keycloak-database en gedeelde geheimen zwak |
| 11 | Admin-identiteitsflow los van publieke flows | Niet vast te stellen (ontwerp: Voldoet) | Private broker is ontwerp, realisatie buiten repo |
| 12 | Cookie-attributen per doelgroep | Voldoet | `Strict` op sessie en CSRF; flowcookie `Lax` met reden |

### Criterium 1: geen lokale beheerlogin

- **Geverifieerd (burgerkant):** het realm-sjabloon zet `registrationAllowed: false`, `resetPasswordAllowed: false`, `bruteForceProtected: true` en `directGrantFlow: "geen-directe-grant"` (`keycloak/realm-template/realm.json:6,12,14,40`); de client `nl-portal-backend` heeft geen directe grants (`realm.json:51`) en de ingebouwde `admin-cli` ook niet (`realm.json:150-151`). De realm-generator weigert gebruikersnaam en wachtwoord in productie (`scripts/lib/realm.mjs:154`); [ADR 0024](../adr/0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md) besluit 4 en 5 beschrijft de afdwinging in lagen.
- **Geverifieerd (beheerkant):** de beheerpoort gebruikt HTTP Basic met een lokale gebruiker (`NLPORTAL_BEHEER_GEBRUIKERSNAAM`, `NLPORTAL_BEHEER_WACHTWOORDHASH`; [beheer-modulestatus](../../hosting-en-configuratie/beheer-modulestatus.md), sectie Beveiliging; `helm/nl-portal/values.yaml`, `backend.beheer`). Het is een lokale credential die toegang geeft tot (alleen lezen) `/actuator/modulestatus`. Zonder ingestelde gebruiker is het endpoint dicht.
- **Geverifieerd:** [ADR 0021](../adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) (randvoorwaarden) noemt "lokale login alleen op acceptatie" op de publieke broker; [ADR 0024](../adr/0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md) besluit 5 noemt lokaal, dev en acceptatie. Kleine inconsistentie tussen die twee.
- **Niet vast te stellen:** hoe de Keycloak-beheerders van een echte omgeving inloggen. ADR 0021 beschrijft een private broker die naar Entra ID federeert en "geen master-`admin`" (kcc-voorwaarden); of dat zo is ingericht, ligt buiten deze repository. De compose-omgeving gebruikt `KC_BOOTSTRAP_ADMIN_*` (`docker-compose/compose.yaml:122-123`), alleen lokaal.
- **Gevolg:** voor burgerlogins voldoet het ontwerp; voor beheer is er een lokale gebruiker. Daarom Deels.

### Criterium 2: publiek oppervlak bevat geen beheer

- **Geverifieerd:** er is geen beheer-UI; de enige beheerroute is `/actuator/modulestatus` op poort 8091, niet in een Service of Ingress ([uitleg securitymodel](../../hosting-en-configuratie/kubernetes/uitleg-securitymodel.md), "De actuator is nooit publiek"). `application.yml:8-35` zet `management.endpoints.access.default: none` en exposeert alleen `health` en `modulestatus`; `refresh` en `restart` zijn uit. `ManagementExposureGuard` laat de runtime niet starten zonder aparte beheerpoort of met `refresh`/`restart`/`*` in de exposure ([beheer-modulestatus](../../hosting-en-configuratie/beheer-modulestatus.md), "Een startfout").
- **Geverifieerd:** `RestEndpointAuthorizationIT` ontdekt dynamisch alle REST-routes via `RequestMappingHandlerMapping` en toetst dat beveiligde routes zonder sessie 401 geven en publieke routes niet. Nieuwe routes worden automatisch meegenomen. Dat is de helft van wat het epic vraagt (een test die faalt zodra een route niet is ingedeeld), maar de indeling is tweeledig (publiek of beveiligd), niet per component, en er is geen gepubliceerde routelijst gevonden.
- **Verschil met het epic:** het epic eist 404 (geen 403). Wij geven 401 voor niet-ingelogd (`BffSecurityConfigurer`: `HttpStatusServerEntryPoint(UNAUTHORIZED)`). Een onbekend host geeft wel een kale 404 (verificatierapport V16 5.1).
- **Geverifieerd:** `/graphql` staat op `permitAll` in de keten (`OauthSecurityAutoConfiguration.kt`, `authorizeExchange`); de autorisatie zit in de resolvers via de parameter `PortalAuthentication`, afgedwongen door ArchUnit-regels ([verificatierapport](../../compliance/asvs-5-verificatierapport-bff.md), V8 8.2.1). [ADR 0026](../adr/0026-least-functionality-in-een-gedeelde-runtime.md) (status *Voorgesteld*) zegt over de modulegate: "Een vergeten `require`-aanroep is een open endpoint"; de centrale gate (T22, #521) is volgens die ADR nog te bouwen. Of #521 inmiddels gebouwd is, heb ik niet vastgesteld.
- **Niet vast te stellen:** of de Keycloak-beheerconsole (hostnaam `admin`, master-realm) van de publieke broker publiek bereikbaar is; in de repository staat geen `KC_HOSTNAME_ADMIN` of ingressregel, alleen het advies "Beperk daarnaast de toegang tot de beheerconsole" ([keycloak](../../hosting-en-configuratie/keycloak.md), BSN in de Keycloak-database).

### Criterium 3: administratief oppervlak isoleerbaar

- **Geverifieerd:** eigen listener en poort voor de beheerroute, standaard 8091, afgedwongen (`application.yml:8-12`; `ManagementExposureGuard`; `ShippedConfigurationTest`). De managementpoort kent geen tenantresolutie (beheer-modulestatus, Beveiliging).
- **Niet vast te stellen:** eigen hostnaam voor de Keycloak-beheerconsole; en of de poort in een echte omgeving niet gerouteerd wordt (de chart legt geen NetworkPolicy op; "Wat bij jou ligt" in de uitleg securitymodel).

### Criterium 4: assume-breach-test

Aanname: een aanvaller heeft code-uitvoering in een backend-pod en dus de omgeving ervan (het hele Secret staat als omgeving in de container: [deployment-guide](../../hosting-en-configuratie/deployment-guide.md), sectie Sessiesleutel van de cel).

| Onderdeel van het criterium | Bevinding | Status |
|---|---|---|
| (a) beheerderssessie lezen of vervalsen | Er zijn geen beheerderssessies in de backend. Burgersessies van alle tenants van de cel staan in één Redis; de identiteit is AES-256-GCM-versleuteld met één sleutel per cel (ADR 0022, restrisico BSN). Wie Redis en de sleutel heeft, kan de identiteit lezen (ADR 0022 zegt dat zelf). Vervalsen van een sessie is **afgeleid** mogelijk met dezelfde twee middelen (GCM met sessie-ID en OIN als AAD, geen aparte serversignatuur); niet getest. | Deels |
| (b) beheerders- of IdP-geheimen lezen | De backend heeft geen Keycloak-admincredentials en geen `client_secret`; de client is vertrouwelijk, alleen standard flow, `private_key_jwt` ([keycloak](../../hosting-en-configuratie/keycloak.md), tabel Eén client per realm). Wel liggen de clientsleutels van alle tenants van de cel in de pod ([ADR 0021](../adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md): restrisico ASVS 13.3.2) en alle koppelingsgeheimen per tenant in hetzelfde Secret. | Deels |
| (c) beheerdersaccounts of rechten aanmaken | Geen admin-API-toegang vanuit de backend gevonden; de Keycloak-admin-API wordt alleen gebruikt door de mise-taken (`keycloak:workflows`, kcc) buiten de runtime. | Voldoet (geverifieerd voor de runtime; **niet vast te stellen** voor het platform) |

- **Niet gevonden:** een geautomatiseerde assume-breach-test of een threat model voor dit scenario in de repository. Het verificatierapport dekt het niet.

### Criterium 5: onafhankelijke sessies

- **Niet van toepassing voor admin:** er zijn geen administratieve sessies. Equivalente vraag: is een sessie van de ene tenant geldig bij een andere, en kan een cookie op een ander kanaal worden hergebruikt?
- **Geverifieerd:** sessiecookie `__Host-Http-NLP` (`BffNamen.kt:26`), `HttpOnly`, `Secure`, `Path=/`, geen `Domain`, `SameSite=Strict` (`BffAutoConfiguration.kt` rond 233-248); aparte flowcookie `__Host-nlp-flow` en CSRF-cookie `__Host-XSRF-TOKEN` (`BffNamen.kt:23,29`). Sessie-ID 256 bit (`BffRedisConfiguration.sessieIdGeneratorCustomizer`). De tenant is gebonden via de sessie-AAD (sessie-ID plus OIN) en het hostdomein ([ADR 0021](../adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) besluit 8).
- **Zwak:** één sessiesleutel voor alle tenants van de cel (deployment-guide); één Redis en één ACL-gebruiker per cel (`application.yml:42-43`, "Eén instantie per cel"). De Basic-authgegevens van de beheerpoort zijn los van sessies.

### Criterium 6: beschikbaarheidsisolatie

- **Geverifieerd:** zonder Redis kan niemand inloggen en zonder Keycloak ook niet; dat is vastgelegd als besluit ([ADR 0017](../adr/0017-vluchtige-state-toegestaan.md) besluit 3; [ADR 0021](../adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md): "De publieke ID-broker is een gedeelde afhankelijkheid van alle cellen (geaccepteerd risico)"). Een foute realm-wijziging of Keycloak-upgrade raakt het inloggen voor alle cellen.
- **Geverifieerd:** de beheerpoort van de backend is los van het publieke verkeer; het uitvallen van `/actuator/modulestatus` raakt niemand. De Keycloak-beheerfunctie (master-realm) draait in dezelfde instantie als de publieke broker voor zover de repository laat zien; een aparte private broker is ontwerp (ADR 0021; [Keycloak-realms](./multitenancy-keycloak-realms.md) 4.9) maar de realisatie is niet vast te stellen.
- **Niet gevonden:** een test die aantoont dat het uitschakelen van de beheer-IdP of beheerclient de publieke flows ongemoeid laat.
- Het epic neemt aan dat publieke authenticatie (DigiD) onafhankelijk van de beheer-IdP werkt. Bij ons is de IdP juist de publieke authenticatie; de vraag verschuift naar "valt de beheer-IdP weg zonder de publieke broker te raken".

### Criterium 7: geen stille cache-uitval

- **Geverifieerd:** de readiness-groep bevat `redis` en `clamav` (`application.yml:24-25`); Redis staat bewust niet in liveness (`application.yml:19-27`). Bij Redis-uitval geeft readiness 503 ([beheer-modulestatus](../../hosting-en-configuratie/beheer-modulestatus.md), Health-probes, Redis en ClamAV). `RedisTlsGuard` laat de runtime niet starten zonder TLS, host en wachtwoord bij `productie` of `acceptatie`.
- **Geverifieerd (afwezigheid):** in `EenmaligeOpslag.kt`, `OidcSessieRegister.kt`, `Limiet.kt` en `Sessie.kt` staat geen `onErrorResume` of `catch` die Redis-fouten inslikt (enige `onErrorResume` in `Sessie.kt` gaat over de ontbrekende tenantcontext). **Afgeleid:** de login-limieten, die in Redis tellen (`Limiet.kt`), falen dus gesloten bij een Redis-storing; niet apart getest.
- **Niet vast te stellen / open:** of een Redis-fout een logregel op foutniveau geeft; het geheugenalarm ontbreekt ([#785](https://github.com/pinkroccade/nl-portal/issues/785), met `noeviction` geeft een volle Redis fouten bij elke login).

### Criterium 8: gedocumenteerde referentie-deployment

- **Geverifieerd:** de Helm-documentatie onder `site/hosting-en-configuratie/kubernetes/` (o.a. `uitleg-securitymodel.md`, `referentie-infra-vereisten.md`, `referentie-secret-keys.md`) en de [deployment-guide](../../hosting-en-configuratie/deployment-guide.md) beschrijven componenten, poorten, secrets en egress per module.
- **Zwak (geverifieerd):** de chart maakt geen NetworkPolicy ("De chart legt geen netwerkbeleid op", uitleg securitymodel; geen template in `helm/nl-portal/templates/`); [arc42 hoofdstuk 11](../../architectuur/arc42/11-risicos-en-technische-schulden.md): "Geen productie-topologiedocument in déze repository"; er is geen beschrijving hoe de scheiding te verifiëren is. NetworkPolicy's staan als "niet geverifieerd" in het verificatierapport (Wat niet geverifieerd kon worden).

### Criterium 9: compatibiliteit

- **Geverifieerd:** [ADR 0012](../adr/0012-breaking-changes-tot-eerste-productie-release.md) staat breaking changes toe tot de eerste productie-release; ADR 0013 besluit 3: geen migratiepad omdat er nog geen productie-installaties zijn. Er bestaan wel upgradenotities (`site/hosting-en-configuratie/kubernetes/how-to-upgraden.md`, `scripts/check-upgrade-notes.mjs`), niet inhoudelijk getoetst.
- Voor ons is dit criterium dus geen eis. Als lezers erop wijzen, is het antwoord dat wij voor 1.0 bewust breken.

### Criterium 10: privacy by design

- **Sterk (geverifieerd):** geen eigen database ([ADR 0013](../adr/0013-stateless-backend-zonder-database.md)); vluchtige state met TTL, zonder back-up ([ADR 0017](../adr/0017-vluchtige-state-toegestaan.md) besluit 2); BSN alleen in userinfo, niet in ID-token of sessie-endpoint (ADR 0022; verificatierapport V14 14.2.1); identiteit in de sessie AES-256-GCM-versleuteld, AAD sessie-ID plus OIN (`SessieVersleuteling.kt`); beveiligingsevents bevatten nooit BSN of tokeninhoud en filteren tekens tegen log-injectie (`Beveiligingsgebeurtenis.kt`, `schoon()`); `io.lettuce`, `reactor.netty` en `org.springframework.security` staan vast op INFO omdat DEBUG cookies, tokens en BSN's zou loggen (`application.yml:60-67`); logs bevatten `oin` en `correlatieId` (`application.yml:90-99`, ECS-JSON).
- **Zwak (geverifieerd):** het BSN staat tot circa 36 uur in de Keycloak-database (`federated_identity`, sessierij); back-ups vallen niet onder de opruiming; de workflow `bsn-opruimen` moet na elke realm-import handmatig worden gedraaid, anders staat het BSN onbeperkt in de database ([keycloak](../../hosting-en-configuratie/keycloak.md), BSN in de Keycloak-database; [#797](https://github.com/pinkroccade/nl-portal/issues/797)). Keycloak-loginevents staan uit (`realm.json:32`), `adminEventsEnabled` aan (`realm.json:34`). Geen dataclassificatie per gegeven (verificatierapport 14.1.1: Deels).
- **Niet getoetst:** of logs van de modules (ZGW-clients, Haal Centraal) op INFO nooit BSN's bevatten; het rapport toetst de beveiligingsevents (16.2.5). Het scheiden van beheer- en publieke logs is niet van toepassing (één logstroom per pod, geen beheerlogs); er is geen componentveld, wel `oin`.

### Criterium 11: administratieve identiteitsflow los van publieke flows

- **Niet van toepassing in de backend:** de backend kent alleen de burgerflow: start `/oauth2/authorization/<OIN>`, callback `/login/oauth2/code/<OIN>`, logout `POST /logout`, back-channel logout `/api/public/backchannel-logout` (`BffNamen.kt:31-41`). Redirect-URI's zijn exact per tenantdomein en OIN (keycloak.md, tabel).
- **Ontwerp:** de beheerlogin is Keycloak-zijdig (private broker, federatie naar Entra ID) en de portal-runtime accepteert nooit tokens ervan; de runtime start niet als een issuer niet onder `KEYCLOAK_BROKER_URL` valt (`application.yml:83-84`; ADR 0021 besluit 7). Dit is geverifieerd als ontwerp en als opstartcontrole, niet als inrichting.
- **Niet vast te stellen:** of de private broker in de praktijk een aparte instantie is en of de console van de publieke broker publiek bereikbaar is.

### Criterium 12: cookie-attributen per doelgroep

- **Geverifieerd:** sessie- en CSRF-cookie `SameSite=Strict` (`BffAutoConfiguration.kt`, `BffSecurityConfigurer.kt`: `sameSite("Strict")`); de flowcookie is `Lax` omdat de callback cross-site is (`BffNamen.kt:22`). Dit is een tegenvoorbeeld op de redenering dat Strict niet kan zodra er gedeelde instellingen of inbedding zijn: een aparte flowcookie lost het op.
- **Kosten:** de login met het Strict-cookie is in Chromium en Firefox bewezen; in WebKit een verwachte mislukking over http ([#788](https://github.com/pinkroccade/nl-portal/issues/788)).
- **Niet vast te stellen:** de cookie-attributen van Keycloak zelf (geen configuratie in de repository gevonden).

## 3. Score per subissue

| # | Subissue | Score | Toelichting |
|---|---|---|---|
| 1 | Alleen federatieve authenticatie voor beheerders | Deels | Zie criterium 1; geen lokale accounts in de portal, wel Basic-auth op de beheerpoort; beheer van Keycloak buiten repo |
| 2 | Administratieve OIDC-flow isoleren | Niet van toepassing / Niet vast te stellen | Backend heeft geen beheer-OIDC; callbackpad is per tenant (`/login/oauth2/code/<OIN>`); scheiding van publieke en beheer-IdP is ontwerp |
| 3 | Routeoppervlak per component scheiden | Deels | Beheerpoort apart en afgedwongen; routetest bestaat maar zonder component-indeling en met 401; modulegate in de ADR nog voorgesteld |
| 4 | Sessies, cookies en signing secrets per component | Deels | Cookies goed; één sessiesleutel per cel voor alle tenants; geen tweede component om te scheiden |
| 5 | Cache-/sessieopslag per component; uitval zichtbaar | Deels | Uitval zichtbaar (voldoet); één Redis en één ACL-gebruiker per cel |
| 6 | Gescheiden databaserechten | Niet van toepassing (backend); Niet vast te stellen (Keycloak-database) | Geen database (ADR 0013); Keycloak heeft een eigen database buiten de repository; de Redis-ACL is één gebruiker |
| 7 | Achtergrondworkers als trustzone | Niet van toepassing | Geen workers in `backend/`; wel een Keycloak-workflow (`bsn-opruimen`) en een mise-taak met Keycloak-admintoegang buiten de runtime |
| 8 | Verificatie, logging per component, referentie-deployment | Deels | Zie hieronder |

**Subissue 8, detail.** Geverifieerd: ArchUnit-regels op het authenticatiepad (`AuthenticatiePadRules`), `ShippedConfigurationTest`, routetest `RestEndpointAuthorizationIT`, cross-tenant e2e (`TweeDemoTenantsAppTest`, e2e-scenario's; het rapport bestaat alleen per PR: [#800](https://github.com/pinkroccade/nl-portal/issues/800)). Logging heeft `oin`, `correlatieId` en een benoemde logger `nl.nlportal.beveiliging`. Niet gevonden: een loginventaris (16.1.1), Keycloak-loginevents (uit), een assume-breach-test, een componentveld in logs.

## 4. Normverwijzingen uit het epic

| Verwijzing in het epic | Bevestigd? | Bron en opmerking |
|---|---|---|
| OWASP ASVS 5.0 V6.3.3 | Ja, met kanttekening | Eisentekst op GitHub (`0x15-V6-Authentication.md`, tag `v5.0.0_release`): 6.3.3 is level 2 en vraagt meerfactorauthenticatie of een combinatie van enkelvoudige mechanismen; het L3-deel vraagt een hardware-gebonden factor die phishing weerstaat. Het gaat dus over authenticatie, niet over scheiding van componenten. Het epic noemt het bij "Referenties" zonder duiding; koppel het aan het IdP-MFA-punt (buiten scope). |
| ASVS "architectuurhoofdstuk" | Nee | In 5.0.0 is er geen apart architectuurhoofdstuk: de bestandenlijst toont V15 "Secure Coding and Architecture" naast V1 t/m V17. Wat V15 per eis vraagt, is niet gelezen. Gebruik "V15" of een expliciete eis in plaats van "architectuurhoofdstuk". |
| ASVS 8.4.2 (niet in het epic) | Ja | Level 3: beheerinterfaces moeten meerdere beveiligingslagen hebben; netwerklocatie of vertrouwd eindpunt kan het risico verlagen maar mag niet de enige grondslag zijn (`0x17-V8-Authorization.md`). Dit ondersteunt het epic beter dan 6.3.3, maar raakt ook ons (zie boomerang 3). |
| ASVS 8.4.1 | Ja | Level 2: cross-tenant-controles (zelfde bestand). |
| ISO/IEC 27002:2022 8.22 (netwerkscheiding), 8.25 (veilige ontwikkelcyclus), 8.27 (principes veilige systeemarchitectuur), 5.15 (toegangsbeheer) | Titels secundair bevestigd | Zoekresultaten van niet-ISO-bronnen (o.a. isms.online, mappings 2013 naar 2022) bevestigen de nummers en titels; de ISO-tekst en implementatierichtlijnen zelf zijn niet gelezen (ook niet in de [eerdere notitie](./multitenancy-bio-asvs-tenantscheiding.md), sectie 7). BIO2 wijst voor deze maatregelen naar ISO 27002 (daar geen overheidsmaatregel voor 8.25/8.26/8.28). |
| ISO 27002 8.2 en 8.5 | Niet bevestigd | Alleen 5.15 als anker van 8.2 t/m 8.5 gezien in een secundaire bron; de titels "bevoorrechte toegangsrechten" en "veilige authenticatie" zijn niet apart gecontroleerd. |
| NIST SP 800-218 (SSDF) PW.1 | Gedeeltelijk | De NIST-pagina bevestigde titel, datum (februari 2022) en doel van SP 800-218, niet de praktijken; de PDF was niet leesbaar. Via een mirror en NCCoE-pagina is de praktijktitel "Design Software to Meet Security Requirements and Mitigate Security Risks" gezien en PW.1.1 (v1.1) vraagt risicomodellering zoals threat modeling. Primaire tekst niet gelezen; de v1.2-formulering wijkt af. Noem de versie als u PW.1.1 aanhaalt. |
| BIO2 | Zie eerdere notitie | De verplichting ligt bij de gemeente, Pink valt eronder via inkoop ([multitenancy-bio-asvs-tenantscheiding](./multitenancy-bio-asvs-tenantscheiding.md), sectie 2). Niet opnieuw getoetst. |
| AVG art. 25 en 32 | Niet getoetst | Niet opnieuw gelezen. |

## 5. Wat een lezer ons kan voorhouden (boomerang)

Gerangschikt op waarschijnlijkheid keer pijn.

1. **Onze eigen documenten spreken elkaar tegen over het BSN in Redis.** [arc42 8.1](../../architectuur/arc42/08-dwarsdoorsnede-concepten.md) (tabel Bekende beperkingen: "BSN onversleuteld in de Redis-sessie; de AES-GCM uit ADR 0022 is niet gebouwd"), [arc42 11](../../architectuur/arc42/11-risicos-en-technische-schulden.md) (open punten) en [authentication-en-authorization.md](../../architectuur/authentication-en-authorization.md) (regel 79) zeggen "open"; code (`SessieVersleuteling.kt`), ADR 0022, deployment-guide en het verificatierapport zeggen "gebouwd en opgelost (#796)". De conformiteitstabel `normatieve-bronnen.md` (regel 83) zegt "Open, geen versleuteling". Een lezer die de verkeerde pagina leest, concludeert dat wij BSN's onversleuteld in Redis bewaren.
2. **"Netwerkscheiding is de primaire maatregel" is ook onze houding.** [beheer-modulestatus](../../hosting-en-configuratie/beheer-modulestatus.md): "Geen throttling in de applicatie ... De primaire maatregel is netwerkscheiding"; de chart levert geen NetworkPolicy; voor de Keycloak-console staat alleen "Beperk daarnaast de toegang". Het epic beschrijft die houding als onvoldoende op zichzelf.
3. **ASVS 8.4.2 (L3): netwerklocatie mag niet de enige grondslag zijn.** Onze beheerpoort is netwerkscheiding plus één Basic-auth-gebruiker met bcrypt-hash; geen "ongoing identity checks". Wij halen L3 8.4.2 niet; dat staat niet als afwijking in het verificatierapport (8.4.2 niet in de rijen gezien).
4. **Eén Redis, één sessiesleutel en één Secret met alle tenantgeheimen per cel.** [ADR 0021](../adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) noemt het zelf als restrisico (ASVS 13.3.2), en het verificatierapport noemt de HSM-backed secret store (13.3.1/13.3.3) "Niet geverifieerd". Eén RCE in een backend-pod geeft de clientsleutels, koppelingsgeheimen en de sessiesleutel van die cel. Een lezer zegt: "De zin in het epic over RCE, Redis en signing secret geldt ook voor jullie."
4b. **Geen assume-breach-test of threat model.** Niet gevonden; criterium 4 is voor ons niet aantoonbaar zonder broncode.
5. **Publieke beschikbaarheid hangt aan Keycloak en Redis.** ADR 0017 en ADR 0021 leggen dat als besluit vast. Uitgangspunt 3 van het epic ("publieke beschikbaarheid onafhankelijk van de administratie") is bij ons alleen waar voor de beheerpoort, niet voor de IdP.
6. **Least functionality en deny by default zijn bij ons nog voorstel.** [ADR 0026](../adr/0026-least-functionality-in-een-gedeelde-runtime.md) heeft status *Voorgesteld*, [ADR 0023](../adr/0023-architectuurprincipes-en-toetsing.md) ook (volgens de verwijzing in ADR 0026), en de ADR schrijft dat een vergeten gate-aanroep een open endpoint is. De route-indeling-met-falende-test die het epic vraagt, hebben wij maar half.
7. **BIO2 is "nog niet per control getoetst"** ([arc42 11](../../architectuur/arc42/11-risicos-en-technische-schulden.md)) en er is geen productietopologiedocument. Het epic eist dat anderen BIO2 kunnen aantonen en een referentie-deployment documenteren.
8. **Het verificatierapport telt 15 "Niet geverifieerd" en 4 "Voldoet niet"** van 108 rijen. Relevant voor dit epic: 7.4.5 (beheerder kan sessies beëindigen), 16.1.1 (loginventaris), 16.3.1 (Keycloak-loginevents uit), 6.3.3 L3 (vastgelegde afwijking, ADR 0022 besluit 12). Dat laatste staat in het epic als bron voor de beheerkant.
9. **Wij gebruiken een formulierensysteem zelf als publieke client.** [ADR 0024](../adr/0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md) (Restrisico's) zegt dat flows via een publieke client (zoals een formulierensysteem) ASVS L3 10.4.16 en 10.3.5 niet halen; de [deployment-guide](../../hosting-en-configuratie/deployment-guide.md) noemt het back-channel-logoutpad van die client "Niet geverifieerd". Wie het epic leest, kan dat als belang van Pink lezen.
10. **Eigen breaking changes (ADR 0012)** zijn tegenwicht tegen "standaard achterwaarts compatibel", als het epic ons als voorbeeld noemt.

## 6. Aanbevelingen

### 6.1 Aanpassen of afzwakken in het epic

| Formulering | Risico | Voorstel |
|---|---|---|
| "zonder de broncode te lezen" (acceptatiecriteria) | Wij zelf konden de meeste punten alleen met code en config beoordelen | "aan te tonen met een test of een gedocumenteerde controle" |
| Criterium 2: "404 (geen 403)" | Wij geven 401 voor niet-ingelogd; een strikte 404-eis maakt veel apps strijdig | "geen toegang en geen aanwijzing dat de route bestaat (bij voorkeur 404)" |
| "Infra-afscherming ... beschermt niet tegen compromittering" en de contrasterende kolom "Huidige situatie" | Geldt ook voor ons (boomerang 2 en 3) | Positioneer als "defense in depth", zonder vergelijkende uitspraken over andere projecten; verwijs naar ASVS 8.4.2 (verified) |
| Criterium 1 en subissue 1: "geen enkele lokale credential" | Ook beheerpoorten en bootstrap-admins van IdP's vallen eronder | Beperk tot "beheerders van de applicatie" |
| Criterium 9 en uitgangspunt 4 (achterwaarts compatibel) | Geen probleem voor het epic, wel voor ons als wij het als norm aanhalen | Niet als maatstaf voor anderen gebruiken |
| Criterium 10: "persoonsgegevens (waaronder BSN) komen niet in logs of caches" | Voor ons is BSN in Redis (versleuteld) en in Keycloak (tot ~36 uur) functioneel; een lezer vergelijkt | "niet leesbaar voor andere componenten of rollen; versleuteld of gepseudonimiseerd in opslag waar mogelijk" |
| "ISO 27002 ... 8.2 en 5.15 ... NIST SSDF PW.1 ... ASVS architectuurhoofdstuk" | Niet alle verwijzingen bevestigd (paragraaf 4) | Houd de **[te verifiëren]**-markering voor 8.2/8.5 en PW.1 (noem v1.1 of v1.2); vervang "architectuurhoofdstuk" door V15 of een eis; voeg 8.4.2 (L3) toe; V6.3.3 alleen voor MFA aanhalen |
| "BIO2 ... moeten kunnen aantonen" | Verplichting ligt bij de gemeente, niet bij de leverancier | "organisaties die ... gebruiken moeten kunnen aantonen" is correct; vermijd uitspraken dat een ander project BIO2 moet halen |
| Criterium 6 met DigiD "SAML- en OIDC-gebaseerd" bij uitgevallen IdP | Wij kunnen dit zelf niet aantonen en ons ontwerp zegt het tegenovergestelde | Formuleer als gevolg van de componentscheiding, niet als algemene eis aan IdP's |

### 6.2 Eigen gaten: dichten of als issue vastleggen vóór publicatie

1. **Documentdrift #796** rechtzetten (arc42 8.1, arc42 11, `authentication-en-authorization.md`, `normatieve-bronnen.md`): snelle, zichtbare winst. Via de subagent `docs-bijwerker`.
2. **Issue: beheerpoort met meer dan Basic-auth plus netwerk** (ASVS 8.4.2 L3) of een expliciete vastgelegde afwijking; en een NetworkPolicy-voorbeeld in de chart of een expliciete "buiten scope".
3. **Issue: assume-breach-analyse voor de cel** (threat model, restrisico's van één Redis, één sessiesleutel en één Secret; sleutelscheiding per tenant of een besluit waarom niet). Koppel aan ADR 0021 restrisico 13.3.2.
4. **Issue: routecomponentindeling** (publiek / sessie / beheer) als uitbreiding van `RestEndpointAuthorizationIT`, en de status van de centrale gate (#521) in ADR 0026 bijwerken of vastleggen.
5. **Issue: productietopologie en verificatiehandleiding** (arc42 7.4 en hosting): welke zones, welke poorten, hoe aantonen dat de beheerpoort onbereikbaar is.
6. **Issue: logging per component en Keycloak-events** (loginventaris 16.1.1, loginevents #801) en een foutmelding bij Redis-uitval toetsen.
7. **Beheer-IdP-realisatie** (private broker, console van de publieke broker, `KC_HOSTNAME_ADMIN`) bij het platformteam navragen en documenteren: nu "niet vast te stellen".
8. **ADR-statussen** (0023, 0026 *Voorgesteld*) afronden of de epic-tekst niet tegen "besloten" principes laten lezen.

Aanbevolen volgorde: 1 vóór publicatie; 2, 3 en 7 als issues aanmaken (of de antwoorden paraat hebben); 4 tot 6 hoeft niet vooraf maar dan wel als bekende punten.

## 7. Niet geverifieerd en open punten

- Alle punten onder "Niet vast te stellen" hierboven: Keycloak-beheerconsole en private broker, NetworkPolicy en ingress in een echte omgeving, cloud gateway, secret store (HSM), Keycloak-cookie-attributen.
- Of de centrale modulegate (#521) inmiddels gebouwd is; of de logregels van de modules nooit BSN bevatten.
- Het epic is niet tegen de externe applicatie getoetst; alle **[te verifiëren]**-punten over die applicatie blijven open.
- ISO 27002-tekst, SSDF-primaire tekst, ASVS V15-inhoud en AVG art. 25/32 zijn niet gelezen.
- Regelnummers: waar geen regelnummer staat, is de klasse of methode gelezen maar het nummer niet vastgelegd. Er is niets uitgevoerd of getest.
