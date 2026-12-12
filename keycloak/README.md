# NL Portal Keycloak-image

Een eigen Keycloak-image met de NL Portal-provider: drie identity-provider-mappers die gegevens van de inlogmiddelen
(DigiD via SAML, wallet via OIDC) in een **sessienotitie** van de gebruikerssessie zetten. De client-mapper "User Session
Note" van `nl-portal-backend` zet de notitie als claim in het ID-token. Besluit en achtergrond: epic #499, ticket #527,
prototype #500 (`site/development/research/prototype-digid-wallet-claims.md`).

Besluit (#527, eerste acceptatiecriterium): **eigen provider in een eigen image**, zoals het prototype bewees. Keycloak
26.8 heeft geen ingebouwde mapper voor de `AuthnContextClassRef` van de assertion, en de ingebouwde BSN- en wallet-mappers
zetten bij een latere login in dezelfde Keycloak-sessie niet altijd opnieuw een notitie. De tussenbroker-variant blijft
het terugvalplan (zie "Terugvalplan").

## Mappers

| Mapper-id | Bron | Configuratie | Gedrag |
|---|---|---|---|
| `nlportal-saml-authncontext-note-mapper` | `AuthnContextClassRef` van de gevalideerde SAML-assertion | `note` (bijv. `acr`) | Leeg bij een `AuthnStatement` zonder `AuthnContextClassRef`; faalt bij nul of meer dan een `AuthnStatement`, of als het statement dat Keycloak los in de context zet niet dat van de assertion is |
| `nlportal-saml-attribute-note-mapper` | SAML-attribuut | `attribute.name`, `note` | `String` of `NameID`; leeg bij ontbrekend attribuut; faalt bij meer dan een waarde (ook dubbel attribuut), een attribuut zonder waarde, lege waarde, ander type (zoals `EncryptedID`), een waarde die zelf markup is (Keycloak levert een onbekend kindelement als tekst) of een versleuteld attribuut |
| `nlportal-oidc-claim-note-mapper` | claim van het ID-token van de wallet | `claim.name`, `note` | Leeg bij ontbrekende claim in het gevalideerde ID-token (nooit uit access token of userinfo); faalt bij een claim die geen enkele tekstwaarde is |

Gemeenschappelijk (basisklasse `SessionNoteMapper`): **elke login zet de notitie expliciet** (de waarde of een lege tekst), zodat een waarde van een eerdere
login in een hergebruikte Keycloak-sessie niet blijft staan. De waarde wordt als tekst in de contextdata onthouden omdat
Keycloak bij de eerste login de context serialiseert en de assertion dan verloren gaat. Een lege of ontbrekende `acr` is een
weigering bij de callback (#506); de mapper verzint nooit een niveau.

### Wat leeg betekent en wanneer de login faalt

| Situatie | AuthnContextClassRef | SAML-attribuut | OIDC-claim |
|---|---|---|---|
| Bron ontbreekt (geen attribuut, geen claim, geen `AuthnContextClassRef`) | leeg | leeg | leeg |
| Lege of niet-tekstwaarde, meer dan een waarde | n.v.t. | **faalt** | **faalt** |
| Geen assertion of ID-token in de context en geen eerder onthouden waarde | **faalt** | **faalt** | **faalt** |
| Ontbrekende `note`, `attribute.name` of `claim.name` in de mapperconfiguratie | **faalt** | **faalt** | **faalt** |

Leeg is bewust een geldige uitkomst voor een ontbrekend attribuut (een gewone burger heeft geen `LegalSubjectID`); de
callback van #506 weigert een lege of ontbrekende `acr`. Een attribuut dat er wel is maar geen geldige waarde heeft, is
een fout. Er is geen validatiehaakje in de mapper-SPI, dus een fout in de configuratie geeft bij de eerste login een
duidelijke melding in plaats van bij het opslaan.

### Vertrouwensgrens: de SAML-mappers eisen een gecontroleerde handtekening

De waarde (niveau, BSN) is alleen te vertrouwen als Keycloak de handtekening op de assertion heeft gecontroleerd. De twee
SAML-mappers (`SamlSessionNoteMapper`) laten de login daarom falen als de koppeling niet zo staat: `validateSignature`
aan, `wantAssertionsSigned` aan en een vastgepind `signingCertificate`. Anders kon iedereen die een SAML-response naar het
endpoint van de broker post een willekeurig niveau en BSN in het token zetten. De realm-template (#505) moet die drie
instellingen per koppeling zetten; de mapper is het vangnet als iemand ze in de beheerconsole uitzet.

De integratietest (`handmatig.test.mjs`, met een eigen IdP die assertions ondertekent) bewijst met Keycloak 26.8.2: een
ongetekende assertion, een assertion met een andere sleutel, een response met een ondertekende en een ongetekende
assertion, een ondertekende assertion verstopt in `Extensions` of `Advice` (signature wrapping) en een opnieuw geposte
assertion worden door Keycloak zelf geweigerd; twee `AuthnStatement`s met verschillend niveau en een koppeling met
verkeerde instellingen worden door de mapper geweigerd. Deze set is verplicht bij elke Keycloak-bump.

Client-mapper op `nl-portal-backend`: `oidc-usersessionmodel-note-mapper`, notitie `acr`, claim `acr`, alleen in het
ID-token; de standaard client scope `acr` gaat van de client af (anders schrijven twee mappers dezelfde claim).

## Bouwen en testen

Alles via mise, vanuit de repo-root (`mise tasks` toont ze):

```shell
mise run keycloak:test               # unit-tests van de mappers (JUnit, tegen de echte Keycloak-klassen)
mise run keycloak:build              # provider-jar: keycloak/provider/build/libs/nlportal-keycloak-provider.jar
mise run keycloak:check-version      # Dockerfile en provider-build gebruiken dezelfde Keycloak-versie, basisimage op digest
mise run keycloak:image              # image nl-portal-keycloak:dev (vereist Docker)
mise run keycloak:integration-test   # eigen image tegen een echte Keycloak met gesimuleerde DigiD en wallet (vereist Docker)
mise run keycloak:bff-login-test      # echte BFF-login: backend (bootRun) tegen Keycloak uit de dev-compose, gedreven door een Node-browser (vereist Docker; poorten 8080, 8082, 6379 vrij)
mise run keycloak:verify-dependencies  # verification-metadata.xml opnieuw genereren na een dependencywijziging
mise run sbom:keycloak-image         # CycloneDX-SBOM van het image
mise run security:keycloak-vuln-scan # grype op de SBOM (faalt op high/critical met een beschikbare fix)
```

`keycloak:build` en `keycloak:test` zitten in `mise run build` en `mise run test`; `keycloak:check-version` in
`mise run lint`. De integratietest draait niet in `mise run test` (Docker). Hij gebruikt vaste hostpoorten (18080 Keycloak, 18081 BFF-callback,
18082 eigen IdP): de realms noemen die poorten in hun URL's, dus twee runs tegelijk botsen; draai er een per machine.

### Versie-gelijkheid en basisimage op digest

`keycloakVersion` in `provider/gradle.properties` is de versie waartegen de provider compileert (de Keycloak-jars staan
`compileOnly`: ze komen uit het image). `Dockerfile` heeft `ARG KEYCLOAK_VERSION` en `ARG KEYCLOAK_DIGEST`; het basisimage
staat op digest, niet op tag. De build faalt bij verschil, op twee plekken: `keycloak:check-version` (lint) vergelijkt de
bestanden, en de Dockerfile controleert dat het basisimage de jar van die versie bevat. Bij een Keycloak-bump wijzig je
versie, digest en `gradle.properties` samen en draai je `keycloak:verify-dependencies`.

**De mappertests zijn verplicht bij elke Keycloak-bump**: `keycloak:test` en `keycloak:integration-test`. De mapper-SPI is
bij Keycloak intern gemarkeerd (waarschuwing `KC-SERVICES0047`), dus een patchrelease kan hem breken.

**Renovate en CI (#524):** twee regex-managers in `.github/renovate.json` lezen `KEYCLOAK_VERSION` en `KEYCLOAK_DIGEST` uit de
Dockerfile en `keycloakVersion` uit `gradle.properties` als update van `quay.io/keycloak/keycloak`. Minor-, patch- en digestupdates komen
in een eigen groep `keycloak` (één PR met alle drie de plekken, buiten de wekelijkse bundel "all non-major dependencies"); een major
krijgt een eigen PR via de major-regel. Een packageRule zet de standaard gradle-manager uit voor `org.keycloak:*`: de Keycloak-jars in
`provider/build.gradle.kts` volgen `keycloakVersion`, en een tweede voorstel via Maven Central zou in de bundel "all non-major dependencies" belanden en
uit de pas lopen met het basisimage. Die PR draait de verplichte CI-job `keycloak` in `ci.yml` (`keycloak:test`,
`keycloak:check-version`, `keycloak:integration-test`, `security:keycloak-vuln-scan`) en de smoke-stack (`keycloak-stack`): wijzig je
`keycloak/`, dan draaien ze ook, en `ci-required` aggregeert ze. Lees bij elke bump de release notes (de mapper-SPI is intern) en draai na een
bump van de provider-dependencies `keycloak:verify-dependencies`. Renovate-PR's met een Keycloak-update kunnen `verification-metadata.xml`
niet zelf bijwerken: de CI-job faalt dan met een verificatiefout en je genereert het bestand met de hand.

### Build van de provider

`keycloak/provider` is een eigen Gradle-build buiten `backend/` (geen Spring-dependency-management of ArchUnit-lagen in de
SPI), maar gebruikt de wrapper van `backend/` (`../../backend/gradlew`): de Gradle-versie komt dus van de backend en
`backend/gradle.properties` geldt hier niet. Bumpt de backend Gradle, draai dan ook `keycloak:build`, `keycloak:test` en
`keycloak:verify-dependencies`. De Java-bron compileert met `-Xlint:all -Werror`; een aparte formatteringscontrole (Spotless)
is er niet, omdat die extra build-dependencies in `verification-metadata.xml` zou brengen voor een handvol klassen.

### Image

Multi-stage: provider erin, `kc.sh build` met `KC_DB=postgres` en `KC_HEALTH_ENABLED=true` (geoptimaliseerde start, geen
`start-dev`), start met `start --optimized`, expliciet `USER 1000` (`keycloak:check-version` controleert dat). Code (`bin`, `conf`, `lib`, `providers`, `themes`) is van root en alleen leesbaar voor het proces; alleen `data/` is schrijfbaar, zodat een gecompromitteerd proces zijn eigen
providers niet kan overschrijven (`integratietest/image-rechten.test.mjs` probeert dat in het gebouwde image als uid 1000 en moet falen; `start --optimized` start met deze rechten). Het label `nl.nlportal.keycloak.provider.sha256` bevat de sha256 van de provider-jar in het image. De bouwopties zijn vastgelegd in het
image; wie andere opties wil moet het image opnieuw bouwen. Runtime-instellingen (database, hostname, admin) blijven
omgevingsvariabelen.

**Alleen `start --optimized`.** Een gewone `start`, of een bouwoptie die afwijkt van het image (bijvoorbeeld `KC_HTTP_RELATIVE_PATH` of een andere
`KC_DB`), laat Keycloak zichzelf opnieuw bouwen. Dat faalt bewust: `lib/quarkus` is niet schrijfbaar voor het proces, zodat een
gecompromitteerd proces geen code kan wijzigen. Zet zo'n optie in de Dockerfile en bouw het image opnieuw. Keycloak draait dus op
het pad `/` (geen `/auth`): de compose-stack en de backend- en frontendconfiguratie gebruiken `http://localhost:8082`.

## Supply chain

- SBOM en scan van het eigen image: `sbom:keycloak-image` en `security:keycloak-vuln-scan`. De provider-jar heeft geen
  runtime-dependencies; het image-SBOM omvat Keycloak, het besturingssysteem en de provider.
- Bekende treffers bij 26.8.2 (basisimage, niet van de provider): `guava 33.6.0-jre` (GHSA-xxph-c9ww-hj94, fix 33.7.2: moet
  Keycloak upstream bumpen) en `sqlite-libs 3.34.1-11.el9_8` (drie High: CVE-2026-119586, CVE-2026-119379, CVE-2026-119373). Voor
  sqlite bestaat een fix (`3.34.1-12.el9_9`), maar die zit nog niet in een Keycloak-release op een nieuwer basisimage (26.8.2 is de
  huidige tag). `java-21-openjdk-headless` heeft geen beschikbare fix. De scan gebruikt `--only-fixed`.
  Daarbij komt `glibc` 2.34-290.el9_9 (CVE-2026-136270, High, lokale rechtenescalatie via setuid-programma's; fix 2.34-290.el9_9.2) met drie RPM-pakketten, tijdelijk tot 2026-12-31 geaccepteerd: het image bevat geen setuid- of setgid-bestanden (het Dockerfile haalt die bits eraf, de integratietest bewaakt het). Deze image is bedoeld voor ontwikkeling; draai hem elders met `allowPrivilegeEscalation: false` en `capabilities.drop: [ALL]`.
  Alle uitzonderingen staan in `keycloak/.grype.yaml`, met reden en vervaldatum: guava tot 2027-01-31 (geen native
  deserialisatie van onvertrouwde bytes via de publieke poorten; verwijder de regel zodra een Keycloak-patch guava 33.7.2 of nieuwer
  meelevert) en de drie sqlite-bevindingen **tijdelijk tot 2026-12-31** (Keycloak gebruikt PostgreSQL en niet libsqlite3; niet
  geverifieerd of een proces de bibliotheek laadt; herzie bij elke Keycloak-bump, verwijder de regels zodra een release de fix
  meelevert). Na de vervaldatum faalt de job `keycloak` tot de uitzondering is herzien. Een nieuwe treffer laat de scan dus falen.
- Dependencies van de provider-build (alleen Keycloak-jars en testbibliotheken) staan in `provider/gradle/verification-metadata.xml`.
- **CI-poort (`ci.yml`, job `keycloak`):** bij elke wijziging onder `keycloak/` draaien `keycloak:test`, `keycloak:check-version`,
  `keycloak:integration-test` en `security:keycloak-vuln-scan` (SBOM `keycloak/sbom.cyclonedx.json` als artefact `keycloak-image-sbom`).
  Dezelfde job zit dus in elke Keycloak-bump-PR.
- **Publicatie en ondertekening (`build-once.yml`, alleen op `main`):** `stage-kc` bouwt de provider-jar, `build-kc` bouwt het image
  (`linux/amd64`) met SLSA-provenance (`provenance: mode=max`) en pusht het op digest, `security:keycloak-image-scan` scant die digest, en
  `smoke-kc` draait de stack met precies die Keycloak-digest (naast de digests van backend en frontend), en
  `image-kc` (`_build-app-image.yml`) tagt de digest als `ghcr.io/pinkroccade/nl-portal-keycloak:<versie>-<sha>`, ondertekent hem keyless met
  cosign, attesteert de SBOM en verifieert beide. De digest staat onder `keycloak` in het artefact `build-digests`. Dit is een eigen keten: `image-be` en `image-fe` hangen er niet van af, dus een falende
  provider-build, Keycloak-smoke of upstream-bevinding in `scan-kc` stopt alleen de publicatie van Keycloak; `summary` meldt dat zichtbaar
  (waarschuwing, en `keycloak` is `null` in `build-digests.json`; ADR 0019). Een PR draait deze keten niet (geen push, geen handtekening). Retaggen naar `x.y.z` en `latest` bij een release (`promote.yml`) doet voor Keycloak nog niet mee.
- **Controlepunt van de uitzondering in `keycloak/.grype.yaml`:** de uitzondering voor guava 33.6.0-jre (GHSA-xxph-c9ww-hj94 en alias
  CVE-2026-102554) heeft `# Reden:` en `# Vervalt: 2027-01-31`. `security:keycloak-vuln-scan` en `security:keycloak-image-scan` draaien
  eerst `scripts/grype-allowlist-check.mjs`: na die datum faalt de CI-job `keycloak` (en dus elke PR onder `keycloak/`) en de publicatie
  van het Keycloak-image op main (niet die van backend en frontend), tot de uitzondering is herzien of verwijderd. Verwijder hem eerder zodra een Keycloak-patch guava >= 33.7.2 meelevert.
- **SonarCloud:** de job `keycloak-provider` in `sonarcloud.yml` analyseert `keycloak/provider` (project
  `pinkroccade_nl-portal-keycloak-provider`, `keycloak/provider/sonar-project.properties`) met de dekking van `keycloak:test`; op `main`
  escaleert `escalate` Blocker/Critical-kwetsbaarheden.

## Uitgesteld

| Punt | Ticket |
|---|---|
| Realm-template en keycloak-config-cli met de mappers; realmtest (beide handtekeningvlaggen en vastgepind certificaat per SAML-koppeling, wissende mapper per notitie, geen identiteitskoppeling, accountconsole uit, scope `acr` van de client af, OIDC-koppeling van de wallet) | #505 |
| Retaggen van het Keycloak-image naar `x.y.z` en `latest` in `promote.yml`; arm64-variant van het image (nu alleen amd64) | #524 |
| `acr`-volgordetabel (Basis < Midden < Substantieel < Hoog), onbekende en lege `acr` weigeren, niveau-afdwinging | #506 |
| BSN uit `NameID` (SAML) en `nin_type` (OIDC): de kwalificatie wordt gecontroleerd (zie "Gebruik in het realm-template"); een Signicat-realm-fragment ontbreekt nog; de werkelijke waarde en het `Format` van DigiD-preproductie zijn nog niet tegen echt verkeer geverifieerd; blokkeert livegang tot dan | #550 |
| Echte DigiD (artifact-binding, `EncryptedID`) en echte wallet zijn niet getest; de simulator en de eigen IdP van de test zijn dat niet | #505, #506 |

## Terugvalplan

Breekt een Keycloak-patch de mapper (de SPI is intern): de tussenbroker-variant (een Keycloak die de assertion ontvangt en
het niveau als attribuut doorgeeft aan de realm van de gemeente), of logins weigeren tot de fix. **Nooit het niveau
overslaan.**

## Gebruik in het realm-template (#505)

- Draai het image `nl-portal-keycloak` in plaats van `quay.io/keycloak/keycloak` en start met `start --optimized`.
- Zet per SAML-koppeling (DigiD) de mappers `nlportal-saml-authncontext-note-mapper` (`note`: `acr`) en
  `nlportal-saml-attribute-note-mapper` (`acting_subject_id`, `legal_subject_id`), en per OIDC-koppeling (wallet)
  `nlportal-oidc-claim-note-mapper`, elk met `syncMode: FORCE`. keycloak-config-cli kent het mappertype pas als het in
  het image zit: draai hem tegen dit image.
- Zet op `nl-portal-backend` de client-mappers `oidc-usersessionmodel-note-mapper` en haal de scope `acr` eraf. De mappers voor
  `acting_subject_id` (het BSN) en `legal_subject_id` (het BSN van de vertegenwoordigde) zetten de claim alleen in userinfo (`userinfo.token.claim: true`, `id.token.claim: false`): het ID-token gaat als
  `id_token_hint` de browser in en de BFF leest het BSN uit userinfo en weigert een ID-token met een van beide claims.
- Een SAML-koppeling met `useMetadataDescriptorUrl` (certificaat uit de metadata-URL, niet vastgepind) faalt gesloten: de mapper eist
  een vastgepind `signingCertificate` en geeft anders een loginfout. Pin het certificaat in de koppeling; de realm-generator weigert
  een metadata-URL al bij het genereren.
- De OIDC-koppeling (wallet): `nlportal-oidc-claim-note-mapper` vertrouwt het `VALIDATED_ID_TOKEN` en kijkt niet naar de
  handtekeninginstelling van de koppeling. Dat is bewust: bij een authorization-code-flow over TLS met clientauthenticatie
  mag de ID-tokenhandtekening volgens OIDC Core worden overgeslagen. De realmtest (#505) controleert dat de wallet-koppeling
  zo is ingericht (code-flow, clientauthenticatie, TLS-endpoints) en geen implicit of hybrid flow gebruikt.
- `nlportal-saml-attribute-note-mapper` toetst de `NameQualifier` van het BSN (#550) en is **fail-closed**: de attribuutwaarde moet een
  `NameID` zijn met precies de `NameQualifier` uit `nameid.qualifier` (hoofdlettergevoelig); zonder die instelling, of met een lege, geldt
  `urn:nl-eid-gdi:1.0:id:legacy-BSN`. Alleen `nameid.qualifier.toets=uit` (exacte waarde) zet de toets uit; elke andere waarde laat hem aan. Een
  afwijking laat de login falen en de mapper logt een beveiligingsevent
  (logger `nl.nlportal.keycloak.beveiliging`: OIN van de gemeente (instelling `oin`, door de realm-generator gevuld uit de tenant), realm, koppeling, uitgever van de assertie, attribuutnaam; nooit de waarde). Het
  realm-template zet de toets buiten ontwikkeling nooit uit; in ontwikkeling staat hij uit, omdat de DigiD-simulator gewone
  tekstattributen stuurt. Een handmatig gemaakte koppeling zonder instellingen toetst dus gewoon.
- `nlportal-oidc-claim-note-mapper` toetst de kwalificatie van het BSN (#550) als `qualifier.claim` is ingesteld (bij Signicat als DigiD-broker via OIDC: `nin_type`,
  `qualifier.value` `BSN`; [Signicat-documentatie](https://developer.signicat.com/identity-methods/digid/attribute-reference)). De claim moet in het gevalideerde ID-token staan
  (Signicat zet `nin` standaard niet in het ID-token; stel dat in bij de client) en exact de waarde hebben; een andere, ontbrekende of niet-tekstuele waarde, of een ontbrekende
  `qualifier.value`, laat de login falen met een beveiligingsevent (logger `nl.nlportal.keycloak.beveiliging`: `oin`, realm, koppeling, uitgever van het token; nooit de waarde).
  Alleen `qualifier.toets=uit` zet de toets uit (ontwikkeling). Zonder `qualifier.claim` toetst de mapper niets (bijvoorbeeld voor `acr`). Er is nog geen realm-fragment voor
  Signicat: de `acr`-waarden en de plek van `nin` zijn niet uit een primaire bron vastgesteld.
- `integratietest/realms/portal-realm.json` en `idp-sim-realm.json` zijn een werkend voorbeeld voor de mappertests; het
  echte template staat in `realm-template/`.
- `realm-template/ontwikkeling/digid-sim.json` is de DigiD-simulator van de lokale compose (#492): dezelfde opzet als `idp-sim-realm.json` (SAML, ondertekende
  assertion, `acr.loa.map` met de vier DigiD-niveaus, stapsgewijs opschalen) maar met de testgebruikers van de demo (BSN als `s00000000:<bsn>`) en zonder vaste testpoorten.
  `scripts/lib/digid-sim.mjs` voegt per tenantrealm een SAML-client toe en een vastgepind sleutelpaar (certificaat uit `scripts/lib/zelfondertekend-certificaat.mjs`); `dev:setup` zet dat certificaat
  in de koppeling `digid` van het tenantrealm. De login-keten bewijst `integratietest/bff-login.test.mjs` (`mise run keycloak:bff-login-test`).

### Realm-template (#505)

Eén template voor alle tenants: `realm-template/realm.json` (de basis) plus een fragment per inlogmiddel
(`realm-template/inlogmiddel/<naam>.json`: `digid`, `wallet`; gebruikersnaam en wachtwoord heeft geen fragment). Alleen in ontwikkeling komen
`realm-template/demo-gebruikers.json` (demo-gebruikers met vaste wachtwoordhash, bij gebruikersnaam en wachtwoord) en `realm-template/tussenfase/spa.json`
(de SPA-client `nl-portal`, tot #506) erbij. `scripts/lib/realm.mjs` vult het met de waarden uit het
tenantbestand (`docker-compose/imports/tenants`) en voegt alleen de fragmenten van de ingeschakelde inlogmiddelen toe;
`mise run dev:setup` genereert zo per tenant `docker-compose/.generated/keycloak/<oin>.json` plus een sleutelpaar voor
`private_key_jwt` (de private JWK komt in `docker-compose/.generated/tenants/<oin>/clientsleutel.jwk.json`, de publieke in het realm).
keycloak-config-cli (service `nl-portal-keycloak-config` in de compose) laadt het resultaat tegen dit image. Geheimen staan niet
in het realm: de wallet-koppeling verwijst naar kcc-substitutie (`$(env:NAAM)`).

Wat de generator afdwingt en de realmtest (`scripts/lib/realm.test.mjs`, in `mise run test`) bewijst, per gegenereerd realm:
alleen `nl-portal-backend` (private_key_jwt, PS256, PKCE S256, `at+jwt`, exacte redirect- en post-logout-URI's, geen
de back-channel-logout-URL via de host van de eerste tenantdomein (`<origin>/api/public/backchannel-logout`, `backchannel.logout.session.required` aan; T24 #523), SSO Session Idle en Max niet langer dan de portaaltijden van de tenant, geen service-account, geen directe grants), geen SPA-client, geen `nl-portal-m2m` en geen token exchange; accountconsole uit;
scope `acr` van `nl-portal-backend` af; per koppeling een mapper voor elke notitie die een client-mapper leest;
SAML met `validateSignature`, `wantAssertionsSigned` en een vastgepind `signingCertificate`, minimumniveau als
`authnContextClassRef`; wallet met code-flow, PKCE S256, clientauthenticatie en TLS; geen identiteitskoppeling; SSO-tijden niet
langer dan het portaal; buiten ontwikkeling alleen `https`-koppelingen. Gebruikersnaam en wachtwoord (de standaard
browserflow; demo-gebruikers alleen in ontwikkeling) bestaat alleen als de tenant het kent; de generator weigert het in productie, en een realm
zonder testinlogmiddel heeft de flow `alleen-koppelingen` en geen gebruikers. De mappers die claims uit gebruikersattributen
schrijven (`test-inlogmiddel`, `test-acr`, `test-bsn`, fragment `inlogmiddel/gebruikersnaam.json`) zitten alleen in een realm met gebruikersnaam en wachtwoord, en
buiten ontwikkeling is `unmanagedAttributePolicy` `ADMIN_VIEW`, zodat niemand een attribuut kan zetten dat een claim wordt. Buiten ontwikkeling staat er geen SPA-client, geen
directe grant (ROPC), geen wildcard-redirect en geen `offline_access`; offline sessies zijn begrensd op 8 uur en refresh-tokens roteren.
`nl-portal-backend` krijgt alleen de scope `basic`, geen `profile` of `email`: de gebruikersnaam van een gebrokerde gebruiker is `<alias>.<UUID>`
(nooit de NameID of een ander nummer) en staat niet in een token; wat Keycloak per koppeling onthoudt (de federated identity) is de NameID.
Gebruikersevents worden niet opgeslagen en niet gelogd (`eventsEnabled: false`, geen `eventsListeners`): een event van een brokerlogin bevat
de NameID (`identity_provider_identity` = `s00000000:<bsn>`) en het IP-adres, dus een inloghistorie per BSN (ADR 0022 besluit 11, ASVS 5.0
16.2.5 en 14.2.6). Dat blijft zo tot er een filter is dat die details weglaat (realm-chart, #191); admin-events staan aan zonder
representaties. `integratietest/handmatig.test.mjs` vraagt Keycloak na een DigiD-brokerlogin zelf wat er bewaard is.
Verder weigert de generator: een metadata-URL bij een koppeling (alleen een vastgepind certificaat), `$(` in tenant- of koppelingsgegevens
(kcc-substitutie), een domein dat geen hostnaam is, een niet-https-broker buiten ontwikkeling, een onbekend minimumniveau of onder
substantieel in productie, en sessietijden van nul of met een inactiviteit boven de absolute duur.
`integratietest/handmatig.test.mjs` bewijst tegen het echte image dat een oude, geldige SAML-response in een nieuwe authenticatiesessie wordt geweigerd (ASVS 6.8.3).
`integratietest/realm-kcc.test.mjs` laadt dezelfde realms met keycloak-config-cli in een echte Keycloak en doorloopt een code-flow
met een `private_key_jwt`-assertion.

### Open Formulieren: SSO en single logout (#495)

Het template-fragment `realm-template/applicatie/open-formulieren.json` voegt de client `open-formulieren` toe als `genereerRealm` de (sub)domeinen van Open Formulieren krijgt
(`openFormulieren: { domeinen }`; Open Formulieren zit niet in de lokale compose en het tenantbestand kent het veld nog niet, dus `dev:setup` genereert de client niet): vertrouwelijk (`client-secret`, het geheim via kcc-substitutie
`$(env:KEYCLOAK_OPEN_FORMULIEREN_CLIENT_SECRET)`), authorization code met PKCE S256, geen directe grants, exacte redirect-URI's `/auth/oidc/callback` (met en zonder slotstreep) per domein,
back-channel-logout-URL met `backchannel.logout.session.required`, alleen de scope `basic`; het BSN staat als claim `bsn` in userinfo. Dezelfde vaste IdP-aliassen als het portaal (`kc_idp_hint`), geen beperking per client.
De baseline-controle (`scripts/lib/realm-baseline.mjs`) toetst deze invarianten en houdt de SSO-idle bij DigiD op ten hoogste 15 minuten (DigiD T10); `templateProfielen` bevat een productieprofiel met Open Formulieren.
`integratietest/sso-open-formulieren.test.mjs` bewijst met twee clients in één realm: een login in het portaal geeft stil een sessie in Open Formulieren (`prompt=none`), en uitloggen in de één beëindigt de realm-sessie,
roept de back-channel-URL van beide clients aan en maakt de ander niet meer stil ingelogd. Niet geverifieerd: het back-channel-logoutpad van Open Formulieren zelf. De acties voor de gemeente (melding bij Logius 4.4,
toestemming bij hosting door een leverancier 3.7, domeinen van de gemeente T6) staan in de
[deployment-guide](../site/hosting-en-configuratie/deployment-guide.md#open-formulieren-sso-en-single-logout-digid-eenmalig-inloggen).
