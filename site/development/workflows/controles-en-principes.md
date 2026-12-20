# Controles tegen de principes: inventarisatie

Inventarisatie van de bestaande controles tegen het [principeregister](../../architectuur/principes.md) (epic
[#530](https://github.com/pinkroccade/nl-portal/issues/530), ticket #534). Ze toetst principe P-15: elke controle
bewaakt een principe, en elk principe heeft een controle. Dit document **wijzigt geen controles**; de voorstellen zijn
bedoeld als vervolgtickets nadat de architect ze heeft beoordeeld.

Peildatum 2026-12-19, `main` op `da32129f7`. Wat is gemeten en wat niet staat bij [Hoe gemeten](#hoe-gemeten).

## Hoe gemeten

- **Kosten (CI-duur):** de duur per job uit één geslaagde run: `ci.yml` run 50540293239 en `build-once.yml` run 50534007718; voor de
  geplande workflows de duur van de laatste geslaagde run. Eén run is een momentopname, geen gemiddelde. Een job die in die run is
  overgeslagen (path-filter) heeft geen duur; dat staat als *niet gemeten*.
- **Kosten (onderhoud):** niet gemeten. Waar een schatting staat, is ze afgeleid uit wat de controle vastpint of synchroon moet
  houden (laag: geen eigen data; midden: een inventaris of baseline die bij elke wijziging mee moet; hoog: externe bron of
  versiepinning). Het is een oordeel, geen telling.
- **Principe:** het ID uit het register. *geen* betekent dat het register de controle niet noemt en dat ik hem er niet zonder gok aan
  kan hangen.

## Controles per principe

| Controle | Bewaakt | Principe | Kosten (CI, onderhoud) |
|---|---|---|---|
| ArchUnit `AuthenticatieParameterRegels`, `AuthenticatiePadRules`, `IdentityRules`; de matrix in `compliance:check` | identiteit en tokens alleen in de authenticatiemodule; ASVS-eisen naar guardrail | P-01, P-02 | in `build-be` (444 s totaal); laag |
| `BekendeFoutRegels`, `Foutcodes` | alleen vaste foutteksten naar de browser | P-01, P-17 | in `build-be`; laag |
| `ModuleGateRegels`, `ModuleStatusRegels` | centrale modulegate, deny by default; alleen de kern legt modulestatus vast | P-07, P-16 | in `build-be`; laag |
| `ArchitectureRules` (kern, gedeelde infra, `cycleFree`), `LayerArchitectureTest`, `ArchitectureDiagramFitnessTest` | laagindeling en cyclusvrijheid | P-08, P-14 | in `build-be`; midden (diagram opnieuw genereren) |
| `HttpClientRules`, `FaalbeleidRegels`, `PagineringRegels`, `KoppelingBronnen` | één implementatie per koppelingsgedrag | P-16, P-17 | in `build-be`; laag |
| `ConfiguratiePropertiesRegels`, `TenancyBaselineFitnessTest`, `scripts/nginx-conf.test.mjs` | tenantscheiding, geen runtimebrede configuratie, frontend-nginx | P-07 | in `build-be`; midden (`docs/tenancy-baseline.yaml`) |
| `CapabilityInventoryFitnessTest` en `docs:capabilities-check` | docs kloppen met de code | P-13 | 18 s (`capabilities-docs-fresh`); midden (`docs/capabilities.yaml`) |
| `BouwstenenFitnessTest` | bouwstenen en patronen kloppen met de code | P-12, P-14 | in `build-be`; laag |
| `compliance:check` | normatieve bronnen en principes hebben een toetsing | P-13, P-15 | 13 s (`compliance-register-consistent`); midden |
| `docs:build` | geen dode links in de docs | P-13 | 48 s (`docs-site`); laag |
| `likec4:validate` | het architectuurmodel is geldig | P-12 | onderdeel van `docs-site`; laag |
| ESLint `jsx-a11y` | toegankelijkheid (WCAG 2.2 AA) | P-11 | in `mise run lint`; laag |
| ESLint `gebruikerstekst` | geen vaste tekst in JSX (alles via `react-intl`) | P-11 (taal en toegankelijkheid) | in `mise run lint`; laag |
| ESLint `package-boundaries`, `package-direction` | pakketlagen in de frontend | P-14 | in `mise run lint`; laag |
| ESLint `browser-platform` | browserplatform-poort uit de frontend-walkthrough | geen | in `mise run lint`; laag |
| `workflows:lint` (actionlint, zizmor) | veilige workflows | P-01, P-03 | niet gemeten (job in die run overgeslagen); laag |
| `secret-scan.yml` (gitleaks) | geen geheimen in de repo | P-03 | 38 s; laag |
| image-scan (`scan` in `build-once.yml`) en de kwetsbaarhedenscan als poort in `promote.yml` | kwetsbaarheden in het image | P-04 | 105 s (alleen `build-once` gemeten); midden (triage) |
| `dependency-check.yml` | kwetsbaarheden in backend-dependencies | P-04 | 3599 s (laatste geslaagde run), wekelijks; 2 van de laatste 3 runs faalden; hoog (CVE-uitzonderingen) |
| `frontend-vulnerability-scan.yml` | kwetsbaarheden in frontend-dependencies | P-04 | 101 s; laag |
| `security:verify-dependencies` | Gradle-dependencyverificatie | P-04 | in `build-be`; hoog (metadata na elke bump) |
| Helm: `helm:lint`, `helm:kube-linter`, `helm:test`, `helm:sync-check`, `helm:secret-tabel-check` | veilige uitrol, geen geheimen in values | P-03, P-07 | `helm-image-*` stage 52 en 77 s en build 35 en 37 s; niet gemeten voor de chart-jobs; midden |
| `keycloak:realm-baseline`, `keycloak:integration-test`, `security:keycloak-vuln-scan` | inlogmiddelen en realm | P-01, P-04 | niet gemeten (overgeslagen); hoog (volgt Keycloak) |
| `e2e-tenants` (`smoke`) | tenantscheiding en inloggen end-to-end | P-07 | 313 s; hoog (browsers, tenants) |
| `RestFaalbeleidTest` (P-10), `SessieEndpointTest`, `InloggenTest` (P-02), `FeatureContextPrivacyTest` (P-05) | per principe genoemd in het register | P-02, P-05, P-10 | in `build-be`; laag |

## Niet in deze tabel opgenomen

De inventarisatie is niet uitputtend. Nog niet gekoppeld: de lintketen van `mise run lint` (`flags:check`, `helm:docs-check`, `backend:versiebereiken-check`, `perf:check`, `frontend:codegen-check`, Spotless/ktlint, Prettier, Stylelint-tokens), de ArchUnit-families `NotNullAssertionScan`, `TestBeans`, `TestApplicatieRegelTest`, `ArchitectureRulesProofTest` en `RuleCoverage`, en `security:check-license`, `sbom:*`, `security:strix-scan` en `periodic-maintenance.yml`. Dit zijn kandidaten voor P-04, P-14 en P-15 en volgen in een tweede ronde na de beoordeling van de architect. Ik heb niet van elke ArchUnit-regel nagelezen wat ze exact toetst.

## Principes zonder automatische controle

Deze principes hebben volgens het register geen of slechts een gedeeltelijke automatische controle. Alleen P-06, P-09 en P-18 hebben uitsluitend een reviewpunt in `CODING_STANDARDS.md`; bij de andere noemt het register wel een controle, maar die dekt een deel. Het voorstel is steeds de lichtste
controle die een bestaand mechanisme gebruikt.

| Principe | Voorstel (geen nieuwe tool) |
|---|---|
| P-05 Alleen de gegevens die nodig zijn | Een ArchUnit-regel dat een GraphQL-type geen veld met een persoonsgegeven zonder annotatie of vermelding in `site/compliance/gegevensverwerking.md` heeft. Eerst onderzoeken of dat zonder valse meldingen kan; anders blijft het een reviewpunt. |
| P-06 Gegevens blijven bij de bron | Een ArchUnit-regel dat de backend geen persistentie-API gebruikt (JPA, Spring Data, JDBC), passend bij ADR 0013. Zo'n regel bestaat nu niet; ik heb dat gecontroleerd met een zoekopdracht in `backend/architecture-test`. |
| P-07 Onbereikbaar wie geen recht heeft | De *removability fitness function* uit ADR 0026 (nog niet gebouwd): periodiek, niet per PR, omdat ze per module een build kost. Het ticket bestaat nog niet. |
| P-09 Open standaarden: pas toe of leg uit | Reviewpunt houden; een controle is hier niet proportioneel (geen meetbare eis zonder lijst van Forum Standaardisatie per API). |
| P-10 REST-API's volgen de NL API Design Rules | Een lint op de OpenAPI-specificatie van de REST-endpoints met de Spectral-regels van de NL API Design Rules, alleen als er een gepubliceerde OpenAPI-spec is. Dat is een nieuwe tool, dus pas na besluit van de architect. |
| P-11 WCAG 2.2 AA | `jsx-a11y` dekt een deel. Aanvullend een toegankelijkheidsscan op de hoofdroutes in de e2e-run; ik heb niet onderzocht of de e2e-opzet dat al toelaat, en dat is dus een nieuwe afhankelijkheid. |
| P-18 Assume breach | Reviewpunt houden; het principe is een ontwerphouding, de afdwingbare delen zitten al onder P-01 en P-02. Het register noemt voor P-18 alleen een reviewpunt. |

## Controles zonder principe

| Controle | Wat hij doet | Voorstel |
|---|---|---|
| ESLint `browser-platform` | bewaakt twee eisen uit de frontend-walkthrough | Aan P-14 (herkenbare structuur) of P-09 (browserstandaarden) koppelen; de architect kiest. |
| `copyright:check` (`copyright-headers`, 16 s) en ESLint `copyright-header` | licentiekop in elk bestand | Een principe over open source en licentie toevoegen, of koppelen aan een normatieve bron (EUPL). Zonder dat is dit een kandidaat om te vervallen. |
| `java:check-version` (12 s), `mise:check-shell` en `mise:lock-check` (niet gemeten: overgeslagen in de run) | consistentie van tooling | Samenvoegen in één consistentiejob; koppelen aan P-15 is zwak, ze bewaken geen principe maar reproduceerbaarheid. |
| `perf-smoke` en `performance.yml` (1596 s, nachtelijk) | prestatiemeting met k6 | Een kwaliteitsdoel of principe over beschikbaarheid en prestaties toevoegen; nu bewaakt het geen principe. |
| `mutation-testing.yml` (1515 s in een pull-requestrun; de geplande run duurde 1886 s) en `backend:pitest-changed` | testkwaliteit van `backend/core` | Een principe over testbaarheid toevoegen of koppelen aan P-15; dit is de duurste controle zonder principe. |
| `sonarcloud.yml` (25 s plus de analyse zelf) | statische analyse en dekking | Koppelen aan P-01 (kwetsbaarheden) en P-14; een quality gate is de afdwingbare vorm. |
| `build-be-integratie` (243 s) | integratietests met Docker | Het zijn tests, geen controle op een principe; houden als basis voor P-01 en P-07, en dat zo noteren. |
| `upgrade-notes`, `helm-chart-version`, `chart-docs-touched`, `fast-track-label` | werkafspraken voor chart en PR's | Koppelen aan P-13 (docs getest) voor de documentatiecontroles; de rest aan P-15 of laten vervallen. |

## Open punten voor de architect

- Welke controles mogen vervallen of samengaan (de lijst *Controles zonder principe*)?
- Moet er een principe bij voor licentie, prestaties en testkwaliteit, of horen die niet in het register?
- Het register noemt de controles in `Toetsing`; deze inventarisatie heeft die kolom **niet** gewijzigd, omdat F4 geen controles wijzigt.
  Het bijwerken van `Toetsing` met de hier gevonden koppelingen volgt na akkoord.
- Vervolgtickets: nog niet aangemaakt; dat volgt pas na besluit van de architect (acceptatiecriterium van #534).
