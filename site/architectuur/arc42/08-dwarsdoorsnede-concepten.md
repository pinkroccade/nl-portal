# 8. Dwarsdoorsnede-concepten

Concepten die meerdere bouwblokken overstijgen en dus niet in één bouwblok thuishoren.

## 8.1 Authenticatie en autorisatie

Het patroon, de authenticatieroutes en de afwegingen staan in [Authenticatie en autorisatie](../authentication-en-authorization.md); deze paragraaf is de technische uitwerking.

> **Gebouwd (T7, #506 en verder):** [ADR 0022](../../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md)
> beschrijft de backend-for-frontend die hieronder staat. De tokenvalidatie op elke GraphQL-aanroep, de token exchange en de
> publieke SPA-client bestaan niet meer.

**BFF-sessie.** De backend is de enige OIDC-client (`nl-portal-backend`, vertrouwelijk, `private_key_jwt` PS256, PKCE, `state`,
`nonce`, RFC 9207 `iss`) van het realm van de tenant die bij de host hoort. De browser heeft alleen cookies en nooit een token;
de frontend vraagt `GET /api/public/sessie` om te weten of en als wie de gebruiker is ingelogd (zonder tokens of BSN). Na de
callback toetst de `Inlogbeslisser` issuer, client, inlogmiddel, niveau, BSN (negen cijfers, elfproef) en vertegenwoordiging; een
weigering is een securityevent met OIN en actor, nooit met BSN. De sessie staat in Redis (vluchtig, ADR 0017: ACL als allowlist van commando's met het wachtwoord als hash, geen
persistentie, `noeviction`, TTL op elke sleutel, een limiet op login-starts per tenant en IP en per tenant, en een geheugengauge `nlportal.redis.geheugen.verhouding` voor een alarm op 70% en 85% van `maxmemory`; de alarmregel zelf is platforminrichting, #551) en bevat de afgeleide identiteit (met het BSN van de vertegenwoordigde) als AES-256-GCM-ciphertext met een sleutel per cel (ADR 0022, [#796](https://github.com/pinkroccade/nl-portal/issues/796); het restrisico staat in de tabel hieronder) en het ID-token voor RP-initiated logout.
**Claimcontract.** De BFF kent geen DigiD, eHerkenning of Yivi, alleen het claimcontract van [ADR 0035](../../development/adr/0035-claimcontract-tussen-keycloak-en-de-bff.md):
`inlogmiddel` en `acr` in het ID-token, `nin` en `nin_type` in de userinfo. Keycloak zet de gegevens van elke koppeling om naar dat contract.
Per inlogmiddel verplicht de BFF dezelfde claims (`Inlogbeslisser.VERPLICHT`):

| Inlogmiddel | Verplicht | Geweigerd |
|---|---|---|
| DigiD, Yivi, gebruikersnaam | `nin`, `nin_type` (`BSN`) en `acr` | `kvk`, `legal_subject` en `legal_subject_id` (gereserveerd tot eHerkenning en DigiD Machtigen bestaan) |
| DigiD Machtigen, eHerkenning | n.v.t. | het middel zelf (niet gebouwd) |

De BFF verwacht een `acr` in de vier niveaunamen `basis`, `midden`, `substantieel` of `hoog`; hij heeft geen SAML-URN- of eIDAS-tabel meer en weigert elke andere waarde. De realm-template levert die genormaliseerde waarde zelf niet (de mapper kopieert de `acr` ongewijzigd; alleen de simulator levert de vier namen): de Signicat-mapping per echte `acr`-waarde is open punt #1285 en blokkeert livegang. Tot dan geeft een echte `acr` `NIVEAU_ONBEKEND` (fail closed).
Eén generieke functie normaliseert `nin` (`NinNormalisatie`): `nin_type` moet bekend zijn (nu `BSN`); een `nin` van de vorm `<sectorcode>:<nummer>` wordt gestript
als de sectorcode bij het type past (`s00000000` bij `BSN`, een andere weigert); een schoon `nin` uit een OIDC-bron blijft zoals het is; daarna de elfproef. Een
weigering is een vaste reden (`nin_type`, `bsn_ongeldig`, `niveau_*`), nooit de waarde. `BSN_IN_ID_TOKEN` blijft als vangnet: een BSN-claim (`nin`,
`legal_subject`, `legal_subject_id`) in het ID-token weigert de login, ook bij realm-drift.
`kvk` wordt zowel in het ID-token als in de userinfo geweigerd.
Restrisico: de waarden die een echte Signicat-tenant levert (`acr`, `nin` in ID-token of userinfo) zijn niet tegen die tenant getest (ADR 0035, #1285).
Het BSN blijft in Keycloak staan (`federated_identity`, sessie), zie ADR 0035.
Het BSN komt bij de callback uit de userinfo van Keycloak en staat niet in het ID-token; het ID-token bevat alleen `sub` (Keycloak-gebruikers-ID),
`acr`, `inlogmiddel`, `auth_time`, `sid` en de standaardclaims, geen `preferred_username`, `name` of `email`.
De tenant is een gecontroleerd sessieattribuut (`nlp.tenant`), geen onderdeel van de sleutel; een sessie die op de host van een
andere tenant binnenkomt, wordt afgewezen.

**Cookies.**

| Cookie | Doel | Attributen |
|---|---|---|
| `__Host-Http-NLP` | de portaalsessie | `HttpOnly`, `Secure`, `Path=/`, geen `Domain`, `SameSite=Strict`; nieuw sessie-ID bij elke login |
| `__Host-nlp-flow` | verwijst naar de lopende login in Redis (eenmalig, `GETDEL`, tenantgebonden, korte levensduur) | `HttpOnly`, `Secure`, `SameSite=Lax` (de callback is cross-site) |
| `__Host-XSRF-TOKEN` | CSRF-token (double submit) | leesbaar voor de SPA, `Secure`, `SameSite=Strict` |

Alle drie de cookies zijn altijd `Secure`. Voor lokale ontwikkeling over http werkt dat omdat browsers `localhost` en `*.localhost` als
veilige context behandelen.

**CSRF en Origin-regel.** Elk muterend request (`POST`, `PUT`, `PATCH`, `DELETE`; ook `POST /graphql`) moet het CSRF-token in
`X-XSRF-TOKEN` meesturen (formulier-POST van uitloggen: parameter `_csrf`) en een `Origin` hebben die gelijk is aan de origin van de
host-tenant, of `Sec-Fetch-Site: same-origin`. GraphQL accepteert alleen `application/json`. Een Bearer-header wordt niet
gelezen: er is geen resource-server. **Uitzondering:** de postsale-webhook van payment-direct (`POST /api/public/payment/direct/postsale`)
komt niet uit een browser en authenticeert met zijn eigen handtekening/`keyId`; die ene route is vrijgesteld van CSRF- en Origin-controle.
Tweede uitzondering: back-channel logout van de IdP (`POST /api/public/backchannel-logout`, exact dat pad): het logout-token is de authenticatie en de host bepaalt de tenant.

**Back-channel logout (T24).** Een in Keycloak beëindigde sessie beëindigt ook de portaalsessie, op elke replica. Het sessieregister in Redis (`nlp:sid:<OIN>:<sid>`) koppelt de `sid` van het ID-token aan de portaalsessie van de tenant; de logout-URI loopt via de host van de tenant. De backend valideert het logout-token volledig (handtekening met de sleutels van de tenant-realm, `iss`, `aud`, `iat`, `exp`, `events`, geen `nonce`, `jti`) en weigert een herhaald `jti` (`nlp:logout-jti:<OIN>:<jti>`, gedeeld tussen replica's), dat pas wordt vastgelegd nadat de sessies zijn verwijderd, zodat een herhaling na een storing geen replay is. Vóór de verwijdering zet de backend een tombstone per `sid` (`nlp:sid-uit:<OIN>:<sid>`, met TTL): een sessie die tegelijk met het logout-token nog wordt aangemaakt, of een sessie die de verwijdering miste, wordt bij het opslaan en bij het volgende verzoek alsnog beëindigd (reden `backchannel_logout`). De sleutels van de realm komen uit een eigen JWKS-cache (cooldown van 60 seconden, ook na een mislukte ophaal) in plaats van de standaardophaal van Spring, die bij elke onbekende `kid` opnieuw ophaalt. Het endpoint heeft een eigen limiet per IP en per tenant. Elke weigering is een securityevent (`logout_token_geweigerd`) met een vaste reden. De SSO-tijden van het realm zijn niet langer dan de portaaltijden en elke login begint met `prompt=login`, dus een verlopen portaalsessie wordt niet stil hersteld. Vóór elke login beëindigt `SessieBeeindiger` bovendien de Keycloak-sessie van de eerdere login (`end_session` met `id_token_hint`, ADR 0034), zodat een hergebruikte sessie geen `acr` of BSN erft: zonder portaalsessie is er geen hint en gaat de login door; alleen een bewezen beëindigde sessie (2xx) laat de login doorgaan, want Keycloak 26.8.2 geeft een 400 bij een hint die niet klopt zonder de sessie te beëindigen; een 4xx, een storing (5xx, time-out van 2 seconden verbinden en 3 seconden lezen, onbereikbaar) geeft een 503 met securityevent `login_start_geweigerd` (reden `end_session`), omdat de Keycloak-sessie dan nog kan bestaan. De CSP van het frontend-image (`connect-src 'self'`, `frame-ancestors 'none'`, `base-uri 'self'`, `object-src 'none'`, geen `localhost`) wordt in `scripts/nginx-conf.test.mjs` getoetst.

**Niveau (`acr`) per inlogmiddel.** De callback toetst de `acr` van het ID-token tegen de vier niveaunamen; een onbekende of lege waarde
(ook `""`) geldt als afwezig en wordt geweigerd. Daarna geldt het minimum van de tenant. Keycloak laat zelf een lager niveau door,
dus de backend toetst altijd.

| Inlogmiddel | `acr`-waarde | Niveau |
|---|---|---|
| DigiD (Signicat, OIDC) | door Keycloak genormaliseerd naar een van de vier niveaus; de Signicat-waarden zijn nog niet vastgesteld ([ADR 0035](../../development/adr/0035-claimcontract-tussen-keycloak-en-de-bff.md), #1285) | genormaliseerd niveau, minimum per tenant |
| Yivi via Ver.iD (alleen demo) | vast Basis, want Ver.iD levert geen niveau ([#529](https://github.com/pinkroccade/nl-portal/issues/529)) | Basis |
| eHerkenning | (nog geen waarden: geweigerd) | n.v.t. |
| Gebruikersnaam (niet in productie) | `Basis` | Basis |

**Sessiecookie na de tussenpagina.** De callback antwoordt met een tussenpagina (`meta refresh`) zodat de sessiecookie `Strict` kan blijven. De
Playwright-suite (`mise run e2e:test`) toetst de login in Chromium en Firefox. WebKit stuurt `Secure`-cookies niet over http, ook niet naar
`*.localhost`; die test staat als verwachte mislukking tot de CI-stack https spreekt ([#788](https://github.com/pinkroccade/nl-portal/issues/788)).
De sessiecookie in WebKit is dus niet bewezen.

**Nginx-sidecar: headers en proxy.** De nginx van de frontend overschrijft `X-Forwarded-Host` (met `$http_host`) en `Forwarded` (leeg), zodat een
client de hostbepaling van de tenant niet kan sturen, en zet per location een CSP (`default-src 'self'`, `object-src 'none'`, `base-uri 'self'`,
`frame-ancestors 'none'`), `X-Content-Type-Options: nosniff`, `Referrer-Policy: same-origin` en HSTS (alleen als de ingress `X-Forwarded-Proto: https`
doorgeeft). `form-action` ontbreekt bewust: het uitloggen stuurt door naar Keycloak en de sidecar kent de broker-URL niet. Het adres van de sidecar hoort nooit in
`nl-portal.tenancy.trusted-proxies` (`NL_PORTAL_TRUSTED_PROXIES`): dan zou de backend `X-Forwarded-*` van de browser vertrouwen. Alleen de eigen ingress mag daar staan.

**Sleutelmap.** De private clientsleutel van elke tenant (RSA van minimaal 3072 bit, `alg: PS256`, met `kid`) staat als bestand onder
`nl-portal.sleutelmap` (`NL_PORTAL_SLEUTELMAP`) in een map met de OIN als naam; `authenticatie.sleutelBestand` in het tenantbestand
is relatief daaraan. Bij het opstarten moet het echte pad (symlinks opgelost) onder `<sleutelmap>/<oin>/` liggen, anders weigert de
backend. Het bestand is alleen leesbaar voor het uid van de backend (0600); dit is niet op Linux met een tweede uid getoetst.

**Assetmap.** Naast de sleutelmap leest de backend optioneel de assetmap (`nl-portal.assetmap`, `NL_PORTAL_ASSETMAP`): per tenant een map met de OIN als naam, met het logo en de favicon die het tenantbestand noemt. Het endpoint `GET /api/public/tenant-assets/{naam}` serveert alleen het bestand dat het thema van de eigen tenant noemt; de controle is dezelfde bij het opstarten en per verzoek. Zie het [threat model tenant-assets](../integraties/tenant-assets-threat-model.md).

**Sessietijden.** Standaard 15 minuten inactiviteit en 8 uur absoluut; per tenant strenger in te stellen. De backend is leidend voor de inactiviteit: de frontend waarschuwt alleen en leest de tijd uit het sessie-endpoint. `GET /api/public/sessie` en elk request met de header `X-NLP-Achtergrond` (zoals de poll naar ongelezen berichten) tellen niet als activiteit, zodat een open tabblad de sessie niet openhoudt; een verlopen sessie wordt ook dan geweigerd. De frontend meldt echte activiteit van de burger (dezelfde gebeurtenissen als de idle-timer) met `POST /api/sessie/activiteit`, direct bij de eerste activiteit en daarna hoogstens eens per minuut (met een nastuurping aan het einde van die minuut), ook als automatisch uitloggen uit staat, en direct bij "Ingelogd blijven" (#898). Uitloggen is een `POST /logout` (CSRF) dat de sessie beëindigt en bij Keycloak uitlogt met `id_token_hint`.

**Eén authenticatiepad, afgedwongen.** De BFF-login is het enige pad naar een identiteit. `AuthenticatiePadRules` (ArchUnit, in
`backend/architecture-test`) verbiedt een resource-server- of Bearer-configuratie, een `JwtDecoder` (behalve de exacte klassenset voor het
logout-token), een token exchange en het zelf bouwen van een `Authentication`; `IdentityRules` laat alleen de authenticatiemodule een
identiteit bouwen (ADR 0022 besluit 14).

**Authenticatieroutes.** Een route is een inlogmiddel in `inlogmiddelen` van het tenantbestand; de backend staat alleen die middelen toe
(ADR 0024). Alle routes lopen via dezelfde BFF-login en dezelfde `Inlogbeslisser`; het verschil zit in de koppeling in Keycloak en in de
niveau-tabel hierboven. Bron: ASVS 5.0 6.1.3 (`N-ASVS-5.0`).

| Route | Stand | Via | Niveau en afdwinging |
|---|---|---|---|
| DigiD | gebouwd | OIDC-broker Signicat, koppeling `digid` met de ingebouwde sessienotitie-mapper; een Signicat-specifiek realm-fragment ontbreekt nog (#550) | genormaliseerde `acr`, minimum per tenant (standaard Substantieel); `nin` en `nin_type` uit de userinfo, sectorcode-toets en elfproef in de BFF |
| Wallet (Yivi via Ver.iD) | alleen demo | OIDC-koppeling; het realm weigert hem buiten `omgevingstype: ontwikkeling` | Vast niveau Basis, want Ver.iD levert geen niveau ([#529](https://github.com/pinkroccade/nl-portal/issues/529)) |
| Gebruikersnaam en wachtwoord | alleen niet-productie | Standaardformulier van Keycloak | Basis; niet toegestaan in een productie-tenant |
| DigiD Machtigen | niet gebouwd | n.v.t. | De backend weigert een login ermee |
| eHerkenning | niet gebouwd | n.v.t. | De backend weigert een login ermee en een token met een KvK-nummer |
| Medewerker | bestaat niet | n.v.t. | Medewerkers loggen niet in op het portaal. De beheerpoort (`/actuator`, poort 8091) gebruikt HTTP Basic met een beheerrol en is alleen intern bereikbaar; de Keycloak-beheerconsole is platformbeheer |

Een middel dat niet in `inlogmiddelen` staat, wordt geweigerd bij het starten en afronden van de login. Frontend en realm tonen het ook niet,
maar de afdwinging zit in de backend.

**Bekende beperkingen en open punten.** Dit is wat bewust niet of nog niet gedekt is; elk punt heeft een issue. De toetsing per eis staat in het
[ASVS 5.0-verificatierapport](../../compliance/asvs-5-verificatierapport-bff.md).

| Punt | Effect | Issue |
|---|---|---|
| BSN in de Keycloak-database (`federated_identity` en sessie) | Workflow `bsn-opruimen` verwijdert het burgeraccount na de bewaartermijn (standaard 24 uur, effectief tot ~36 uur); back-ups niet gedekt; zie [Keycloak configuratie](../../hosting-en-configuratie/keycloak.md#bsn-in-de-keycloak-database) | [#797](https://github.com/pinkroccade/nl-portal/issues/797) |
| BSN in de Redis-sessie | Staat versleuteld (AES-256-GCM, sleutel per cel, sessie-ID en OIN als AAD; [#796](https://github.com/pinkroccade/nl-portal/issues/796) opgelost). Restrisico: wie zowel Redis als de sessiesleutel van de cel heeft, leest de identiteit, en het BSN staat in het geheugen van de backend. Of de sleutel gescheiden van Redis blijft, volgt uit de assume-breach-analyse van epic [#1311](https://github.com/pinkroccade/nl-portal/issues/1311) | [#1311](https://github.com/pinkroccade/nl-portal/issues/1311) |
| WebKit in de CI-stack | De login in WebKit is niet bewezen zolang de stack geen https spreekt | [#788](https://github.com/pinkroccade/nl-portal/issues/788) |
| Geen alarmregel op het Redis-geheugen | De backend levert de gauge, de alarmregel is platforminrichting. Bij `noeviction` vallen logins uit als Redis vol zit | [#785](https://github.com/pinkroccade/nl-portal/issues/785) |
| Signicat-BSN (`nin`, `nin_type`) niet getoetst tegen echt verkeer | Blokkeert de eerste DigiD-productie-uitrol; de OIDC-broker (Signicat) heeft nog geen Signicat-specifiek realm-fragment | [#550](https://github.com/pinkroccade/nl-portal/issues/550) |

Verder: back-channel logout is best effort, een gemiste logout laat de sessie staan tot de eigen timeouts; DigiD Substantieel voldoet niet aan
ASVS 6.3.3 (L3), een vastgelegde afwijking (ADR 0022 besluit 12); de bestandsrechten van de sleutelmap zijn niet op Linux met een tweede uid getoetst.

## 8.2 Het ZGW-integratiepatroon

Elke ZGW-bron wordt vandaag ontsloten via een eigen Gradle-module met een eigen HTTP-client, eigen
auth-token-injectie en eigen statuscode-afhandeling (zie hoofdstuk 5.2 en de architectuurreview,
kandidaten 1-2). **Voor nieuwe functionaliteit die een nieuwe of uitgebreide ZGW-integratie behelst,
betekent dit vandaag: kopieer het patroon van een bestaande, vergelijkbare module.** Zodra de
review-kandidaat "één diepe HTTP-adapter" is doorgevoerd, verandert dit in: implementeer alleen de
resource-specifieke aanroepen tegen de gedeelde adapter.

## 8.3 Generieke foutafhandeling

Een generieke foutpagina is recent toegevoegd (zie `feat: generic error page` in de git-historie).

### GraphQL-foutcodes

`GraphQLExceptionHandler` zet elke fout uit een data fetcher om naar een GraphQL-fout met `extensions.code`.
De browser krijgt nooit de letterlijke melding van een onbekende fout: die kan een URL, query of
identificatie bevatten. De vastgelegde codes staan in
`backend/architecture-test/src/test/resources/foutcodes.snapshot`; `FoutcodesTest` faalt bij een nieuwe,
verdwenen of hernoemde code.

| Code | Betekenis | Extra velden |
|---|---|---|
| `UNAUTHENTICATED` | Geen identiteit: de sessie is verlopen of ongeldig. | |
| `GEEN_TOEGANG` | Wel een identiteit maar geen machtiging voor het gevraagde (403-semantiek). Vaste melding "Geen toegang"; REST geeft een 403 met dezelfde code. Services gooien daarvoor `GeenToegangException`. | |
| `MODULE_NOT_AVAILABLE` | De module staat uit. | `module` |
| `ENDPOINT_NIET_GEREGISTREERD` | Het endpoint is niet bij de module-gate geregistreerd. | |
| `MODULE_NIET_GECONFIGUREERD` | De module is voor de tenant niet ingesteld. | `correlatieId` |
| `TENANT_ONTBREEKT` | Het verzoek heeft geen tenant. | `correlatieId` |
| `KOPPELING_FOUT` | Een koppeling is niet beschikbaar of niet goed ingesteld. Dit geldt ook voor een bron die de machine-identiteit weigert (401 of 403): dat is nooit een sessiefout. De fijne oorzaak staat alleen in de log en de modulestatus, met hetzelfde `correlatieId` ([ADR 0030](../../development/adr/0030-koppelingen-een-implementatie-per-gedrag.md), besluit 6). | `correlatieId` |
| `AFVAL_*` | Een verwachte weigering van de afvalmodule met een vaste melding, zonder `correlatieId`. De codes staan op [Afval (Diftar)](../integraties/afval.md#foutgedrag). | |
| `ONBEKENDE_FOUT` | Elke fout die de handler niet kent. Vaste melding: "Er ging iets mis. Probeer het later opnieuw." | `correlatieId` |

Het faalbeleid voor bronnen (alleen een 404 is "niet gevonden", elke andere fout gaat door; een lijst slaat een mislukte bron over en markeert dat) staat in ADR 0003 en in `core/koppeling` (`KoppelingFaalbeleid.kt`). Twee ArchUnit-regels (`FaalbeleidRegels`) bewaken het, met een ratchet-lijst voor nog niet gemigreerde klassen.

De koppelingen zelf leggen de fijne oorzaak vast: `KoppelingClient` zet de modulestatus per aanroep, en de pager in core
(`pagesTotGrens`) geeft bij een bereikte paginalimiet een `Afgekapt`-uitkomst in plaats van een stil kortere lijst. Dat besluit,
de twee lagen foutcode en de regel dat een bron-401 of -403 nooit een sessiefout is, staan in
[ADR 0030](../../development/adr/0030-koppelingen-een-implementatie-per-gedrag.md) (*Geaccepteerd*).

Het `correlatieId` is een UUID (hetzelfde formaat als dat van `KoppelingException`) en staat ook in de
logregel van de fout. De beheerder zoekt daarop in de log en vindt tenant (OIN, via de MDC van
`TenantObservability`), GraphQL-pad en oorzaak. Bij `ONBEKENDE_FOUT` logt de handler de volledige
uitzondering (met stacktrace) één keer op ERROR; de overige interne fouten krijgen een waarschuwing
zonder stacktrace. De frontend toont de vaste melding met de referentie; het vertalen van codes naar
teksten volgt in #712.

### REST-fouten

Een REST-controller erft `RestFaalbeleid` (`core/koppeling`) en geeft geen eigen foutbody. De fout is
`application/problem+json` volgens RFC 9457 (`RestProbleem`), met `status`, `title`, `detail` en de extension members `code` en
`correlatieId`, dezelfde codes als in de snapshot. Dat besluit staat in [ADR 0031](../../development/adr/0031-rest-fouten-als-problem-json.md)
(*Voorgesteld*). **Niet geverifieerd:** of Jackson in de volledige applicatie de extension members op het hoogste niveau
serialiseert; dat is alleen met `WebTestClient` op een controller aangetoond, en de integratietests (Docker) zijn niet gedraaid.

## 8.4 Internationalisatie

`@nl-portal/nl-portal-localization` verzorgt vertalingen; componenten gebruiken translation-ID's
(bijv. `pageTitles.${slug}Mutate`, zichtbaar in de architectuurreview-kandidaat over
`ThemeMutatePage`/`ThemeHistoryPage`). Nieuwe klant-gerichte tekst hoort via een translation-ID te
lopen, niet als hardcoded string.

## 8.5 Testen

- **Ingang**: `mise run test`, `mise run lint` en `mise run arch-check` vanaf de repo-root dekken
  backend en frontend tegelijk; `mise tasks` toont de taken per kant. Zie `CONTRIBUTING.md`.
- **Backend**: `mise run backend:test` draait de unit-tests, `mise run backend:integration-test` de
  integratietests; die hebben geen database nodig; alleen de `zgw:openklant`-tests starten via de
  Gradle docker-compose-plugin een OpenKlant-container (Docker moet dan draaien). De CI-poort
  `mise run backend:check` draait beide via `./gradlew build`.
- **End-to-end**: `mise run e2e:test` start de quickstart-stack met de smoke-images en draait de Playwright-suite (login in Chromium en Firefox, cross-tenant-scenario's, back-channel logout); `mise run keycloak:bff-login-test` en `keycloak:integration-test` toetsen de BFF en het realm-contract (ingebouwde mappers, ADR 0035) tegen een echte Keycloak. Alle drie vragen Docker en draaien niet in `mise run test`.
- **Frontend**: `mise run frontend:test` (vitest, workspace-breed via `vitest.workspace.ts`) en
  `mise run frontend:lint` (ESLint en Stylelint); de CI-poort `mise run frontend:check` voegt
  build, typecheck, Prettier en het bundelbudget (`frontend:bundelbudget`) toe.
- **Observatie uit de architectuurreview**: de ZGW-HTTP-clients hebben vandaag geen test-dubbel
  (geen tweede adapter), dus geen unit test die een foutscenario simuleert zonder een live ZGW-API.
  Dit is zowel een hoofdstuk-10-testbaarheidsrisico als hoofdstuk-11-technische-schuld.

## 8.6 Kwaliteits- en beveiligingspoorten in CI

- **SonarCloud** (`sonarcloud.yml`) — codekwaliteit or draait niet op fork-PR's (zie
  `fix(ci): don't run sonar scans from fork PRs`).
- **OWASP Dependency-Check** (`dependency-check.yml`, met uitzonderingen in
  `backend/cve-exclusions.xml`) — bekende kwetsbaarheden in dependencies.
- **Renovate** (`.github/renovate.json`) — geautomatiseerde dependency-updates (zie deliverable 4).
- **SBOM-generatie** bestaat al voor de backend-release (`anchore/sbom-action` in
  `_stage-be.yml`, CycloneDX-JSON als GitHub-Release-asset) maar is backend- en
  release-only, en nergens gedocumenteerd als ontwikkelaarsworkflow (zie deliverable 5).

## 8.7 Copyright-headers

Elk backend- (`.kt`/`.kts`) en frontend-bestand (`.ts`/`.tsx`/`.js`/`.jsx`) draagt een EUPL
1.2-header, afgedwongen door Spotless (backend) resp. een ESLint-regel + Husky (frontend). Bestanden
uit NL Portal houden de Ritense-header; nieuwe bestanden krijgen de PinkRoccade-header
([ADR 0015](../../development/adr/0015-copyright-headers-pink-edition.md)). Zie `CONTRIBUTING.md`
voor de exacte tooling.

## 8.8 Feature flags

Gedrag dat per omgeving of tenant moet kunnen verschillen, wordt gestuurd met feature flags
([ADR 0014](../../development/adr/0014-feature-flags-via-openfeature.md)). De backend evalueert flags
via de open standaard OpenFeature; `FeatureGate` (module `core`) is het enige aanspreekpunt voor
featurecode. Zonder aparte flag-voorziening gebruikt NL Portal een flagbestand (flagd-formaat) dat
via een rolling update wordt uitgerold, niet via hot reload; een andere OpenFeature-provider sluit je aan met een eigen bean.

- **Typen**: ops (runtime-gedrag), permission (toegang; bij twijfel geweigerd), experiment en release
  (kortlevend). Flagsleutels hebben het formaat `<type>.<module>.<naam>`.
- **Evaluatiecontext**: `FeatureContextFactory` bouwt per request een context (tenant, omgeving,
  en gebruikerstype). De tenant is de OIN uit de `TenantContext`; zonder tenant is er geen context. De context wordt expliciet aan elke evaluatie
  meegegeven, niet thread-gebonden opgeslagen, en bevat nooit persoonsgegevens en geen gebruikers-id;
  een gebruiksgeval voor targeting per burger vraagt een eigen besluit (ADR 0020).
- **Frontend**: de uitkomst voor de frontend komt via `GET /api/public/frontend`; de browser praat
  nooit met een flag-systeem.
- **Nu flag-gedreven**: alle frontend-toggles (`ops.frontend.*`) en de module
  berichten (permission-flag `permission.berichten.enabled`). Eén centrale `ModuleGate` (module `core`) beslist per request
  en per tenant: een GraphQL-instrumentation (`:graphql`) en een REST-WebFilter (`core`) laten elk endpoint dat bij de gate is
  geregistreerd (`@ModuleEndpoint`) door de gate lopen, een endpoint zonder registratie weigert (deny by default), en een
  ArchUnit-regel bewaakt de registratie. Een module is bruikbaar als de flag voor de tenant aan staat én het tenantbestand de
  configuratie bevat; de `modules`-lijst en de modulematrix op de beheerpoort volgen dezelfde beoordeling. Een module-flag
  declareert de flags die hij vereist (berichten vereist documentenapis); een uitgeschakelde afhankelijkheid maakt de module
  fail-closed niet beschikbaar; zie [het patroon](../../development/workflows/module-gate-patroon.md). Alle backendmodules staan
  op de gate (#521, #664, [ADR 0026](../../development/adr/0026-least-functionality-in-een-gedeelde-runtime.md)).
- **Afval**: de permission-flag `permission.afval.enabled` zet de module aan; de ops-flag `ops.afval.zoeken-op-verblijfsobject` (standaard uit) kiest het zoekpad. Zie [Afval (Diftar)](../integraties/afval.md#featuretoggles-en-configuratie).
- **Grens**: credentials en andere secrets horen niet in een flag-systeem.

## 8.9 Tenantscheiding en configuratiemodel

> **Geaccepteerd (2026-11-21); applicatiekant gebouwd.** Uitgewerkt in
> [ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md). De runtime bedient meerdere tenants
> (tenantresolutie, tenantbestand, koppelingenregister, modulegate, BFF per tenant). Wat niet in deze repository zit, is de
> inrichting van cellen, gitops-uitrol, Gateway API en de gedeelde Keycloaks (7.4). Het thema van de gemeente wordt pas
> toegepast na het inloggen: de inlogpagina toont het neutrale basisthema ("Correctie na de bouw" in ADR 0021, onder *Voor de frontend*).

- **Tenantresolutie.** Het hostdomein bepaalt de tenant (allowlist van domein naar OIN; een onbekend domein
  geeft 404, nooit een standaardtenant). De tenant leeft in de Reactor Context, niet in een `ThreadLocal`.
  Bij de callback moet de issuer van het ID-token bij de tenant van de host horen, en de sessie draagt de tenant (OIN) als
  attribuut; een sessie op de host van een andere tenant is ongeldig (401, securityevent). De issuer is de tenantbinding, er komt geen aparte tenant-claim bij.
- **Identiteit.** Een realm per tenant op de publieke ID-broker, gegenereerd uit één template. De runtime
  vertrouwt alleen issuers uit de tenantconfiguratie (onder `KEYCLOAK_BROKER_URL`) en nooit de private ID-broker (zie ook 8.1).
- **Per-tenant clientregister.** Een onveranderlijk register `OIN naar koppelingen` (`KoppelingRegister` in
  `core.koppeling`), bij opstarten volledig gebouwd (alle clients, limieten en circuit breakers; een koppeling zonder volledige configuratie staat er niet in en telt als niet geconfigureerd, een ongeldige URL laat het opstarten falen). `registry.current(module)` leest de tenant uit de Reactor Context
  (zonder tenant volgt een fout, nooit een standaardtenant) en geeft de `KoppelingClient` van die tenant. De client
  is de enige weg naar een bron: ophalen en muteren met de authenticatie van de koppeling, één foutvorm volgens
  RFC 9457 (`KoppelingException`; gesynthetiseerd bij een niet-conforme bron, een netwerkfout of een 502), één
  `ResultPage` met één pager (`pagesTotGrens`: een uitkomst `Volledig` of `Afgekapt`, een limiet op pagina's van core, en
  `getAllPages` die een afkap als fout geeft), een passieve **modulestatus** per (OIN, module, koppeling) die de client zelf vastlegt
  (een 401 of 403 van de bron is `TOEGANG_GEWEIGERD` en nooit een sessiefout; zie [ADR 0030](../../development/adr/0030-koppelingen-een-implementatie-per-gedrag.md)), **host-binding** (een absolute URL, zoals `next`, wordt alleen gevolgd onder de basis-URL van
  dezelfde koppeling: schema, host, poort en padprefix; anders een fout zonder aanroep en dus zonder credentials;
  redirects worden nooit gevolgd: de connector van elke koppeling staat in code op niet-volgen, onafhankelijk van `spring.http.clients.redirects`; padtekens `;` en gecodeerde `/`, `\`, NUL en `%` worden geweigerd), en een limiet op gelijktijdige aanroepen plus een circuit breaker per tenant en
  koppeling (Resilience4j; standaardwaarden onder `nl-portal.koppeling-resilience`; alleen storingen van de bron
  tellen, een 4xx of eigen weigering niet). Een grote download (`getStream`) heeft een eigen limiet (`maxGelijktijdigeStromen`), zodat lopende downloads de metadata-aanroepen niet verdringen; de circuit breaker en de timeout beoordelen alleen tot de eerste respons, daarna geldt een stiltetimeout tussen twee brokken die niet als storing van de bron telt. Een client hoort bij één tenant en weigert een aanroep in de context van een andere tenant. Er worden geen headers of bodies gelogd en foutdetails van een bron gaan niet naar de
  browser: het bericht van een `KoppelingException` is generiek met een correlatie-ID, en de GraphQL-foutafhandelaar
  toont alleen dat. Koppelingen staan per tenant in het tenantbestand (`koppelingen.<naam>`, zie de volgende bullet); het register bouwt `perTenant` uit `TenantDefinition.koppelingen`.
  Alle modules zijn gemigreerd (T9 tot en met T21; openproduct, T17, als laatste). Er is geen `nl-portal.koppelingen` meer: de koppelingen per tenant komen uit het tenantbestand, en er is geen startweigering voor een niet-gemigreerde module.
  Architectuurchecks (`backend/architecture-test`, `HttpClientRules`) bewaken dat buiten `core.koppeling` niemand een
  `WebClient` (of `RestClient`, `RestTemplate`, het JDK-`HttpClient`, OkHttp, Apache of Jetty) bouwt of kent, `wiretap` aanzet, verzoekdetails logt of een `KoppelingClient` in een veld bewaart; elke regel heeft een overtredende fixture. De enige uitzondering is `core.modulestatus`, dat alleen het type `ExchangeFilterFunction` kent (alleen vrijgesteld van de typeregel, niet van de andere). De uitzonderingenlijst `NOT_YET_MIGRATED` is verwijderd: de regels gelden zonder vrijstelling voor alle productiecode (het mechanisme met een ratchet blijft in de bewijstests van `HttpClientRules`).
- **Modulegegevens en koppelingen in het tenantbestand.** Een module draagt zijn getypeerde configuratieklasse bij met de SPI
  `TenantModuleConfiguratie<T>` (`core.tenancy`): naam, Kotlin-dataclass en eigen validatieregels. De bijdrage wordt gevonden via
  `ServiceLoader` (`META-INF/services`), dus ook de validator-CLI zonder Spring neemt hem mee; schema, loader en opstartvalidatie
  lezen dezelfde bijdrage en core kent de module niet. `modules.<naam>` staat onder die sleutel in het tenantbestand en komt gebonden
  in `TenantDefinition.modules` (`tenant.module<T>()`; `TenantDirectory.module<T>()` leest de tenant uit de context). Een module die niet
  op het klassenpad staat is een onbekende eigenschap en weigert het opstarten. `koppelingen.<naam>` (url, auth, leverancier, versie) volgt hetzelfde pad:
  geheimen zijn alleen een `GeheimVerwijzing` (de naam in de secret store, opgelost via `GeheimenBron`, standaard `nl-portal.geheimen.<naam>` uit
  de omgeving). Elke verwijzing valt onder de naamruimte van de eigen OIN: de naam begint met `<oin>.` (of `<oin>-`, `<oin>_`) en een sleutelbestand staat in een
  map `<oin>` (ADR 0021 besluit 4 punt 5); loader en validator-CLI weigeren een verwijzing naar een andere OIN (`GEHEIM_VAN_ANDERE_TENANT`). Het register is bij
  opstarten volledig: ook elk geheim in `modules.<naam>` wordt opgelost (de melding noemt OIN en veld, nooit de naam of waarde), en `url` en `tokenUrl` zijn in
  productie alleen `https`. Dezelfde regels draaien in de testhulp (`KoppelingRegister.bouwUitTenants`). Een waarde die geen naam is, een onvolledige koppeling (per auth type de verplichte velden), een ongeldige url of een geheim dat in de secret
  store ontbreekt weigert het opstarten, met de OIN in de melding (story 14). Credentials (elke `GeheimVerwijzing`, en elk veld met `@NietErfbaar`)
  worden nooit uit de gedeelde basis geërfd (story 11). Het gepubliceerde schema (`backend/schema/tenant.schema.json`) wordt in `:app` gegenereerd,
  waar alle modules op het klassenpad staan.
  Auth-type `geen` is een bewuste keuze voor een bron achter de cloud gateway (die per gemeente zelf authenticeert); een weggelaten `auth` blijft een weigering.
  `ModuleContext` geeft een module naast de koppelingnamen ook de auth-headernamen per koppeling, zodat een moduleregel een botsing bij het opstarten weigert.
  Een module staat aan per tenant via `permission.<module>.enabled`.
  **Wat startup-bound blijft** (de gate werkt per request en raakt dit niet): de HTTP-clients en koppelingsregister, de security filter chain, het GraphQL-schema, de property-binding, het tenantbestand en de virusscan (`nl-portal.config.virusscan.clamav.enabled`). De beans van alle modules worden altijd geregistreerd.
  `GraphQLExceptionHandler` toont een module- of tenantfout (`ModuleNotConfiguredException`, `TenantContextMissingException`, `KoppelingConfiguratieException`) met een generieke code en melding; de details staan alleen in de log.
- **Catalogi API per tenant en zaaktype-uitsluiting.** De Catalogi API is een gewone koppeling per tenant (`koppelingen.catalogiapi`, geen `modules.catalogiapi`);
  `CatalogiApiClient` haalt per aanroep `register.current("catalogiapi")` op en bewaart niets. De uitgesloten zaaktypen (`modules.zaken.bronnen.<sleutel>.uitgeslotenZaaktypen`, per zaakbron) werken op drie plekken:
  het bronfilter `zaaktype__not_in` met zaaktype-URL's uit de Catalogi-koppeling van de tenant, een nafilter op zaaktype-UUID in de lijst, en een controle in `ZaakToegang`, die het detail en de
  documentdownload delen (een weigering is `GeenToegangException`, dus `GEEN_TOEGANG`, ook als de bron de zaak teruggeeft). Een zaaktype-URL zonder herkenbare UUID geldt als uitgesloten (gesloten falen). De koppeling-URL moet gelijk zijn aan de
  canonieke zaaktype-URL's in de Zaken API; anders filtert de bron niets en corrigeert alleen het nafilter, waardoor het totaal en de paginering afwijken.
  Met meer zaakbronnen per tenant geldt dit per bron: de uitsluitingen en de catalogi-koppeling (`modules.zaken.bronnen.<sleutel>.koppelingen.catalogi`) horen bij die bron, en dezelfde UUID in een andere bron betekent niets.
- **Drie lagen configuratie.** Het *tenantbestand* (Git: domeinen, URL's, thema, verwijzingen naar secrets;
  rolling restart), de *flag* (alleen aan/uit per module en tenant; `permission.<module>.enabled`, ook via een rolling restart) en de *secret store* (de secrets
  zelf, via ESO). Een module is bruikbaar als configuratie aanwezig is én de flag aanstaat. Zie
  [Tenantbestand, flag en secret store](../../hosting-en-configuratie/tenantbestand-flag-en-secret-store.md).
- **Geen hot reload, geen uitzondering.** Wijzigingen in tenantconfiguratie, secrets en flags gaan altijd via
  een rolling restart van de eigen cel (ADR 0014 punt 7). Flags dragen alleen aan/uit, geen configuratie en
  geen beveiligingsbesluiten.
- **Gedeelde publieke ID-broker.** Een gedeelde afhankelijkheid van alle cellen en een geaccepteerd risico,
  met eigen HA en een herstelplan; een cel belooft geen hogere beschikbaarheid dan de broker.
- **Logging.** De tenant (OIN) hoort in elke logregel (BIO 8.15.01, ASVS 16.2.1); de uitwerking van
  observability per tenant is nog niet besloten.

## 8.10 Zaakbronnen: samenvoegen en foutgedrag {#zaakbronnen-samenvoegen-en-foutgedrag}

Een tenant kan meer dan één ZGW-zaakbron hebben (zie [Zaak](../integraties/zaak.md#zaakbronnen)). De zakenlijst is één
samengestelde lijst. Dit concept beschrijft de beslissingen; de eisen en hun stand staan in het
[threat model zaakbronnen](../integraties/zaakbronnen-threat-model.md#stand).

- **Eén ingang per bron.** Elke aanroep naar een bron loopt via `ZaakBronnen`. Die zoekt een bronsleutel alleen op in
  `modules.zaken.bronnen` van de tenant uit de coroutine-context; een onbekende sleutel weigert zonder enige aanroep. Een
  zaak draagt zijn bron mee, gezet door de seam. Een vervolgresolver (status, zaaktype, documenten, resultaat) gebruikt de
  bron van de ouder-zaak, nooit een argument.
- **Toegang per bron.** `ZaakToegang` beslist voor één bron of een zaak zichtbaar is: het bereik van die bron
  (`zaaktypenPerBron` voor een leesbron), de gevraagde zaaktypen als doorsnede (nooit als vervanging), de uitgesloten
  zaaktypen en de bronorganisatie. Lijst, detail en documentdownload delen die beslissing. Een weigering is één
  `GeenToegangException`, dus `GEEN_TOEGANG`.
- **Samenvoegen.** `ZakenLijst` vraagt elke bron parallel om de eerste `page × pageSize` zaken, elk binnen de deadline van
  die bron. De uitkomsten worden samengevoegd op startdatum aflopend met een vaste tiebreak. Een bron die faalt, staat in
  `ontbrekendeBronnen` en de rest van de lijst blijft staan. Alleen als alle bronnen falen, volgt de bestaande
  `KOPPELING_FOUT` (zie 8.3). `pageSize` is begrensd op 50 en `page × pageSize` op 500, vóór elke aanroep.
- **Hoofdbron.** `modules.zaken.hoofdbron` is verplicht bij meer dan één bron. De hoofdbron geldt voor een verwijzing zonder
  bron en voor `zaaktypen` in `modules.machtigingsbereik`.
- **Foutgedrag.** Een bronfout geeft een ontbrekende bron met een `reden` uit een gesloten lijst. De melding en de log
  bevatten geen BSN, zaak-URL of foutdetail van de bron; de log noemt bronsleutel, soort en correlatieId. Een weigering van
  een zaak verraadt niet of de zaak bestaat. `ZAKEN_PAGINERING_ONGELDIG` is een vaste code in `foutcodes.snapshot`.
- **Cache per tenant en bron.** `CatalogusCache` (Caffeine, in-process) bewaart alleen de vier catalogussoorten. De sleutel is
  de tenant (OIN), de bronsleutel, de soort en de volledige URL, zodat geen enkele tenant of bron het antwoord van een
  ander ziet. De cache is vluchtig en begrensd: dat past bij [ADR 0017](../../development/adr/0017-vluchtige-state-toegestaan.md)
  en, omdat de runtime gedeeld is tussen tenants, bij [ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md).
  Fouten worden niet bewaard. Er is geen server-side cache van het overzicht of het detail.

## 8.11 Patronencatalogus

De architectuurpatronen van NL Portal, elk met het besluit waar het vandaan komt. `BouwstenenFitnessTest` faalt op
een patroon zonder ADR of met een ADR die niet bestaat. De bouwstenen die de patronen invullen staan in
[5.7](./05-bouwblokkenzicht.md#57-bouwstenen-in-togaf-termen).

<!-- BEGIN patronen -->
| ID | Patroon | Probleem dat het oplost | Besluit |
|---|---|---|---|
| PAT-01 | Backend-for-frontend | De browser mag geen tokens of geheimen vasthouden; de backend is de enige OIDC-client en houdt de portaalsessie | [ADR 0022](../../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md) |
| PAT-02 | Gedeelde multi-tenant runtime met cellen | Eén codebase en één image voor alle klanten, met tenantscheiding en begrensde impact per cel | [ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) |
| PAT-03 | Centrale modulegate, deny by default | Een uitgeschakelde module antwoordt niet, ook niet als een resolver de controle vergeet | [ADR 0026](../../development/adr/0026-least-functionality-in-een-gedeelde-runtime.md) |
| PAT-04 | Diepe koppelingsclient | Eén plek voor host-binding, limieten, foutafhandeling en circuit breaker richting een bronsysteem | [ADR 0030](../../development/adr/0030-koppelingen-een-implementatie-per-gedrag.md) |
| PAT-05 | Feature flags via OpenFeature | Functionaliteit per tenant aan- en uitzetten zonder leverancierskoppeling en zonder persoonsgegevens in de context | [ADR 0014](../../development/adr/0014-feature-flags-via-openfeature.md) |
| PAT-06 | Stateless backend met vluchtige state | Geen database in de backend; alleen vluchtige, begrensde state (sessie, cache) | [ADR 0013](../../development/adr/0013-stateless-backend-zonder-database.md) |
| PAT-07 | REST-fouten als problem+json | Eén foutformaat voor REST, machineleesbaar en zonder interne details | [ADR 0031](../../development/adr/0031-rest-fouten-als-problem-json.md) |
| PAT-08 | Upstream Keycloak als ID-broker met claimcontract | Inloggen via een standaardcomponent zonder eigen image; de BFF leest alleen vastgelegde claims | [ADR 0034](../../development/adr/0034-upstream-keycloak-zonder-eigen-image.md) |
| PAT-09 | Generieke Helm-child-chart | Een gemeente rolt uit met een chart die de basis-chart verfijnt in plaats van kopieert | [ADR 0025](../../development/adr/0025-helm-chart-in-app-repo-als-generieke-child-chart.md) |
| PAT-10 | Gedeelde datalaag en fouttaxonomie in de frontend | Eén manier om gegevens op te halen en fouten te tonen in alle schermen | [ADR 0028](../../development/adr/0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md) |
| PAT-11 | Assume breach | Ontwerpen voor het geval één laag valt, naast de ASVS-eisen | [ADR 0032](../../development/adr/0032-assume-breach-als-aanvulling-op-asvs.md) |
<!-- END patronen -->
