# Coding standards

Oordeelregels die de reviewer toepast (`code-review`). Wat een tool kan afdwingen staat niet hier maar in de
build en CI: formattering, copyright-headers (ook welke kop een nieuw of gewijzigd bestand krijgt: `mise run copyright:check`), links, `mise run workflows:lint` (actionlint),
`mise run mise:check-shell` en de architectuurtests. Een regel hier is een oordeel dat geen controle kan
overnemen; ontstaat er een controle voor, dan verhuist de regel daarheen.

## Een workflow of een taak die in CI draait

- **Een workflow wijzigen of toevoegen:** de PR toont een groene handmatige run op de branch
  (`gh workflow run <naam> --ref <branch>`), met de link in de PR-body. actionlint vangt syntaxis- en
  expressiefouten, geen runtimefouten. De nachtelijke perf-workflow faalde twee keer op de runner terwijl hij
  lokaal slaagde: rechten op een gemounte map en een backend die voor Keycloak opstartte.
- **Verschil tussen Windows en Linux:** een taak of script dat lokaal op Windows en in CI op Linux draait, is op
  beide gedraaid. Is dat niet gelukt, dan staat in de PR wat niet geverifieerd is ("Niet geverifieerd: ...").
- **Oorzaak niet bewezen:** een oorzaak die alleen uit symptomen is afgeleid, staat in de PR als aanname, met
  wat er is gedaan om hem bij herhaling zichtbaar te maken (bijvoorbeeld een log in de foutmelding).

## Een gedeelde omgeving

- Een taak die een compose-stack, poort of containernaam bezet, draait onder een eigen projectnaam (`-p`), zodat
  hij de stack van een andere taak of sessie niet verwijdert of vervangt. Een andere sessie haalde zo eerder een
  lopende meting de stack onder de voeten weg.

## Metingen en baselines

- Een meting noemt de machine of omgeving, het aantal runs en de datum. Cijfers van een laptop en van een
  CI-runner vergelijk je niet zonder voorbehoud: een gehoste runner was ongeveer 25 tot 27% trager.
- Een run met veel fouten is mislukt en geen meting: hij telt niet mee in een mediaan of baseline.
- Een baseline wijzigt alleen via een PR die de reden noemt.
- Een belastingtest seedt minstens zoveel gebruikers als gelijktijdige gebruikers. Gedeelde accounts vertekenen
  de uitkomst: `getZaak` kostte bij 40 gebruikers 4,5 s op 10 accounts tegen 2,6 s op 50.

## Kotlin

- **Publieke `inline`-functies:** alleen als dunne wrapper rond een niet-inline kern. Jacoco schrijft de regels van
  een `inline` (zeker `inline reified`) functie niet aan de module toe, dus de dekking wordt een gat in Sonar
  terwijl de logica wel gedraaid wordt; dat gebeurde twee keer. De reified-parameter of lambda blijft in de
  wrapper, de logica staat in een gewone functie die los te testen is en gemeten wordt.
- **Nullable resultaat van een bron:** `uitBron("wat ontbrak")` in plaats van `!!`; een eigen invariant gaat via
  `requireNotNull`/`checkNotNull` met een melding. ArchUnit (`noNotNullAssertions`) weigert `!!` in productiecode.
- **`@Suppress("UNCHECKED_CAST")`:** alleen met een `is`-controle direct ervoor, zodat de cast aantoonbaar klopt en
  de onderdrukking niets verbergt.
- **Een nieuwe compilervlag:** eerst bewijzen met de bouw. `allWarningsAsErrors` maakt een overbodige vlag fataal,
  dus een vlag die niets doet valt op bij de eerste bouw en hoort er dan niet in.
- **Brede `catch`:** `catch (Exception/Throwable)` mag alleen met een vastgelegde reden in
  `ArchitectureRules.BREDE_CATCH_UITZONDERINGEN` (ook hier weigert ArchUnit de rest). Een catch in een `suspend`-functie
  laat `CancellationException` eerst door. Geen `java.util.Random` of `Math.random()`: alleen `SecureRandom`.

