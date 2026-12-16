# Assume breach: impactanalyse van de bestaande code

Geraadpleegd op: 2026-12-17, op commit `910e729a3` (main). Onderzoek voor [#1240](https://github.com/pinkroccade/nl-portal/issues/1240), onderdeel van epic [#1238](https://github.com/pinkroccade/nl-portal/issues/1238). Het onderzoek voedt het backlog; het besluit niets en wijzigt geen code.

## Vraag

Principe P-18 ([principes.md](../../architectuur/principes.md#p-18-ga-uit-van-een-inbreuk), [ADR 0032](../adr/0032-assume-breach-als-aanvulling-op-asvs.md)) gaat uit van vijf aangenomen inbreuken en stelt per scenario drie vragen: **beperken** (blast radius: tenants, gegevens, rechten), **ontdekken** (signaal zonder persoonsgegevens, P-05) en **herstellen** (toegang intrekken, geheimen roteren zonder herdeploy van alle tenants). Wat doet de applicatie nu, en waar zitten de gaten?

Het principe geldt bij nieuw werk en refactoring. Dit onderzoek is dus een inzichtskaart, geen opdracht tot herbouw. Wat ASVS al afdekt staat in het [verificatierapport BFF](../../compliance/asvs-5-verificatierapport-bff.md) en wordt hier niet herhaald, alleen aangehaald.

Lezen: **Geverifieerd** = in de genoemde bron gelezen (bestand en regel op de genoemde commit). **Niet geverifieerd** = niet gelezen of niet te lezen vanuit de repo (hosting, clusterinrichting, runtime-gedrag). Er is niets uitgevoerd of gedraaid; alle bevindingen komen uit het lezen van code, chart, workflows en documentatie.

## Samenvatting

- **Beperken is het sterkst.** Een cel (ADR 0021) begrenst de schade tot de tenants van die cel, de sessie-identiteit is per sessie en tenant versleuteld (AAD), de pod draait read-only, zonder API-token en zonder privileges. Supply chain is ruim boven gemiddeld: gepinde actions, digest-gepinde basisimages, ondertekende images met SBOM-attestatie, gecontroleerde Gradle-afhankelijkheden.
- **Ontdekken is het zwakst.** Beveiligingsevents bestaan (vaste woordenschat, zonder BSN), maar zijn alleen een logregel zonder teller of alarm in de code. Keycloak-loginevents staan uit. Er is geen signaal voor een afwijkend lees- of schrijfpatroon in Redis of voor een gelekt geheim.
- **Herstellen kost een herstart of een handmatige ingreep.** Alle geheimen komen als omgevingsvariabele of bestand bij het opstarten binnen; een rotatie vraagt een rollende herstart van de cel (`secretVersion`). Er is geen beheerfunctie om sessies van één tenant of burger in te trekken (ASVS 7.4.5 al "niet geverifieerd").
- **De grootste enkelvoudige blast radius** is de gedeelde pod-omgeving: de hele Secret gaat via `envFrom` in elke pod van de cel, dus een overgenomen pod ziet alle tenantgeheimen van de cel, plus de gedeelde sessiesleutel en het Redis-wachtwoord. Dat is door ADR 0021 bewust gekozen (cel = grens); het onderzoek brengt wel in kaart wat er dan *niet* meer tussen zit.
- Tien gaten zijn uitgewerkt als voorstel voor kleine, afzonderlijke issues (hoofdstuk 7): 2 hoog, 6 midden, 2 laag. Geen ervan vraagt een herbouw.

## 1. Scenario 1: overgenomen backend-pod

Aanname: een aanvaller heeft code-uitvoering in één backend-pod van een cel.

### Beperken

| Bevinding | Bron | Status |
|---|---|---|
| Pod draait als non-root, read-only root filesystem, geen privilege escalation, seccomp, capabilities gedropt. | `helm/nl-portal/values.yaml:165-174` (backend), `:229-238` (frontend); gebruikt in `templates/deployment-backend.yaml:41-42,51-52` | Geverifieerd |
| Geen Kubernetes-API-token in de pod. | `values.yaml:22` (`automountServiceAccountToken: false`), `templates/serviceaccount.yaml` | Geverifieerd |
| Het actuator-endpoint staat op een aparte poort en komt niet in de Service. | `templates/deployment-backend.yaml:57-60`; `ManagementExposureGuard` weigert een andere inrichting | Geverifieerd |
| **De hele Secret gaat via `envFrom` de pod in**: alle tenantgeheimen (`NL_PORTAL_GEHEIMEN_<OIN>_<NAAM>`), het Redis-wachtwoord en de sessiesleutel van de cel. Het chart-commentaar noemt dit zelf. | `templates/deployment-backend.yaml:64-66`; `GeheimenBron.kt:35-42` leest ze uit de omgeving | Geverifieerd |
| Clientsleutels (`private_key_jwt`) staan als bestanden per tenant onder `/etc/nl-portal/sleutels/<OIN>/`, alleen-lezen gemount. Een tenant kan niet naar een map van een andere tenant verwijzen (symlink of `..`), maar in de pod zijn alle mappen van de cel leesbaar. | `templates/deployment-backend.yaml:128-130,145-155`; `ClientSleutelBestand.kt:49-72` | Geverifieerd (het afdwingen is runtimelogica; het fysieke bereik is aan de mount) |
| Sessie-identiteit (BSN, KvK) staat versleuteld in Redis: AES-256-GCM, willekeurige nonce, AAD = sessie-ID plus OIN. Een aanvaller met alleen Redis-leestoegang heeft er niets aan; **een aanvaller in de pod heeft de sleutel en kan dus alle sessies van de cel ontsleutelen**. | `SessieVersleuteling.kt:30-70`; sleutel via `deployment-backend.yaml:85-93` | Geverifieerd |
| Egress: de chart maakt geen NetworkPolicy; die hoort in de base-chart van de beheerder. Of er egress-filtering is, is hier niet te zien. | `helm/nl-portal/README.md:20`; `site/hosting-en-configuratie/kubernetes/how-to-base-chart.md:41,48` | Geverifieerd dat de chart er geen heeft; **niet geverifieerd** of de beheerder hem inricht |
| Eén Redis-gebruiker per cel in de chart (`backend.redis.username`). ADR 0022 noemt een Redis-ACL per tenant. In code en chart is geen per-tenant ACL te vinden; sleutels dragen wel de OIN (`nlp:sid-uit:<OIN>:<sid>`, `nlp:logout-jti:<OIN>:<jti>`), maar dat is naamgeving, geen toegangsbeperking. | `values.yaml:82-89`; `OidcSessieRegister.kt:49`; `BackchannelLogout.kt:207`; ADR 0022 regel 146, 165 | Geverifieerd dat de code geen ACL afdwingt; **niet geverifieerd** of hosting dat doet |

**Gat 1-A (hoog):** binnen een cel is er geen scheiding meer tussen tenants zodra één pod valt: geheimen, clientsleutels en de sessiesleutel zijn voor elke pod van de cel zichtbaar. Dat is het ontwerp van ADR 0021 (cel = grens) en geen fout, maar het is de reden dat een kleinere cel of een eigen cel voor een gevoelige tenant het enige middel is. Het onderzoek ziet geen kleine code-oplossing; het gat is een inrichtingsvraag (celgrootte, eigen cel bij hogere eisen) en hoort in een bestaande ADR-discussie, niet in een issue. Het staat hier voor volledigheid.

**Gat 1-B (midden):** de chart levert geen NetworkPolicy en geen referentie ervoor mee (de egress per module staat wel beschreven in de infra-vereisten). Een overgenomen pod kan daardoor, tenzij de base-chart het blokkeert, naar elk intern adres en naar internet. Voorstel: een voorbeeld-NetworkPolicy in `helm/nl-portal/ci/` of de how-to met een geteste default-deny.

### Ontdekken

| Bevinding | Bron | Status |
|---|---|---|
| Beveiligingsevents: vaste woordenschat (12 types, 27 redenen plus `geen`), OIN, actor (`iss`, `sub`), correlatie-ID, nooit BSN of tokeninhoud, log-injectie gesaneerd. | `Beveiligingsgebeurtenis.kt:26-112` | Geverifieerd |
| De events zijn een `logger.warn`-regel (logger `nl.nlportal.beveiliging`). **Er is geen teller of meter per eventtype**; wie wil alarmeren moet op logregels filteren. | `Beveiligingsgebeurtenis.kt:98-112`; `MeterRegistry` komt in `bff-authentication` alleen voor in `RedisGeheugenMeting.kt` | Geverifieerd (grep op `MeterRegistry` in `bff-authentication` en `core`; ook `KoppelingBewaker/Client/Register` in `core`, niet voor beveiliging) |
| Redisgeheugen is wel een gauge (voorkomt dat een volle store inloggen blokkeert). | `RedisGeheugenMeting.kt:44` | Geverifieerd |
| Een aanvaller die code uitvoert kan zelf geen beveiligingsevent oproepen dat een ongewone toegang tot geheimen of sleutelbestanden meldt. Er is geen detectie van "pod leest sleutelmap buiten opstart". | n.v.t. | Geverifieerd dat het niet in de code zit; runtime-detectie (Falco e.d.) is **niet geverifieerd** |

**Gat 1-C (midden):** beveiligingsevents als meter. Een teller per `GebeurtenisType` en `Reden`, met alleen OIN als label, laat een platform alarmeren zonder logs te parsen (P-05: geen persoonsgegevens in labels; de OIN is geen persoonsgegeven).

### Herstellen

| Bevinding | Bron | Status |
|---|---|---|
| Een pod vervangen is de enige weg: het pod-oppervlak is zonder state, sessies leven in Redis (ADR 0013). | `helm/nl-portal/README.md`, `values.yaml:41` | Geverifieerd |
| Na een overname zijn alle geheimen van de cel verbrand. Rotatie per geheim: zie scenario 3. Rotatie van de sessiesleutel: de sleutelring ondersteunt een nieuwe actieve sleutel naast een leesbare oude (`versie`-byte), maar "alleen lezen" betekent dat een gestolen oude sleutel de bestaande sessies blijft ontsleutelen tot ze verlopen. Sessies *ongeldig maken* kan alleen door de sleutel uit de ring te halen (dan is iedereen uitgelogd) of Redis te legen. | `SessieVersleuteling.kt:34-59,114-138` | Geverifieerd |

**Gat 1-D (laag):** een gedocumenteerd "pod overgenomen"-draaiboek ontbreekt (volgorde: isoleren, geheimen roteren, sleutelring vernieuwen met oude sleutel eruit, sessiestore legen, tenants informeren). De onderdelen bestaan; de volgorde staat nergens.

## 2. Scenario 2: gestolen sessie van een burger

Aanname: een aanvaller heeft het sessiecookie of de inlog van één burger.

### Beperken

ASVS dekt dit grotendeels en wordt niet herhaald: cookie `__Host-Http-`, `HttpOnly`, `Secure`, `SameSite=Strict` (`BffAutoConfiguration.kt:233-243`), sessie-ID van 256 bit (`BffRedisConfiguration.kt:47-50`), inactiviteits- en absolute timeout per tenant (`Sessie.kt:166-170`; `BffFilters.kt:228-243`; ASVS 7.3.1 en 7.3.2 "Voldoet"), tenantbinding van de sessie (`opgeslagenTenant != oin.value` geeft `Reden.TENANT`, `BffFilters.kt:232`), identiteit alleen in de sessie en versleuteld (`Sessie.kt:150`). Een gestolen cookie werkt dus alleen op de tenant-host waar hij hoort, binnen de tenanttimeouts.

Wat hier nog openstaat:

| Bevinding | Bron | Status |
|---|---|---|
| De sessie is niet gebonden aan IP of user-agent; wie het cookie heeft, is de burger. Een binding is lastig (mobiele netwerken) en niet door ASVS L2 geëist. | geen treffer voor user-agent of IP-binding in `Sessie.kt` en `BffFilters.kt` (grep) | Geverifieerd dat de binding ontbreekt; de afweging is aan de architect |
| Per sessie is de blast radius één burger voor de lopende looptijd; de maximale duur is de absolute timeout van de tenant. Hoe lang die staat is tenantconfiguratie (niet nagekeken per tenant). | `Sessie.kt:166-170` | Geverifieerd (mechanisme); **niet geverifieerd** (geconfigureerde waarden) |
| Gevoelige acties (bijv. een betaling of wijziging) vragen geen herauthenticatie of step-up. Welke acties dat vragen is niet in de BFF-laag te zien. | n.v.t. | **Niet geverifieerd** (module- en frontendlaag niet doorgelopen) |

### Ontdekken

Een geweigerde sessie levert een event (`SESSIE_VERLOPEN`, `SESSIE_TENANT_MISMATCH`, `SESSIE_PROTOCOL`; `Beveiligingsgebeurtenis.kt:31-34`). Een *geslaagd* hergebruik van een gestolen cookie levert geen signaal op: er is geen detectie van gelijktijdig gebruik vanaf twee herkomsten of van een plotselinge herkomstwissel. Het herkomst-IP wordt wel bepaald (`HerkomstIp.kt`, voor de limiet), maar niet bij de sessie bewaard.

**Gat 2-A (laag):** geen detectie van sessiegebruik vanaf een andere herkomst. Voorstel: eerst alleen *tellen* (hash van /24 en user-agent in de sessie, event bij wijziging, geen blokkade), zodat er een signaal is zonder dat echte burgers worden afgewezen. Alleen oppakken als `HerkomstIp` of de sessie toch wordt aangeraakt.

### Herstellen

| Bevinding | Bron | Status |
|---|---|---|
| Eén sessie intrekken kan via back-channel logout van Keycloak (verwijdert alle portaalsessies bij de `sid` en zet een tombstone voor races). Dat vraagt dat Keycloak de burgersessie beëindigt. | `BackchannelLogout.kt:194-235`, `BffFilters.kt:238-242`; ASVS-rapport 7.4.1 | Geverifieerd |
| **Er is geen beheerfunctie om sessies van een burger of tenant in te trekken.** Operationeel kan het via Keycloak (admin-console) of door Redis-sleutels te verwijderen. | ASVS-rapport `asvs-5-verificatierapport-bff.md:187` (7.4.5 "Niet geverifieerd, geen beheerfunctie gevonden"); grep op `intrek|revoke|beeindigAlle` in `bff-authentication` en `core` levert niets | Geverifieerd |
| Back-channel logout is best effort (aflevering niet gegarandeerd); de tombstone vangt een gemiste verwijdering op, maar alleen voor sessies waarvan de `sid` bekend is. | ASVS-rapport:184; `BffFilters.kt:238-242` | Geverifieerd |

**Gat 2-B (hoog):** geen kill-switch voor sessies per tenant of per burger. Bij een bekende diefstal of een lek bij de IdP is de enige weg een handmatige ingreep in Redis (vaak zonder zicht op de sleutels van één tenant, omdat Redis niet per tenant is afgeschermd) of Keycloak. Voorstel (klein): een tombstone-mechanisme per tenant, `nlp:tenant-sessies-ongeldig:<OIN>` met een tijdstempel; `SessieBewakingFilter` weigert elke sessie die vóór dat tijdstip is aangemaakt (`aangemaakt` staat al in de sessie, `BffFilters.kt:229`). Zo is een hele tenant in één Redis-`SET` uitgelogd zonder herdeploy. De aanroep zelf (een beheerpoort met `beheer`-basic-auth bestaat al voor `modulestatus`: `values.yaml:93-97`) is een tweede stap.

## 3. Scenario 3: gelekt tenantgeheim of tenantconfiguratie

Aanname: één tenantgeheim (een API-sleutel, een `private_key_jwt`-sleutel) of het tenantbestand van één tenant lekt.

### Beperken

| Bevinding | Bron | Status |
|---|---|---|
| Het tenantbestand bevat geen geheimen; een geheim is een `GeheimVerwijzing` (naam), opgelost via de omgeving. Credentials die geen verwijzing zijn, zijn niet-erfbaar en vallen op bij de loader. | `TenantModel.kt:126,151,178-179`; `GeheimenBron.kt:24-42`; tenantbestanden in een ConfigMap (`templates/configmap-tenants.yaml`) | Geverifieerd |
| Tenantconfiguratie is per tenant gescheiden en gevalideerd bij het opstarten (`TenantFileLoader`, `TenantValidatorCli`); een foutieve tenant breekt de start. | `TenantFileLoader.kt:160-230` | Geverifieerd |
| Een clientsleutel wordt per tenant gecontroleerd: PS256, minstens 3072 bit, een `kid`; dezelfde sleutel of `kid` bij twee tenants laat de runtime niet starten. Een gelekte sleutel van tenant A werkt dus niet voor tenant B. | `ClientSleutelBestand.kt:40-90`; `TenantClientRegistraties.kt:52-62` | Geverifieerd |
| Een gelekt `private_key_jwt`-sleutel is bruikbaar naar de IdP van de eigen tenant. Of de Keycloak-client daarnaast beperkt is (bijvoorbeeld IP-restrictie of kortlevende assertions) is niet in de repo te zien. | `keycloak/realm-template/realm.json:47-48` (`client-jwt`, geen publieke client) | Geverifieerd (type client); **niet geverifieerd** (verdere beperkingen) |

### Ontdekken

Een misbruikte clientsleutel ziet de backend zelf niet: de assertions worden door de IdP gevalideerd. Het signaal ligt bij Keycloak (login- en tokenverzoeken van de client). In het realm-template staan **gewone loginevents uit** (`realm.json:32-33`, `eventsEnabled: false`, `eventsListeners: []`), alleen admin-events aan (`:34`). Dit is al bekend als [#801](https://github.com/pinkroccade/nl-portal/issues/801) (ASVS-rapport:282). Voor een gelekt koppelingsgeheim (een API-sleutel naar een bron) is er geen enkel signaal aan onze kant: de bron ziet het, wij niet. Een uitgaand verzoek dat de bron weigert met 401 wordt wel afgehandeld (zie het onderzoek over het foutcontract), maar niet als beveiligingsevent geteld.

**Gat 3-A (midden):** geen beveiligingsmeter voor weigeringen door bronnen (401 of 403 van een koppeling). Een gelekte of ingetrokken sleutel valt anders alleen op als een inwoner klaagt. Samen te nemen met 1-C.

**Gat 3-B (midden):** Keycloak-loginevents staan standaard uit in het realm-template (bestaand, #801). Aanbeveling blijft: aanzetten met een listener die geen persoonsgegevens bewaart (P-05) en bewaartermijn.

### Herstellen

| Bevinding | Bron | Status |
|---|---|---|
| Geheimen en tenantbestanden worden bij het opstarten gelezen; in de loader en `TenantClientRegistraties` staat geen herlaadpad. | `TenantClientRegistraties.kt:52-62` (bouw bij start); grep op `reload|watch|refresh|herlaad` in `TenantDirectory`, `TenantFileLoader` en `TenancyAutoConfiguration` levert niets | Geverifieerd |
| Een rotatie in de secret store werkt daarom pas na een herstart van de cel: `backend.secretVersion` verhogen (of een reloader) geeft een rollende herstart. Dat geldt voor de hele cel, dus voor alle tenants ervan, ook als maar één geheim is geroteerd. | `templates/deployment-backend.yaml:26-28`; `values.yaml:66-68`; `site/hosting-en-configuratie/kubernetes/how-to-beproeving.md:24` | Geverifieerd |
| De clientsleutel van een tenant roteren is gedocumenteerd (twee publieke sleutels tegelijk in het realm-template, backend rollend herstarten). Het document zegt zelf: niet beproefd, geen mise-taak. | `site/hosting-en-configuratie/keycloak.md:72-94` | Geverifieerd (document); de procedure is **niet beproefd** |
| Eén tenant intrekken zonder de anderen te raken: een tenant uit de lijst halen vraagt ook een herstart van de cel. | zelfde als hierboven | Geverifieerd (afgeleid) |

**Gat 3-C (midden):** een geroteerd geheim raakt de hele cel (rollende herstart). Een herstart is veilig bij ≥2 replica's, maar het geeft bij elke rotatie een korte periode met oude en nieuwe pods naast elkaar en het kost de canary-volgorde. Een herlaadpad per tenant (bestand en geheim herlezen bij een signaal) is een grotere ingreep; **voorstel: niet nu**, wel de rotatie als geoefende, gemeten procedure (zie 3-D).

**Gat 3-D (laag):** geen mise-taak of proef voor de rotatie van een clientsleutel of sessiesleutel; het keycloak.md zegt dat zelf. Voorstel: een rotatietest in de smoke-stack (`_smoke-stack.yml`) of een mise-taak die het twee-sleutelsproces draait.

## 4. Scenario 4: besmette afhankelijkheid of image (supply chain)

Aanname: een afhankelijkheid, een basisimage of een CI-actie bevat kwaadaardige code.

### Beperken

Dit is het sterkste scenario. Geverifieerd:

| Maatregel | Bron |
|---|---|
| Elke `uses:` in `.github/workflows/*.yml` staat op een volledige commit-SHA (geen treffer voor een niet-gepinde `uses:`). | grep over alle workflows |
| Basisimages op digest: `eclipse-temurin` en `alpine` in `backend/Dockerfile:11,17,24`; Keycloak op `${KEYCLOAK_DIGEST}` in `keycloak/Dockerfile:13,36`. Chart ondersteunt `image.digest`. | `values.yaml:47-49,191-192` |
| Gradle-afhankelijkheden met checksums (`verification-metadata.xml`, handmatig bijgewerkt na elke bump, AGENTS.md). | `backend/gradle/verification-metadata.xml` |
| pnpm met `minimumReleaseAge: 1440` (een verse release wacht 24 uur). | `frontend/pnpm-workspace.yaml:15` |
| Image: provenance (SLSA, `mode=max`) per platform gecontroleerd, `cosign sign` op de digest, SBOM (Syft) als attestatie, verificatie op de digest. | `_build-app-image.yml:56-112` |
| Promotie checkt handtekening en SBOM-attestatie eerst, scant dan op kwetsbaarheden met een verse database, en weigert een digest die niet uit onze pijplijn komt. `x.y.z` is onveranderlijk. | `promote.yml:4-8,96-125` |
| Workflows draaien met `permissions: contents: read` als standaard. | `ci.yml:21-22` |
| Secret-scan (gitleaks) over werkboom en historie. | `secret-scan.yml:38-47` |

**Niet geverifieerd:** of de cluster de cosign-handtekening bij het uitrollen afdwingt (admission-controller); dat is hosting. De pijplijn controleert bij de promotie, maar een image dat buiten de pijplijn om in het cluster komt, valt hier buiten.

**Gat 4-A (laag):** `alpine:latest@sha256:…` in `backend/Dockerfile:17` (`build-ci`) is op digest gepind, maar de tag `latest` laat een Renovate-bump niet op versie herkennen. Het is een bouwstage, niet het runtime-image; laag risico, maar een versie-tag maakt de update leesbaar. (Of Renovate hem oppakt is niet nagekeken.)

### Ontdekken

Kwetsbaarheden in bekende componenten worden gevonden door de scans (dependency-check, frontend-vulnerability-scan, de scan bij promotie). Wat ontbreekt is *runtime*-detectie van een besmette afhankelijkheid die zich nog niet in een CVE-database bevindt (uitgaand verkeer naar onverwachte hosts, nieuw proces). Dat is geen applicatietaak; het hoort bij de egress-inrichting (gat 1-B) en bij hosting.

### Herstellen

Een besmette release terugdraaien kan door de oude digest uit te rollen: `x.y.z` is onveranderlijk en de promotie is op digest, dus de vorige release is exact reproduceerbaar (`promote.yml:8`). Een besmette *versie* van een afhankelijkheid wordt vervangen via een nieuwe bump; er is **geen beschreven spoedprocedure** (een besmette Gradle-afhankelijkheid met de verificatie-metadata in orde brengen, de snelste weg naar een gepatchte `x.y.z`).

**Gat 4-B (laag):** een korte spoedprocedure "besmette afhankelijkheid": welke gates mogen versneld, hoe de verification-metadata wordt bijgewerkt, hoe tenants worden geïnformeerd. De onderdelen bestaan in `site/development/workflows/security.md` en `dependency-updates.md`; of een lopende besmetting daar wordt behandeld is **niet geverifieerd**.

## 5. Scenario 5: overgenomen buurcomponent

### 5a. Keycloak

Aanname: een aanvaller beheert Keycloak (of een realm) van één gemeente.

**Beperken.** De backend vertrouwt per tenant één issuer, die onder `keycloakBrokerUrl` moet vallen (`values.yaml:74-75`, ADR 0022); een token van een andere issuer wordt geweigerd (`GebeurtenisType.ISSUER_GEWEIGERD`). Een aanvaller met Keycloak-beheer kan zich echter voordoen als *elke* burger van die tenant (ID-token met willekeurig `sub` en BSN), maar niet als een burger van een andere tenant: de sessie is aan de tenant gebonden, de AAD bevat de OIN. De code kent een weigering van een BSN in het ID-token (`Reden.BSN_IN_ID_TOKEN`, `Beveiligingsgebeurtenis.kt`). Hoe het BSN dan wel wordt bepaald en of een Keycloak-beheerder dat kan sturen is niet gevolgd: **niet geverifieerd**.

De Keycloak-image is op digest gepind en het realm heeft brute-force-bescherming (`realm.json:14`), accesstokens van 120 s (`:23`) en een `client-jwt`-client (`:47-48`). Keycloak-beheerders zijn niet in beeld in deze repo.

**Ontdekken.** Loginevents staan uit (`realm.json:32`), admin-events aan (`:34`). Zie 3-B.

**Herstellen.** Een overgenomen realm vraagt het roteren van de clientsleutel van die tenant (zie 3, 3-D), het intrekken van alle sessies van de tenant (gat 2-B) en het opnieuw uitgeven van de realm vanuit het realm-template ("realm as code": `site/development/research/multitenancy-realm-as-code.md`). Dat laatste is een sterk punt: een overgenomen realm is reproduceerbaar op te bouwen. Of de realm-export en de herstelprocedure zijn geoefend, is **niet geverifieerd**.

### 5b. Cloud gateway

Aanname: de gateway voor uitgaand verkeer (mTLS per gemeente) is overgenomen. De app gebruikt zelf geen clientcertificaten voor uitgaand verkeer; de gateway doet de mTLS per gemeente (projectbesluit, niet in code te verifiëren).

**Beperken.** Een overgenomen gateway ziet al het uitgaande verkeer en kan het wijzigen of onderscheppen. De app voegt per koppeling een tenantafhankelijk geheim of token toe (`TenantModuleConfiguratie.kt:30-51`); die gaan dus over de gateway. Wat de app doet is `KoppelingWebClientFactory`: de verbinding vertrouwt de gateway, niet de bron achter de gateway. De mate waarin verkeer tussen app en gateway versleuteld is, is hosting en **niet geverifieerd**.

**Ontdekken en herstellen.** De app kan een gewijzigd antwoord van de bron niet van een gewijzigd antwoord van de gateway onderscheiden; er is geen handtekening op bronantwoorden. Herstel is het vervangen van de gateway en het roteren van alle koppelingsgeheimen van de cellen die erdoor gaan (scenario 3).

**Gat 5-A (midden):** geen beschrijving van wat de applicatie veronderstelt van de gateway (alleen mTLS-terminatie, of ook een allowlist per tenant). Als een tenant-A-verzoek via de gateway bij tenant-B-bron kan uitkomen, bepaalt de gateway de scheiding. Voorstel: dit vastleggen als eis in de infra-vereisten (`site/hosting-en-configuratie/kubernetes/referentie-infra-vereisten.md`).

### 5c. Redis

Aanname: Redis is overgenomen (lees- en schrijftoegang).

**Beperken.** Sessie-identiteit is versleuteld met AAD op sessie en tenant (`SessieVersleuteling.kt`); lezen levert alleen ciphertext en verwijzingen (`sid`, OIN) op. Elke ontsleuteling faalt gesloten (null, "geen sessie"). Een aanvaller met *schrijf*toegang kan sessies verwijderen (DoS), en kan een eigen sessie maken, maar niet de identiteit daarin maken zonder de sleutel. Hij kan wel een reeds versleutelde waarde van sessie X niet naar sessie Y kopiëren (AAD). Een aanvaller kan wel een tombstone zetten (`nlp:sid-uit:…`) en zo een burger uitloggen, en `nlp:logout-jti:…` vooraf vullen waardoor een echte logout een replay lijkt (denial of service op uitloggen).
Redis wordt buiten productie ook zonder TLS of wachtwoord toegestaan; in `productie` en `acceptatie` weigert de runtime dat (`RedisTlsGuard.kt`, de uitzondering `tls-verplicht=false` logt een waarschuwing).

**Ontdekken.** Er is een geheugengauge (`RedisGeheugenMeting.kt:44`) maar geen signaal voor onverwachte sleutels of een plotseling groot aantal tombstones.

**Herstellen.** Redis legen logt iedereen uit en is veilig (state is vervangbaar; ADR 0013); de sleutelring hoeft niet te veranderen als alleen Redis valt.

**Gat 5-B (midden):** Redis kent in de chart één gebruiker per cel; er is geen per-tenant ACL of key-pattern-beperking (ADR 0022 noemt die wel, regel 146). Voor een cel met meerdere tenants maakt dat een overgenomen Redis een cel-brede, niet tenant-brede, schade. Dat past bij de celgrens, maar het is geen aparte laag. Voorstel: in de infra-vereisten opnemen dat Redis per cel een eigen instantie of eigen ACL-gebruiker is, niet gedeeld tussen cellen (niet geverifieerd of dat nu zo is).

## 6. Wat dit onderzoek niet heeft gedaan

- Geen runtime-test: niets gedraaid, geen cluster, Keycloak of Redis bevraagd.
- Het BSN-pad (PreAutorisatie, claim-mapping in `keycloak/provider`) is niet regel voor regel gevolgd.
- Geen controle op de geconfigureerde tenantwaarden (sessieduur) of op de hosting (NetworkPolicy, admission, Redis-ACL, logretentie).
- De module- en frontendlaag zijn niet doorgelopen (herauthenticatie bij gevoelige acties; geen sessiedata in `localStorage`).
- ASVS-eisen die al zijn getoetst zijn niet overgedaan.

## 7. Voorstel voor kleine issues

Allemaal klein, afzonderlijk en op te pakken wanneer de betreffende code toch wordt aangeraakt (ADR 0032, punt 4). Nog niet aangemaakt; voorgelegd aan de architect.

| # | Titel | Scenario | Ernst | Wanneer oppakken |
|---|---|---|---|---|
| 1 | Sessies van een tenant in één keer ongeldig kunnen maken (tombstone per tenant, `aangemaakt` toetsen in `SessieBewakingFilter`) | 2, 5a | Hoog | Bij de eerstvolgende wijziging aan `BffFilters.kt` of `OidcSessieRegister.kt`; sluit aan op ASVS 7.4.5 |
| 2 | Draaiboek "pod of cel overgenomen": volgorde van isoleren, roteren, sleutelring, sessiestore legen | 1, 3 | Hoog | Documentatie; geen codeaanraking nodig |
| 3 | Beveiligingsevents als meter (teller per type en reden, label OIN) | 1, 2, 3 | Midden | Bij een wijziging aan `Beveiligingsgebeurtenis.kt` |
| 4 | Meter voor weigeringen door bronnen (401 en 403 van een koppeling) als beveiligingssignaal | 3, 5b | Midden | Bij een wijziging in `KoppelingClient` (epic #1136) |
| 5 | Keycloak-loginevents aanzetten zonder persoonsgegevens (bestaand [#801](https://github.com/pinkroccade/nl-portal/issues/801), uitbreiden met scenario 3 en 5a) | 3, 5a | Midden | Bij een wijziging aan `realm.json` |
| 6 | Voorbeeld-NetworkPolicy (default-deny, egress per module) bij de chart of in de how-to testen | 1, 4 | Midden | Bij een wijziging aan de chart |
| 7 | Rotatieproef: mise-taak of smoke-stap voor het roteren van een clientsleutel en een sessiesleutel (twee-sleutelsproces uit `keycloak.md`) | 3 | Midden | Bij een wijziging aan `_smoke-stack.yml` of `keycloak.md` |
| 8 | Eisen aan de cloud gateway en Redis (per-cel instantie of ACL, wat de gateway scheidt) opnemen in de infra-vereisten | 5b, 5c | Midden | Documentatie |
| 9 | Sessiegebruik vanaf een andere herkomst tellen (geen blokkade) | 2 | Laag | Bij een wijziging aan `HerkomstIp.kt` |
| 10 | Spoedprocedure "besmette afhankelijkheid" in `security.md` en `alpine:latest` in `Dockerfile:17` naar een versie-tag | 4 | Laag | Documentatie en Dockerfile bij de volgende bump |

Niet als issue, maar als aandachtspunt voor de architect: de celgrootte en de eigen cel voor een gevoelige tenant (gat 1-A) en de vraag of een herlaadpad per tenant (3-C) de moeite loont. Beide zijn ontwerpbesluiten, geen backlogitems.

## Bronnen

Alle bronnen zijn eigen code en documentatie op commit `910e729a3`; paden zijn relatief aan de repo-root.

- Principe en besluit: `site/architectuur/principes.md` (P-18), `site/development/adr/0032-assume-breach-als-aanvulling-op-asvs.md`, ADR 0021, 0022 en 0013.
- Code: `backend/bff-authentication/src/main/kotlin/nl/nlportal/bff/` (`SessieVersleuteling.kt`, `Sessie.kt`, `BffFilters.kt`, `BackchannelLogout.kt`, `Beveiligingsgebeurtenis.kt`, `OidcSessieRegister.kt`, `TenantClientRegistraties.kt`, `RedisGeheugenMeting.kt`), `backend/core/src/main/kotlin/nl/nlportal/core/tenancy/` (`GeheimenBron.kt`, `ClientSleutelBestand.kt`, `RedisTlsGuard.kt`, `TenantModel.kt`, `TenantFileLoader.kt`).
- Chart en deploy: `helm/nl-portal/values.yaml`, `templates/deployment-backend.yaml`, `templates/serviceaccount.yaml`, `helm/nl-portal/README.md`.
- Keycloak: `keycloak/realm-template/realm.json`, `keycloak/Dockerfile`, `site/hosting-en-configuratie/keycloak.md`.
- CI en supply chain: `.github/workflows/` (`_build-app-image.yml`, `promote.yml`, `ci.yml`, `secret-scan.yml`), `backend/Dockerfile`, `backend/gradle/verification-metadata.xml`, `frontend/pnpm-workspace.yaml`.
- Eerdere toetsing: [ASVS 5.0 verificatierapport BFF](../../compliance/asvs-5-verificatierapport-bff.md).
