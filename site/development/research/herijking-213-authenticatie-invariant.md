# Herijking #213: elke ingang vereist authenticatie of is expliciet publiek

Geraadpleegd op: 2026-12-06. Feitenverzameling voor de herbeoordeling van [#213](https://github.com/pinkroccade/nl-portal/issues/213) ("ArchUnit: elke resolver en handler vereist een authenticatie-parameter"). Alleen de code en documentatie in deze repository zijn gelezen; de tekst van #213 zelf is niet opnieuw geraadpleegd. Paden zijn relatief aan de repo-root, regelnummers gelden voor de werkboom van deze branch.

## Vraag

Wat is er al, wat dekt het wel en niet, en wat is nodig voor een regel die afdwingt dat elke `@QueryMapping`, `@MutationMapping`, `@SchemaMapping` en REST-handler een `PortalAuthentication` neemt, met een uitzonderingsannotatie voor publieke endpoints?

## Samenvatting

- De regel van #213 bestaat al gedeeltelijk, maar als integratietest met reflectie en niet als ArchUnit-regel: `GraphQLEndpointAuthorizationIT` eist een `PortalAuthentication`-parameter op elke `@QueryMapping`, `@MutationMapping` en `@SubscriptionMapping` (`backend/app/src/test/kotlin/nl/nlportal/app/security/GraphQLEndpointAuthorizationIT.kt:89-160`). `ALLOWED_PUBLIC_OPERATIONS` is leeg (regel 80-81).
- Geen enkele ArchUnit-regel eist een `PortalAuthentication`-parameter, en geen regel kent `@SchemaMapping` (zie 3).
- Tel van vandaag (hoofdcode, zie 6): 83 handlers met een mapping-annotatie, 64 met een authenticatieparameter, 19 zonder. Van die 19 zijn 5 REST (anoniem of sessie-lezend, bewust) en 14 geneste `@SchemaMapping`-veldresolvers; er is geen enkele root-query of -mutation zonder parameter.
- De 14 geneste resolvers roepen services aan zonder identiteit (voorbeeld: `ZaakQuery.kt:81-83` naar `ZakenApiService.kt:170`). Een regel die ze allemaal een parameter laat nemen zou dus een gedragswijziging in de services vragen, geen alleen-regel.
- Het principe P-07 is niet het natuurlijke aanknopingspunt: het gaat over least functionality, niet over authenticatie. Het register kent geen OWASP API Top 10-bron; de relevante bron is `N-ASVS-5.0` (V8, 8.2.1 en 8.2.2) en `N-BIO2-1.3`. Het ASVS-verificatierapport noemt #213 al als openstaande maatregel bij 8.2.1.

## 1. Principe P-07 en het register van normatieve bronnen

- **P-07** staat in `site/architectuur/principes.md:163-184`. Titel: "Onbereikbaar wie geen recht heeft, inert waar het niet nodig is". Statement (regel 165-167): een functie die een tenant niet afneemt is voor die tenant onbereikbaar en doet niets; de permission-flag staat fail-closed uit, er zijn geen clients of geheimen geconfigureerd en een ongebruikte module verdwijnt. Thema: *Least functionality* (overzichtstabel, regel 41). Bron: `N-BIO2-1.3` (ISO/IEC 27002:2022 8.9) en `N-ASVS-5.0`. Toetsing: reviewpunt plus de ArchUnit-regel `ConfiguratiePropertiesRegels.geenRuntimebredeConfiguratie` en `scripts/nginx-conf.test.mjs` (regel 184-186).
- P-07 gaat over module- en tenantbereikbaarheid. Authenticatie van een ingang komt er niet in voor. Een nieuwe regel hoort bij P-01 (beveiliging is een ontwerpeis, ASVS L2 als basis) of bij P-07 alleen via een uitgebreide Implications-alinea; dat is een keuze voor de herijking.
- **Register**: `site/compliance/normatieve-bronnen.md`. Een ID heeft de vorm `N-<BRON>-<VERSIE>` en wordt in `.because()`-teksten, ADR's en toetsingsdocumenten gebruikt (regel 23-24). `mise run compliance:check` faalt op een ID dat elders staat maar niet in het register (regel 7-10). Relevante IDs:
  - `N-ASVS-5.0` (regel 26): V2 t/m V16; tenantscheiding 8.3.1 en 8.4.1 staan als *Afgedwongen* in de matrix (regel 79).
  - `N-BIO2-1.3` (regel 33): controlnummers volgen ISO/IEC 27002:2022, niet nagekeken in de BIO2-tekst zelf.
  - Er is geen ID voor OWASP API Security Top 10 (API1 BOLA); `grep API1|BOLA` in het register vindt niets. Zou #213 zich op API1 beroepen, dan is eerst een registerregel nodig.
- ASVS 8.2.1 (toegang per functie) staat in `site/compliance/asvs-5-verificatierapport-bff.md:193` als "Voldoet gedeeltelijk": `/graphql` is `permitAll`, de controle zit per resolver, en #213 staat nog open. ASVS 8.2.2 (toegang per gegeven, IDOR) is "Niet geverifieerd" (regel 194, en regel 338: hoort bij de pentest, epic #618).
- De onderzoeksnotitie `site/development/research/multitenancy-bio-asvs-tenantscheiding.md:5-12` zet BIO 8.03.01 en ASVS v5.0.0-8.4.1 als de eisen aan tenantscheiding, en noemt "architectuurchecks" als bewijs van werking.
- **Hoe bestaande ArchUnit-regels naar IDs verwijzen** in `.because()`:
  - Lagenregels: `"[N-CG-5LAGEN] laag ... mag niet afhangen van ..."` (`backend/architecture-test/src/test/kotlin/nl/nlportal/architecture/ArchitectureRules.kt:54`, `:66`, `:91`).
  - Authenticatie- en identiteitsregels: naar `ADR 0022 besluit 14` zonder register-ID (`AuthenticatiePadRules.kt:46`, `:73`, `:79`; `IdentityRules.kt`).
  - Modulegate: `"... (deny by default, ADR 0026)"` zonder register-ID (`ModuleGateRegels.kt:52`, `:75`); de KDoc noemt P-07 (regel 27).
  - `ConfiguratiePropertiesRegels.kt:39` noemt P-07 in de KDoc. Er is dus geen vast patroon: een nieuwe regel kan beide (`[N-ASVS-5.0] 8.2.1 ...` plus ADR) combineren.

## 2. ADR's 0021, 0022 en 0026

- **ADR 0021** (`site/development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md`, status Geaccepteerd 2026-11-21): één gedeelde runtime, ingedeeld in cellen, met logische tenantscheiding. De tenant (sleutel OIN) komt per request uit het hostdomein; `TenantContext.current()` is "de enige leesroute" en alleen `suspend`- of `Mono`-code kan hem lezen (regel 513). Dit is "niet afdwingbaar met architectuurregels": het vraagt review of een runtime-test (regel 514-516). De gate leest de tenant uit de `TenantContext`, ook op anonieme paden en de postsale-webhook (regel 357-358). Garantie per request: een tenant, bepaald uit het host-domein; zonder tenant faalt het gesloten. Over identiteit zegt ADR 0021 alleen dat de issuerbinding via ADR 0022 loopt (regel 24-26).
- **ADR 0022** (`.../0022-backend-for-frontend-als-authenticatiepatroon.md`, Geaccepteerd 2026-11-21): de backend is OAuth2-client (BFF) van de Keycloak-realm van de tenant; de browser heeft alleen een sessiecookie. Sessies staan in Redis met de tenant als gecontroleerd attribuut `nlp.tenant`; een sessie van tenant A is op het domein van tenant B nooit geldig (regel 63-65, 150-151). Besluit 14 (regel 126-132): de BFF-login is het enige authenticatiepad, afgedwongen met ArchUnit (geen resource-server, geen `JwtDecoder`, geen token exchange; de identiteit wordt alleen via de sessie gelezen via één leesroute; geen module bouwt zelf een `Authentication`). Garantie: een request is anoniem of heeft een `PortalAuthentication` uit de sessie van de eigen tenant. Niets zegt dat een handler die identiteit verplicht moet vragen.
- **ADR 0026** (`.../0026-least-functionality-in-een-gedeelde-runtime.md`, status Voorgesteld, #532): werkt P-07 en P-08 uit. Besluit 5 (ADR-regel 46-49): één centrale gate die standaard weigert; een module-endpoint dat niet bij de gate is geregistreerd is niet bereikbaar, en een ArchUnit-regel dwingt af dat elke GraphQL-controller en REST-resource geregistreerd is. Garantie per request: een endpoint is bereikbaar alleen als de module voor de tenant aan staat. Authenticatie valt er buiten.

## 3. backend/architecture-test

Alle paden onder `backend/architecture-test/src/test/kotlin/nl/nlportal/architecture/`.

- **`AuthenticatiePadRules.kt`** (109 regels): drie regels uit ADR 0022 besluit 14: `geenResourceServer` (regel 35), `geenJwtDecoder` met exacte uitzonderingsset `LOGOUT_VALIDATIE` (regel 58, 99-105) en `geenTokenExchange` (regel 76). Het zijn `noClasses()`-regels op afhankelijkheden. Ze zeggen niets over parameters van handlers.
- **`IdentityRules.kt`** (aanvulling op het gevraagde): `onlyAuthenticationBuildsAnIdentity`, `noTokenHandlingOutsideAuthentication`, `onlyNamedReadersUseTheBearerToken` en `authenticationPackagesStayInTheirModules`. `PortalAuthentication` komt er alleen voor als te bewaken identiteits- en tokenhouder (`bearerTokenHolder`, regel 47 en 55), niet als vereiste parameter. Ze gebruiken het patroon "regel als klasse met parameters + `Proof`-test met overtredende fixtures".
- **`ModuleGateRegels.kt`** (82 regels): `everyEndpointIsRegistered` (regel 37): elke klasse met `@Controller` (ook meta-geannoteerd, dus `@RestController`) draagt `@ModuleEndpoint`; en `registeredEndpointsDoNotCallTheGate` (regel 56). Toetst op klasseniveau, niet op methoden. Bewijs: `ModuleGateRegelsProofTest.kt` met fixtures `fixtures/gatevio/zonder/ZonderRegistratieQuery.kt`, `gatevio/zelfgate`, `gateclean`.
- **`EntryPointScanner.kt`** (113 regels): ontdekt ingangen door classpath-scanning zonder Spring-context (`scan()`, regel 34). Per methode (reflectie, `AnnotatedElementUtils`): `@QueryMapping` en `@MutationMapping` (regel 79-86), `@RequestMapping` en afgeleiden met klassenprefix (regel 88-104), en `@EventListener`/`ApplicationListener` per klasse (regel 65-76). Geen `@SchemaMapping`, geen `@SubscriptionMapping`, en een `EntryPoint` is alleen `(type, naam)` (`InventoryComparison.kt:42-47`): geen parameters, geen klasse. Hergebruik voor #213 vraagt dus uitbreiding van het model met de `Method`, of een eigen scanner. Alleen gebruikt door `CapabilityInventoryFitnessTest.kt:54`.
- **`docs/capabilities.yaml`** (vergeleken via `CapabilityInventory.kt`): lijst per capability de ingangen (`type`, `naam`, `frontend_gebruikt`). Kopregel 3: `@SchemaMapping`-resolvers zijn geen ingang en niet opgenomen. Er is geen veld voor publiek/anoniem; dat zou hier kunnen, maar de test leest alleen `type` en `naam` (`CapabilityInventory.kt:21-27`).
- **`TenancySignals.kt`** (98 regels): bytecode-signalen per module, waaronder `ANONYMOUS_ENDPOINT` (regel 29): een REST-pad onder `/api/public` op klasse of methode (`hasPublicEndpoint`, regel 84-91). Dit is een signaal voor tenantafleiding, geen authenticatiecontrole, en het ziet alleen REST-paden, geen GraphQL.
- **`TenancyBaseline.kt`** (86 regels) met `docs/tenancy-baseline.yaml`: handgeschreven oordeel per module (omvang, risico, signalen met reden). `compare` (regel 55-80) faalt in beide richtingen: nieuw signaal zonder baseline-regel, en baseline-regel zonder signaal. De anonieme endpoints staan er met reden in: `/api/public/frontend` en `/api/public/ping` (`docs/tenancy-baseline.yaml:28`), `/api/public/sessie` (regel 95), `POST /api/public/payment/direct/postsale` (regel 116). Dit is een bestaand ratchet-patroon voor "bewust publiek met reden".
- **`ArchitectureRulesProofTest.kt`** (222 regels): bewijst de lagen-, app-, cyclus- en moduledekkingsregels van `ArchitectureRules`/`ModuleCoverage` met fixtures (`fixtures/corevio` e.d.). Authenticatie komt er niet in voor; die bewijzen staan in `IdentityRulesProofTest` en `AuthenticatiePadRulesTest`.
- **Conclusie voor #213**: geen enkele regel eist een `PortalAuthentication`-parameter of kent `@SchemaMapping` (grep in `backend/architecture-test` op `PortalAuthentication` geeft alleen `IdentityRules.kt` en `fixtures/identityvio/auth/Auth.kt`). Herbruikbaar zijn het patroon (regelklasse + Proof + fixtures + `.because()` met ADR/ID), de baseline-ratchet voor uitzonderingen met reden, en de scanner als beginpunt.

## 4. Modulegate: `@ModuleEndpoint` en `@ModuleVeld`

- `@ModuleEndpoint(module: String)` (`backend/core/src/main/kotlin/nl/nlportal/core/modulegate/ModuleEndpoint.kt:28-34`): alleen op klasse, runtime-retentie. Eén attribuut, `module`; waarde `ModuleEndpoint.KERN` ("kern") is de kern, bereikbaar voor elke tenant. Geen attribuut voor authenticatie of publiek.
- `ModuleEndpoints.registraties` (`ModuleEndpoints.kt:25-33`) leest de annotatie van alle beans; `van(type)` geeft `null` zonder registratie (deny by default); een onbekende modulenaam laat de start falen (`controleer()`, regel 61-63; `toewijzing`, regel 65-82).
- `ModuleGate.controleer` (`ModuleGate.kt:96-105`): `null` gooit `EndpointNietGeregistreerdException`, `Kern` laat door, een `Module` vraagt `require`.
- REST: `ModuleGateWebFilter` draait na de security-keten (order -50, regel 106), zoekt de handler op en weigert met 404 (niet geregistreerd of geen tenant) of 503 (module uit) (regel 69-80).
- GraphQL: `ModuleGateInstrumentation` (`backend/graphql/src/main/kotlin/nl/nlportal/graphql/ModuleGateInstrumentation.kt`) controleert elk root-veld (`stap.path.level == 1` en parent in query/mutation/subscription) voordat de data fetcher draait (regel 75-80 en 83-95); een root-veld zonder registratie wordt geweigerd (regel 19-23 KDoc). `wortelvelden` leidt de root-velden af uit `@SchemaMapping` op methoden of klasse, dus ook `@QueryMapping` (meta-geannoteerd) (regel 110-119).
- **Geneste velden**: standaard niet gecontroleerd ("belong to their root field", KDoc regel 21-22). Alleen een geneste `@SchemaMapping` met `@ModuleVeld("<module>")` (`ModuleVeld.kt:26-32`, alleen op functie) krijgt een eigen controle (`moduleVelden`, regel 53-65; bij `instrumentDataFetcher` regel 83). Enige gebruik: `ZaakQuery.besluiten` (`ZaakQuery.kt:111-112`).
- **Kan hier een "publiek"-eigenschap bij?** Technisch ja: `ModuleEndpoint` kan een extra attribuut krijgen (bijvoorbeeld `publiek: Boolean`), en `ModuleGateRegels` zou het kunnen lezen via `tryGetAnnotationOfType`. Maar dan worden twee begrippen gemengd: de gate beslist over moduleflags per tenant, terwijl publiek een eigenschap van de beveiligingsketen is. Het attribuut zit bovendien op klasse-, niet op methodeniveau, terwijl een publieke methode in een verder beveiligde controller denkbaar is (nu niet aanwezig: zie hieronder). Een eigen annotatie op methode of klasse (een eigen marker naast `@ModuleEndpoint`) is de alternatieve vorm. Dit is een ontwerpkeuze; geen van beide is al besloten.
- **Wat is vandaag publiek (zonder sessie)?**
  - HTTP-keten: `OauthSecurityAutoConfiguration.kt:80-91`: `OPTIONS /**`, `/graphiql`, `/graphql` en `/actuator/health/**` zijn `permitAll`, plus `nl-portal.security.endpoints.unsecured` (`backend/app/src/main/resources/config/application.yml:85-87`: `/api/public/**`); al het andere `authenticated()`. De BFF zet een 401 (geen redirect) voor niet-ingelogden (`BffSecurityConfigurer.kt:103`).
  - REST-handlers zonder authenticatieparameter: `GET /api/public/frontend` (`FrontendConfigurationResource.kt:36`), `GET /api/public/ping` (`PingResource.kt:32`), `GET /api/public/sessie` (`SessieController.kt:59`, leest zelf `ReactiveSecurityContextHolder`), `POST /api/public/backchannel-logout` (`BackchannelLogout.kt:255`, het logout-token is de authenticatie) en `POST /api/public/payment/direct/postsale` (`DirectPaymentController.kt:34`, HMAC). Uitzonderingen op CSRF: alleen de webhook en back-channel logout (`BffUitzonderingen.kt:29-33`).
  - GraphQL: `/graphql` is `permitAll` op HTTP-niveau; er zijn geen publieke queries of mutations (`ALLOWED_PUBLIC_OPERATIONS` leeg, `GraphQLEndpointAuthorizationIT.kt:80-81`). Een anonieme GraphQL-aanroep geeft een fout en nul uitgaande aanroepen (`bff-authentication/src/test/kotlin/nl/nlportal/bff/GraphQlSessieTest.kt:73`; ook als de sessie van een andere tenant is, regel 55). Dat de afwijzing door de ontbrekende `PortalAuthentication`-parameter komt, volgt uit de testbeschrijving (regel 25), niet uit een gelezen Spring GraphQL-bron.
  - `RestEndpointAuthorizationIT.kt` doet voor REST hetzelfde als de GraphQL-IT, maar dan gedrag: elk pad dat niet onder `ALWAYS_PUBLIC_PATTERNS` (regel 106-111) of `unsecured` valt moet 401 geven zonder sessie (regel 178).

## 5. Hoe de identiteit wordt verkregen

- `PortalAuthentication` (`backend/portal-authentication/src/main/kotlin/nl/nlportal/portal/authentication/domain/PortalAuthentication.kt:27-44`) is een `AbstractAuthenticationToken` met `identiteit`; "de enige leesroute naar de identiteit"; geen token, `getCredentials()` is leeg.
- De BFF bouwt hem uit de sessie: `SessieSecurityContextRepository.load` (`bff-authentication/src/main/kotlin/nl/nlportal/bff/Sessie.kt:181-187`) levert een `SecurityContextImpl(authentication)` of leeg.
- In resolvers komt hij als gewone parameter binnen: Spring GraphQL zet de `Authentication` uit de security-context op het argument (geen eigen `HandlerMethodArgumentResolver` in `backend/graphql`, `backend/bff-authentication` of `backend/core`; grep op `ArgumentResolver` vindt niets). Dat dit het Spring-GraphQL-standaardgedrag is, is hier niet uit de Spring-bron gecontroleerd.
- Alleen `SessieController.kt:61` en `FeatureContextFactory.kt:42` lezen `ReactiveSecurityContextHolder` rechtstreeks (de laatste voor het gebruikerstype, niet voor autorisatie). Services nemen `authentication: PortalAuthentication` als parameter (bijvoorbeeld `BerichtenService`, `OpenKlant2Service.kt:260`, `TaakService.kt:228-250`), ze lezen de identiteit niet zelf uit een contexthouder.
- **`machtigingsbereik`** (#753/#830): `Machtigingsbereik.voor(authenticatie: PortalAuthentication)` (`backend/machtigingsbereik/src/main/kotlin/nl/nlportal/machtigingsbereik/Machtigingsbereik.kt:34-37`) berekent per tenant het bereik uit de token-claims: burger is `Onbeperkt`, een bedrijf zonder bereik krijgt `GEEN` (deny-by-default, regel 22-24, 41-62). De tenant komt uit `TenantContext.current()` (regel 39).
- **Weigering**: `GeenToegangException` (`backend/core/src/main/kotlin/nl/nlportal/core/koppeling/GeenToegangException.kt:23`) wordt gegooid in `OpenKlant2Service.kt:265`, `OpenProductService.kt:228`, `:690`, `:694` en `TaakService.kt:236`, `:247`, en omgezet naar 403 `GEEN_TOEGANG` (REST: `RestFaalbeleid.kt:40-41`; GraphQL: `GraphQLExceptionHandler.kt:57`). Anonieme GraphQL-aanroepen krijgen `UNAUTHENTICATED` via `AuthenticationException` (`GraphQLExceptionHandler.kt:60`).
- **Geneste resolvers dragen geen identiteit**: `ZaakQuery.status`, `statusGeschiedenis`, `documenten`, `statussen`, `zaaktype`, `zaakdetails`, `besluiten`, `resultaat` nemen alleen het ouderobject (`ZaakQuery.kt:81-125`) en roepen services zonder `authentication` aan (bijvoorbeeld `getZaakStatus(statusUrl)` op `ZakenApiService.kt:170`). Hun autorisatie rust op de ouder-resolver die al is geslaagd (object-level toegang bij `getZaak`/`getZaken`). Dit is relevant voor ASVS 8.2.2: het kan juist veilig zijn (een veld kan alleen via een geautoriseerde ouder worden bereikt), maar het is niet door een regel bewaakt. Of een geneste resolver ook rechtstreeks via een ander pad bereikbaar is, is niet onderzocht.

## 6. Handlers zonder `PortalAuthentication`

Methode: een eigen eenmalig script (in de scratchpad, niet gecommit) liep over `src/main` van alle Kotlin-modules (excl. `build`, testbronnen en `architecture-test`), nam elke methode met `@QueryMapping`, `@MutationMapping`, `@SubscriptionMapping`, `@SchemaMapping`, `@BatchMapping` of een `*Mapping` van Spring web, en keek of de handtekening `PortalAuthentication` of `Authentication` bevat. Beperking: tekstmatching, geen bytecodeanalyse; klassen-`@RequestMapping` is niet geteld; methoden zonder annotatie op dezelfde regel kunnen gemist zijn. Het aantal ingangen in 83 komt niet exact overeen met `capabilities.yaml`, omdat die geen `@SchemaMapping` telt.

Totaal 83 handlers; 64 met parameter; **19 zonder**:

REST, 5 (allemaal bewust anoniem of zelf-lezend, zie 4):
- `bff-authentication/.../BackchannelLogout.kt:255` `POST /api/public/backchannel-logout`
- `bff-authentication/.../SessieController.kt:59` `GET /api/public/sessie`
- `core/.../frontend/web/rest/FrontendConfigurationResource.kt:36` `GET /api/public/frontend`
- `core/.../frontend/web/rest/PingResource.kt:32` `GET /api/public/ping`
- `payment-direct/.../api/DirectPaymentController.kt:34` `POST /api/public/payment/direct/postsale`

GraphQL `@QueryMapping` of `@MutationMapping`: **0**.

GraphQL `@SchemaMapping` (geneste velden), 14:
- `zgw/berichten/.../BerichtenQuery.kt:62` `Bericht.documenten`
- `zgw/openproduct/.../OpenProductThemaQuery.kt:162` `OpenProductThema.links`
- `zgw/openproduct/.../OpenProductTypeQuery.kt:63` `OpenProductProductType.content`
- `zgw/zaken/.../ZaakQuery.kt:81, 86, 91, 96, 101, 106, 112, 120` `Zaak.status`, `statusGeschiedenis`, `documenten`, `statussen`, `zaaktype`, `zaakdetails`, `besluiten`, `resultaat`
- `zgw/zaken/.../ZaakQuery.kt:128` `ZaakResultaat.resultaattype`
- `zgw/zaken/.../ZaakQuery.kt:136, 141` `ZaakStatus.statustype`, `substatussen`

Opmerking: de drie REST-documenthandlers (`BerichtDocumentResource`, `TaakDocumentResource`, `ZaakDocumentResource`) hebben wel een parameter. Een extra `@SchemaMapping` op root-niveau (`typeName = "Query"`) zou in de lijst met 19 staan; die is er niet.

## 7. Zwakke plekken van de bestaande IT (relevant voor "waar hoort de regel")

Alle uit `GraphQLEndpointAuthorizationIT.kt`:
- Alleen `@QueryMapping`, `@MutationMapping`, `@SubscriptionMapping` (regel 94, 119, 144); `@SchemaMapping` en `@BatchMapping` ontbreken.
- Reflectie op `controller.value.javaClass.declaredMethods` van beans met `@Controller` (regel 90-93): bij een CGLIB-subklasse of een overerfde handler kan een methode ontbreken. Niet onderzocht of dat in de huidige code voorkomt (veel controllers zijn `open class`, bijvoorbeeld `ZaakQuery.kt:42`).
- Uitzondering via `startsWith` op methodenaam (regel 97, 122, 147): een uitzonderingsnaam dekt ook elke methode met die prefix.
- Getagd `integration` (regel 62): draait in `mise run test` niet mee (AGENTS.md: integratietests vragen Docker). Een ArchUnit-regel draait wel in `mise run test`.
- De klassedoc (regel 22-37) beschrijft dat de test "returns errors" zonder authenticatie; de werkelijke controle is alleen de aanwezigheid van de parameter (regel 96-100). De doc en de implementatie lopen uiteen.
- REST wordt gedekt door gedrag (401 zonder sessie), niet door een parametereis; dat dekt een handler die in `unsecured` valt maar zelf data teruggeeft niet.

## Open punten voor de herijking (geen besluiten)

1. Is de invariant "parameter aanwezig" of "gedrag: zonder sessie geen data"? De parametereis bewijst niet dat de parameter gebruikt wordt (bijvoorbeeld om te autoriseren).
2. Moet `@SchemaMapping` mee? Dan moet een uitzonderingsmechanisme voor ouder-gebonden resolvers (14 nu) bestaan, of de services moeten de identiteit krijgen.
3. Waar leeft "publiek": `@ModuleEndpoint`, een eigen annotatie, of een allowlist met reden en ratchet naar het voorbeeld van `tenancy-baseline.yaml`?
4. Welk register-ID noemt `.because()`: `N-ASVS-5.0` 8.2.1 (nu *Voldoet gedeeltelijk*, verwijst naar #213) ligt voor de hand; een API Top 10-bron staat niet in het register.
5. De bestaande IT overlapt met de gewenste regel; vervangen of aanvullen.