## KDoc op configuratievelden

Geldt voor de constructorvelden van de `TenantModuleConfiguratie`-klassen en van `TenantModel.kt`. De KDoc is de bron
voor `referentie.json`, het schema, de documentatie en het endpoint (ADR 0038, epic #1354).

**Afgedwongen:** de build faalt bij een constructorveld zonder KDoc, met klasse en veld in de melding
(`Configuratieklasse <klasse>: geen KDoc bij <velden>`). De regel (`referentie.kdocVerplicht`) staat centraal aan in
`backend/gradle/configuratie-referentie.gradle.kts`, dus ook voor een nieuwe module die dat script toepast.

- **Direct boven elk veld:** `/** … */` staat direct boven het constructorveld, boven eventuele annotaties zoals
  `@NietErfbaar`. Een `@property` of `@param` in de klasse-KDoc telt niet mee en bestaat niet voor deze velden.
- **Wat het veld doet:** de omschrijving zegt in domeintaal uit [GLOSSARY.md](GLOSSARY.md) wat het veld doet, voor een
  beheerder die het tenantbestand invult. Ze herhaalt de naam van het veld niet ("De clientId" bij `clientId` is
  geen omschrijving).
- **Standaardwaarde:** een standaardwaarde die de lezer moet weten, staat in de KDoc ("weglaten geeft …"), ook als
  ze in de code staat. De generator leest de code niet.
- **Klasse-KDoc:** blijft voor wat voor de hele klasse geldt (bijvoorbeeld `[NietErfbaar]`), niet voor losse velden.

## Volledige gegevens

- **Compleet of gemeld (P-17):** een inwoner moet kunnen vertrouwen dat wat hij ziet compleet en correct is. Kan een aanroep dat
  niet garanderen (een paginalimiet, een bron die alleen een deel geeft, een fout halverwege), dan ziet de ingelogde
  gebruiker een melding dat de gegevens onvolledig zijn. Een stil kortere of lege lijst is een bug, ook als het per
  endpoint bewust zou zijn. Een client die maar één pagina leest terwijl de bron er meer kan geven, is een gat in
  dit punt. De reviewer let hierop bij elke wijziging aan een koppeling, een paginering of een foutafhandeling.
- **Eén pagina is een keuze (P-17):** buiten core lees je `ResultPage.results` niet rechtstreeks (ArchUnit, `PagineringRegels.resultsAlleenViaHelper`).
  Wil je de hele lijst, gebruik de pager (`pagesTotGrens`, `volledigOfFout`). Wil je bewust één pagina, gebruik
  `gebruikerPagineert()` (de gebruiker pagineert zelf, `count` gaat apart mee) of `bewustEerstePagina()` (een vaste eerste pagina of een
  opzoeking); beide laten `next` liggen. De reviewer toetst of die keuze klopt: een `bewustEerstePagina()` op een lijst die de
  inwoner als volledig ziet, is nog steeds een gat. De ratchet-lijst `RESULTS_RATCHET` (met reden per klasse) mag alleen korter worden.

## Pull requests

- `Closes #n` alleen als de acceptatiecriteria gehaald zijn. Is er iets open gebleven, dan staat `Refs #n` in de
  body en zegt de PR wat nog moet.
- Een bewering in de PR-beschrijving (bijvoorbeeld "tabelkoppen zijn `th`" of "elke tabel staat in een scrollgebied")
  is in de diff terug te vinden. De reviewer controleert er minstens één steekproefsgewijs. De beschrijving van #1010
  meldde zo'n bewering die de code niet deed (WCAG 1.3.1 en 1.4.10, #1013).

## Reviewpunten bij de architectuurprincipes

Reviewpunten bij de [architectuurprincipes](site/architectuur/principes.md). Elk punt toetst het deel van een
principe dat geen controle kan zien; noem in de review het principe-ID als een wijziging het raakt.

### Security by design

- (P-01, P-02) Een wijziging aan authenticatie, autorisatie of gegevensverwerking noemt de ASVS-eisen die ze
  raakt, en een nieuwe eis die we uitvoeren krijgt een rij in de traceerbaarheidsmatrix. Een token of geheim dat
  naar de browser gaat, vraagt een ADR. OAuth-code volgt het NL GOV Assurance profile for OAuth 2.0; RFC 9700
  geldt alleen waar het profiel niets specifiekers zegt.
- (P-03) Een geheim staat ook niet in een image of een flag-systeem; de secret-scan ziet alleen de repository.

### Privacy en dataminimalisatie

- (P-05, P-06) Elk nieuw persoonsgegeven in een response, log, trace, flagcontext of cache heeft een doel dat de
  PR noemt. BSN, KVK-nummer en naam staan nooit in logs of telemetrie, en niets wordt persistent opgeslagen dat
  bij een bronregistratie hoort.

### Assume breach

- (P-18) Een ontwerp of wijziging aan authenticatie, autorisatie, geheimen, koppelingen of tenantscheiding noemt per
  relevant scenario (overgenomen pod, gestolen sessie, gelekt tenantgeheim, besmette afhankelijkheid,
  overgenomen buurcomponent) de blast radius, het signaal voor een beheerder (zonder persoonsgegevens) en hoe
  toegang wordt ingetrokken. Een scenario dat niet speelt, wordt als zodanig genoemd. Bestaande code hoeft er niet
  voor om te worden gebouwd.

### Least functionality

- (P-07) Een nieuwe module of koppeling staat voor een tenant pas aan via een fail-closed permission-flag,
  heeft geen client of geheim zonder dat recht en haalt geen afhankelijkheid binnen die de kern meesleept.

### Open standaarden

- (P-09, P-10) Een keuze voor een protocol, formaat of interface noemt de standaarden van de
  pas-toe-of-leg-uitlijst die erop van toepassing zijn (niet de hele lijst), of legt in een ADR uit waarom een
  standaard niet wordt toegepast. Een nieuwere IETF- of W3C-standaard die nog niet op de lijst staat, mag met
  uitleg die beide noemt. Een nieuw REST-endpoint volgt de NLGov REST API Design Rules.

### Toegankelijkheid

- (P-11) Een nieuw of gewijzigd component is met het toetsenbord te bedienen, heeft voldoende contrast en een
  logische focusvolgorde, en gebruikt semantische HTML; de PR zegt hoe dat is nagegaan.

### Common Ground en GEMMA

- (P-12) Een nieuwe module of container heeft een plek in het LikeC4-model en in het 5-lagenmodel, en de PR
  noemt het GEMMA-bouwblok waar hij bij hoort.

### Structuur

- (P-14) Een nieuwe map of module noemt zijn doel in zijn naam of een README, en overlapt niet met een bestaande.

### Proportionele controles

- (P-15) Een nieuwe controle (test, lintregel, CI-stap, scan) noemt het principe dat hij bewaakt en staat in
  verhouding tot wat hij bewaakt; past er geen principe bij, dan hoort hij er niet of ontbreekt het principe.

### Koppelingen in core

- (P-16) Een module bouwt geen eigen paginalus, paginalimiet, `ResultPage`, modulestatus of vertaling van een bronfout na; hij
  gebruikt die van `core.koppeling`. Een client heeft geen basisklasse voor `koppeling()`: de eenregelige aanroep is herhaalde
  syntaxis, geen herhaalde kennis. Een nieuw gedrag dat alle koppelingen delen, komt in core, niet in de eerste module die het nodig heeft.
  Een 401 of 403 van een bron wordt nooit een 401 naar de inwoner; alleen de eigen sessie levert dat (ADR 0030).
