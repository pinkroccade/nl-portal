# Architectuurprincipes

Register van de architectuurprincipes waaraan we de code, de structuur, de architectuur en de documentatie van
NL Portal toetsen. Het besluit en de werkwijze staan in
[ADR 0023](../development/adr/0023-architectuurprincipes-en-toetsing.md); de status is *Voorgesteld* tot de
architect het register heeft beoordeeld.

Elk principe volgt het TOGAF-format **Name** (de kop), **Statement**, **Rationale** en **Implications**,
aangevuld met:

- **Bron:** minstens één ID uit de [normatieve bronnen](../compliance/normatieve-bronnen.md).
- **Toetsing:** hoe we het principe bewaken, als `;`-gescheiden lijst `<soort>: <verwijzing>`. De soort is
  *ArchUnit-regel*, *Fitness test*, *CI-controle*, *Lintregel* of *Reviewpunt*. Een principe zonder
  automatische toetsing krijgt een reviewpunt in
  [`CODING_STANDARDS.md`](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#reviewpunten-bij-de-architectuurprincipes),
  nooit niets.

`mise run compliance:check` bewaakt dit register en draait in CI. Het faalt op een principe zonder bron of
toetsing, op een toetsing zonder bekende soort of zonder verwijzing, op een verwijzing naar een testklasse,
mise-taak, workflow, bestand of `CODING_STANDARDS.md`-anker dat niet bestaat, op een reviewpunt dat niet naar
`CODING_STANDARDS.md` verwijst, op een principekop zonder geldig ID, een dubbel principe of veld en op een
principe-ID dat elders in `site/`, `backend/` of de workflows staat maar hier niet bestaat. Verwijs met het ID
(`P-07`) naar een principe, bijvoorbeeld in een ADR of een `.because()`-tekst.

Een toetsing bewijst niet dat het principe volledig wordt nageleefd; ze bewaakt het deel dat een controle kan
zien. Wat erbuiten valt, is de reden voor het reviewpunt, en per principe staat bij *Implications* welk deel dat
is. De controlnummers van ISO/IEC 27002:2022 bij `N-BIO2-1.3` zijn niet tegen de BIO2-tekst zelf gecontroleerd
(zie het [register](../compliance/normatieve-bronnen.md)); lees ze als verwijzing naar ISO/IEC 27002:2022, niet
als BIO2-claim.

## Overzicht

| ID | Principe | Thema |
|---|---|---|
| P-01 | Beveiliging is een ontwerpeis | Security by design |
| P-02 | Tokens en geheimen verlaten de server niet | Security by design |
| P-03 | Geen geheimen in code of configuratie | BIO2 |
| P-04 | Kwetsbaarheden in afhankelijkheden worden bewaakt | BIO2 |
| P-05 | Alleen de gegevens die nodig zijn | Privacy by design |
| P-06 | Gegevens blijven bij de bron | Privacy by design, Common Ground |
| P-07 | Onbereikbaar wie geen recht heeft, inert waar het niet nodig is | Least functionality |
| P-08 | De kern hangt niet af van een module | Least functionality, modulaire kern |
| P-09 | Open standaarden: pas toe of leg uit | Open standaarden |
| P-10 | REST-API's volgen de NL API Design Rules | Open standaarden |
| P-11 | Toegankelijk volgens WCAG 2.2 AA | Open standaarden |
| P-12 | Herkenbaar in Common Ground en GEMMA | Common Ground en GEMMA |
| P-13 | Elke bewering in de documentatie is getest of gegenereerd | Docs as code |
| P-14 | Groei mag, vaagheid niet | Structuur |
| P-15 | Elke controle bewaakt een principe | Proportionele controles |
| P-16 | Eén implementatie per koppelingsgedrag | Modulaire kern, DRY |
| P-17 | De inwoner ziet gegevens compleet, of hoort dat ze het niet zijn | Privacy by design |
| P-18 | Ga uit van een inbreuk | Assume breach |

## Register

### P-01 Beveiliging is een ontwerpeis

**Statement:** NL Portal voldoet aan OWASP ASVS 5.0 level 2 als basis; een eis wordt bij het ontwerp
meegenomen, niet achteraf getest.

**Rationale:** NL Portal verwerkt overheidsidentiteit (DigiD, eHerkenning) en BRP-gegevens. Een beveiligingsfout
achteraf repareren is duurder en laat een periode open waarin burgers geraakt worden.

**Implications:** Een ontwerp of ADR die authenticatie, autorisatie of gegevensverwerking raakt, noemt de
ASVS-eisen die erbij horen. Een eis die we uitvoeren, staat in de traceerbaarheidsmatrix van de normatieve
bronnen. Een externe pentest blijft nodig; dit principe vervangt hem niet.

**Bron:** `N-ASVS-5.0`, `N-BIO2-1.3` (ISO/IEC 27002:2022 8.25 en 8.28)

**Toetsing:** CI-controle: `mise run compliance:check` (traceerbaarheidsmatrix van ASVS-eisen naar guardrail);
ArchUnit-regel: `AuthenticatieParameterRegels` (elke GraphQL-rootoperatie en REST-handler buiten het publieke pad ontvangt de identiteit, een genest veld zonder identiteit krijgt geen client-argument, ASVS 8.2.1);
Reviewpunt: [security by design](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#security-by-design)

### P-02 Tokens en geheimen verlaten de server niet

**Statement:** Toegangstokens, verversingstokens en clientgeheimen blijven op de server; de browser krijgt alleen
een sessiecookie (backend-for-frontend, ADR 0022). De OAuth-inrichting volgt het NL GOV Assurance profile for
OAuth 2.0; RFC 9700 is de basis waar het profiel niets specifiekers zegt.

**Rationale:** Een token in de browser is via XSS of een gecompromitteerde extensie uit te lezen. Het NL GOV-profiel
staat op de pas-toe-of-leg-uitlijst en is voor de overheid de norm; RFC 9700 ontraadt daarnaast de flows en het
tokengebruik die tokens blootstellen.

**Implications:** De backend is een vertrouwelijke client op de server en authenticeert zich met
`private_key_jwt` (profiel 2.1.1, 2.3.3), nooit met een `client_secret`; er is geen resource server, geen
`JwtDecoder` en geen token exchange meer (ADR 0022). Nieuwe authenticatiecode volgt dat patroon. Waar profiel en
RFC 9700 verschillen, wint het profiel. Een afwijking van het profiel vraagt een ADR. Wat de toetsing niet ziet:
het sessie-endpoint is getest op de afwezigheid van tokens en BSN, niet elke andere response van de backend; dat
deel blijft een reviewpunt.

**Bron:** `N-NLGOV-OAUTH-1.1.0`, `N-RFC-9700`, `N-ASVS-5.0`

**Toetsing:** Fitness test: `AuthenticatiePadRulesTest` (geen resource server, geen `JwtDecoder`, geen token
exchange); Fitness test: `InloggenTest` (`private_key_jwt`, een bearer-token wordt nergens geaccepteerd);
Fitness test: `SessieEndpointTest` (geen token of BSN in het sessie-endpoint);
Reviewpunt: [security by design](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#security-by-design)

### P-03 Geen geheimen in code of configuratie

**Statement:** Een geheim (wachtwoord, clientgeheim, sleutel, token) staat nooit in de repository, een image of
een flag-systeem; het komt uit de omgeving waarin NL Portal draait.

**Rationale:** Een geheim in de repository is openbaar zodra de repository dat is, en blijft in de
git-geschiedenis staan nadat het is verwijderd.

**Implications:** Voorbeeldconfiguratie gebruikt placeholders. Een gelekt geheim wordt ingetrokken, niet alleen
verwijderd. De scan (gitleaks) bewaakt de repository; een geheim in een image of een flag-systeem is een
reviewpunt.

**Bron:** `N-BIO2-1.3` (ISO/IEC 27002:2022 5.17), `N-ASVS-5.0`

**Toetsing:** CI-controle: `secret-scan.yml` (`mise run security:secrets-scan`, gitleaks);
Reviewpunt: [security by design](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#security-by-design)

### P-04 Kwetsbaarheden in afhankelijkheden worden bewaakt

**Statement:** Elke afhankelijkheid is herleidbaar (SBOM, geverifieerde checksums) en wordt gescand op bekende
kwetsbaarheden; een Critical of High bevinding wordt geëscaleerd.

**Rationale:** Het grootste deel van de code die NL Portal draait, is van derden. Een kwetsbaarheid daarin is
evengoed een kwetsbaarheid van NL Portal.

**Implications:** Een backend-dependencybump werkt `verification-metadata.xml` bij. Een onbereikbare bevinding
wordt onderbouwd afgewezen (VEX), niet genegeerd. Het frontend-image bouwt op het officiële nginx-image (stable-lijn,
op digest) en haalt nginx zelf alleen via een nieuwe digest binnen.

**Bron:** `N-BIO2-1.3` (ISO/IEC 27002:2022 8.8)

**Toetsing:** CI-controle: `dependency-check.yml` en `frontend-vulnerability-scan.yml`
(`mise run security:frontend-vuln-scan`);
CI-controle: image-scan op digest als poort in `build-once.yml` en `promote.yml`
(`mise run security:image-scan`);
CI-controle: Gradle-dependencyverificatie (`mise run security:verify-dependencies`)

### P-05 Alleen de gegevens die nodig zijn

**Statement:** NL Portal verwerkt, logt en geeft door alleen de persoonsgegevens die voor het doel nodig zijn.
BSN, KVK-nummer en naam komen niet in logs, flagcontext of telemetrie.

**Rationale:** De AVG eist minimale gegevensverwerking en gegevensbescherming door ontwerp. Wat niet verwerkt
wordt, kan niet lekken.

**Implications:** Een nieuw veld in een response, log of evaluatiecontext heeft een doel. ADR 0020 is het
precedent: de evaluatiecontext van feature flags bevat alleen tenant, omgeving en gebruikerstype, geen gebruikers-id. De fitness test bewaakt
die evaluatiecontext; logs en telemetrie zijn een reviewpunt.

**Bron:** `N-AVG-2016`, `N-BIO2-1.3` (ISO/IEC 27002:2022 5.34, 8.15 en 8.11)

**Toetsing:** Fitness test: `FeatureContextPrivacyTest`;
Reviewpunt: [privacy en dataminimalisatie](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#privacy-en-dataminimalisatie)

### P-06 Gegevens blijven bij de bron

**Statement:** NL Portal haalt gegevens op bij de bronregistratie en slaat ze niet persistent op; vluchtige state
(sessie, cache) mag.

**Rationale:** Common Ground scheidt gegevens van applicaties. Een kopie raakt uit sync met de bron en vergroot
wat er bij een incident kan lekken.

**Implications:** Een module zonder database is de norm (ADR 0013, verfijnd door ADR 0017). Een cache heeft een
eindige levensduur.

**Bron:** `N-CG-5LAGEN`, `N-AVG-2016`

**Toetsing:** Reviewpunt: [privacy en dataminimalisatie](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#privacy-en-dataminimalisatie)

### P-07 Onbereikbaar wie geen recht heeft, inert waar het niet nodig is

**Statement:** Een functie die een tenant niet afneemt, is voor die tenant onbereikbaar en doet niets: de
permission-flag staat fail-closed uit, er zijn geen clients of geheimen voor geconfigureerd en een module die
geen klant afneemt, verdwijnt uit de codebase.

**Rationale:** Wat uitstaat, kan niet aangevallen worden. NIST SP 800-53 noemt dit *least functionality* (CM-7);
in BIO2 valt het onder configuratiebeheer en hardening. Eén image voor alle klanten maakt het niet mogelijk om
code per klant weg te laten.

**Implications:** Least functionality werkt in vier lagen: product, tenant, koppelingen en geheimen,
afhankelijkheden. De uitwerking staat in het ADR-ticket over least functionality
([#532](https://github.com/pinkroccade/nl-portal/issues/532)). Een removability fitness function (een module die
uit de build kan zonder de kern te breken) bestaat nog niet; de ArchUnit-regels van P-08 bewaken alleen de
richting van afhankelijkheden. Tot die fitness function er is, is de toetsing voor modules een reviewpunt.
Voor het frontend-image werkt dezelfde gedachte op runtime-niveau: een minimale nginx zonder dynamische modules, zonder `http2`,
`http3` of `mail`, zonder pakketbeheerder, als gebruiker 101, met alleen de benodigde methoden naar de proxy-locaties en zonder
versie in de headers. Een test bewaakt de config (`scripts/nginx-conf.test.mjs`); de binary bevat nog wel modulecode die de config niet gebruikt.

**Bron:** `N-BIO2-1.3` (ISO/IEC 27002:2022 8.9), `N-ASVS-5.0`

**Toetsing:** Reviewpunt: [least functionality](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#least-functionality);
ArchUnit-regel: `ConfiguratiePropertiesRegels.geenRuntimebredeConfiguratie` (geen runtimebrede `@ConfigurationProperties` in feature-modules, met allowlist en ratchet: elke vermelding heeft reden en ticket, een verouderde vermelding laat de test falen);
Fitness test: `scripts/nginx-conf.test.mjs` (frontend-nginx: methoden, versie, protocollen, gebruiker en basisimage)

### P-08 De kern hangt niet af van een module

**Statement:** De kern en de gedeelde infrastructuur kennen geen functionele module; alleen `app`
stellen de modules samen, en modules hangen niet cyclisch van elkaar af.

**Rationale:** Een module die uit de build kan zonder de kern te breken, is een module die je kunt uitzetten,
vervangen of verwijderen. Dat is de voorwaarde voor P-07 en voor hergebruik door andere organisaties.

**Implications:** Een nieuwe afhankelijkheid van de kern naar een module is een ontwerpfout, ook als hij
tijdelijk lijkt.

**Bron:** `N-CG-5LAGEN`, `N-BIO2-1.3` (ISO/IEC 27002:2022 8.27)

**Toetsing:** ArchUnit-regel: `ArchitectureRules.coreDoesNotDependOnFeature`;
ArchUnit-regel: `ArchitectureRules.sharedInfraDoesNotDependOnFeature`;
ArchUnit-regel: `ArchitectureRules.nothingDependsOnApp`;
ArchUnit-regel: `ArchitectureRules.cycleFree`

### P-09 Open standaarden: pas toe of leg uit

**Statement:** Waar een standaard van de pas-toe-of-leg-uitlijst van Forum Standaardisatie van toepassing is op
wat NL Portal doet, passen we hem toe; waar we dat niet doen, leggen we het uit in een ADR. Is er bij IETF of W3C
al een nieuwere standaard die nog niet op de lijst staat, dan mag die, met uitleg.

**Rationale:** Overheden zijn verplicht deze standaarden te vragen bij aanschaf. Een afwijking zonder uitleg
maakt NL Portal moeilijker af te nemen en te koppelen. De lijst is een bibliotheek van praktische standaarden,
geen checklist: veel ervan raken NL Portal niet. En de lijst loopt achter op IETF en W3C; een standaard die daar
al is opgevolgd, blindelings toepassen is ook geen goed ontwerp.

**Implications:** Een keuze voor een protocol, formaat of interface begint bij de vraag welke standaarden van de
lijst op die keuze van toepassing zijn, niet bij de hele lijst. De uitleg bij een afwijking noemt de standaard en
de reden. Kiezen we een nieuwere IETF- of W3C-standaard boven een standaard van de lijst, dan noemt de uitleg
beide, en waar de lijst-standaard verplicht is, blijven we eraan voldoen of leggen we uit waarom niet.

**Bron:** `N-FS-PTOLU`, `N-NORA-3.0`

**Toetsing:** Reviewpunt: [open standaarden](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#open-standaarden)

### P-10 REST-API's volgen de NL API Design Rules

**Statement:** Een REST-API die NL Portal aanbiedt, volgt de NLGov REST API Design Rules, versie 2.2. Het
GraphQL-contract tussen frontend en backend valt er niet onder; die afwijking wordt uitgelegd volgens P-09.

**Rationale:** De Design Rules maken API's van verschillende overheden voorspelbaar voor afnemers. Versie 2.2 is
vastgesteld maar staat nog niet op de pas-toe-of-leg-uitlijst; daar is versie 2.1 verplicht. Dat is een
voorbeeld van de regel in P-09: een nieuwere standaard dan de lijst, toegepast met uitleg.

**Implications:** Een nieuw REST-endpoint wordt aan de regels van 2.2 getoetst; waar 2.2 afwijkt van de verplichte
2.1, noemt de uitleg beide en blijft de API aan 2.1 voldoen of legt uit waarom niet. De uitleg voor het GraphQL-contract is
een open punt voor de analyse van epic [#530](https://github.com/pinkroccade/nl-portal/issues/530). Een fout van een
REST-endpoint is `application/problem+json` met `status`, `title` en `detail` (RFC 9457) en de extensies `code` en
`correlatieId`; zie [ADR 0031](../development/adr/0031-rest-fouten-als-problem-json.md).

**Bron:** `N-NLAPI-2.2`, `N-FS-PTOLU`, `N-RFC-9457`

**Toetsing:** Fitness test: `RestFaalbeleidTest`;
Reviewpunt: [open standaarden](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#open-standaarden)

### P-11 Toegankelijk volgens WCAG 2.2 AA

**Statement:** De frontend voldoet aan WCAG 2.2 niveau AA; dat is de eis en de baseline. Niveau AAA is het
streven.

**Rationale:** Toegankelijkheid is wettelijk verplicht voor overheidswebsites. De wet verwijst naar EN 301 549 en
dus naar WCAG 2.1; NL Portal houdt een strengere norm aan. WCAG 2.2 is een nieuwere W3C-standaard dan de wet
noemt, toegepast volgens P-09. Een burger die de portal niet kan gebruiken, wordt uitgesloten van zijn eigen
zaken.

**Implications:** Een nieuw component gebruikt semantische HTML en is met het toetsenbord te bedienen. Lint vangt
een deel; wat lint niet ziet (contrast, focusvolgorde, betekenis) is een reviewpunt.

**Bron:** `N-WCAG-2.2`, `N-FS-PTOLU`

**Toetsing:** Lintregel: `eslint-plugin-jsx-a11y` in `frontend/eslint.config.mjs`;
Reviewpunt: [toegankelijkheid](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#toegankelijkheid)

### P-12 Herkenbaar in Common Ground en GEMMA

**Statement:** Elke bouwsteen van NL Portal is te plaatsen in een laag van het Common Ground 5-lagenmodel en
herkenbaar als bouwblok uit GEMMA. In TOGAF-termen: GEMMA en de vijf lagen leveren de architecture building
blocks, de modules zijn de solution building blocks.

**Rationale:** Een gemeente vergelijkt leveranciers in GEMMA-termen. Een bouwsteen die niet te plaatsen is, is
moeilijk af te nemen en moeilijk te vervangen.

**Implications:** Een nieuwe module krijgt een plek in het architectuurmodel (LikeC4, tag `sbb`) en in het 5-lagenmodel, en een regel in de [bouwstenentabel](./arc42/05-bouwblokkenzicht.md#57-bouwstenen-in-togaf-termen) van arc42 hoofdstuk 5; de fitness test faalt zonder die regel. De koppeling van elk ABB aan een GEMMA-referentiecomponent is nog niet getoetst.

**Bron:** `N-CG-5LAGEN`, `N-GEMMA-2`, `N-NORA-3.0`

**Toetsing:** Fitness test: `BouwstenenFitnessTest` (elke module en elk frontendpakket is een SBB dat een ABB realiseert, elk ABB verwijst naar een principe, elke informatiebouwsteen naar een term in `GLOSSARY.md`, elk patroon naar een bestaande ADR);
CI-controle: `mise run likec4:validate`;
Reviewpunt: [Common Ground en GEMMA](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#common-ground-en-gemma)

### P-13 Elke bewering in de documentatie is getest of gegenereerd

**Statement:** Een bewering in de documentatie over de code (een module, een capability, een link, een bron-ID,
een principe) is gegenereerd uit de code of wordt door een controle bewaakt.

**Rationale:** Documentatie die niemand controleert, loopt uit sync met de code; een architect, CISO of afnemer
die erop vertrouwt, beslist dan op verkeerde informatie. NORA vraagt dat de overheid transparant en
verantwoordbaar is.

**Implications:** Een nieuwe soort bewering krijgt een generator of een controle. Een bewering die dat niet kan
krijgen, staat in proza zonder het gezag van een register.

**Bron:** `N-NORA-3.0`

**Toetsing:** CI-controle: `mise run docs:build` (dode links en ankers);
CI-controle: `mise run docs:capabilities-check`;
CI-controle: `mise run compliance:check`

### P-14 Groei mag, vaagheid niet

**Statement:** De structuur van de repository is duidelijk, logisch en herkenbaar: elke map en module heeft één
doel dat uit zijn naam of README blijkt. Groei is geen bezwaar zolang hij volgt uit de principes.

**Rationale:** Een map met een onduidelijke functie vertraagt elke bijdrager en verbergt code die niet meer nodig
is. Omvang is geen doel op zich.

**Implications:** Een nieuwe map of module noemt zijn doel. Een map waarvan niemand het doel kan noemen, is een
kandidaat om op te ruimen. De ArchUnit-regel bewaakt alleen de afwezigheid van cycli; of elke map en module één
doel heeft, is het reviewpunt.

**Bron:** `N-CG-5LAGEN`, `N-GEMMA-2`

**Toetsing:** ArchUnit-regel: `ArchitectureRules.cycleFree`;
Reviewpunt: [structuur](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#structuur)

### P-15 Elke controle bewaakt een principe

**Statement:** Een controle (test, lintregel, CI-stap, scan) bewaakt een principe uit dit register en staat in
verhouding tot de omvang en complexiteit van wat hij bewaakt.

**Rationale:** Een controle zonder doel kost bij elke build tijd en aandacht, en wordt op den duur genegeerd of
omzeild. BIO2 vraagt maatregelen op basis van risico, niet op volledigheid.

**Implications:** Een nieuwe controle noemt het principe dat hij bewaakt. Een controle waarbij geen principe
past, is een kandidaat om te schrappen, of het principe ontbreekt.

**Bron:** `N-BIO2-1.3`

**Toetsing:** CI-controle: `mise run compliance:check` (elk principe heeft een toetsing);
Reviewpunt: [proportionele controles](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#proportionele-controles)

### P-16 Eén implementatie per koppelingsgedrag

**Statement:** Gedrag dat alle koppelingen delen (paginering en de limiet daarop, modulestatus, vertaling van een
bronfout naar het faalbeleid) heeft één implementatie in core. Een module kiest of configureert dat gedrag; hij bouwt
het niet na.

**Rationale:** DRY gaat over kennis, niet over gelijke regels tekst: de regel "404 op de eerste pagina is `null`", de
limiet en de paginavorm zijn kennis en horen op één plek. Een diepe module (veel gedrag achter een kleine interface) levert
meer op dan een ondiepe laag, zoals een basisklasse rond een eenregelige aanroep. Eén plek is ook de enige plek om
resource-limieten (ASVS 15.2.2) en het gedrag bij een falende bron (ASVS 16.5.2) aantoonbaar goed te hebben.

**Implications:** Een tweede `ResultPage`, een eigen limiet of limietexceptie, een eigen paginalus, een
`recordSuccess` buiten core of een `ResponseStatusException` in een client is een ontwerpfout. Core biedt het gedrag als
kleine functies met een callback, niet als klassenhiërarchie. De ArchUnit-regels bewaken de symptomen (typen,
aanroepen, catch-blokken); of een interface diep genoeg is, ziet geen regel en is het reviewpunt. Zie
[ADR 0030](../development/adr/0030-koppelingen-een-implementatie-per-gedrag.md).

**Bron:** `N-ASVS-5.0` (15.1.3, 15.2.2, 13.2.4, 16.5.2, 16.5.3), `N-BIO2-1.3` (ISO/IEC 27002:2022 8.27)

**Toetsing:** ArchUnit-regel: `HttpClientRules.noOwnWebClient`;
ArchUnit-regel: `FaalbeleidRegels.noCatchOfKoppelingException`;
ArchUnit-regel: `PagineringRegels.geenEigenResultPage`;
ArchUnit-regel: `PagineringRegels.nextAlleenInCore`;
ArchUnit-regel: `ModuleStatusRegels.alleenCoreLegtStatusVast`;
ArchUnit-regel: `ArchitectureRules.coreDoesNotDependOnFeature`;
Reviewpunt: [koppelingen in core](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#koppelingen-in-core)

### P-17 De inwoner ziet gegevens compleet, of hoort dat ze het niet zijn

**Statement:** Wat een ingelogde inwoner ziet, is compleet en juist, of de inwoner krijgt een melding dat het dat niet
is. Een stil kortere of lege lijst bestaat niet.

**Rationale:** Een inwoner handelt op wat het portaal toont. Een lijst die stil te kort is (een paginalimiet, een bron die
een deel geeft, een fout halverwege) wordt als volledig gelezen. De AVG vraagt juistheid van persoonsgegevens, en ASVS
16.5.3 vraagt dat falen niet doorgaat alsof alles goed is. De fouttaxonomie van
[ADR 0028](../development/adr/0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md) (besluit 4) is hetzelfde principe
aan de frontendkant.

**Implications:** Een koppeling geeft een uitkomst die onvolledigheid kan dragen (`Volledig` of `Afgekapt`, ADR 0030) en
de aanroeper kiest bewust: een fout, of de gegevens met een `onvolledig`-veld. Een client die maar één pagina leest
terwijl de bron er meer kan geven, is een gat. Hoe de melding eruitziet is een zaak van de frontend; het contract moet
genoeg onderscheid bieden om de juiste melding te kiezen. ArchUnit bewaakt het deel dat bytecode kan zien: de items van een mogelijk
afgekapte lijst worden niet als volledige lijst gelezen, en `ResultPage.results` wordt buiten core alleen via `gebruikerPagineert()` of
`bewustEerstePagina()` gelezen, zodat een bewuste eerste pagina te onderscheiden is van een vergeten `next`. Of die keuze bij de aanroep past
(een vaste eerste pagina op een lijst die de inwoner als volledig ziet), ziet geen regel; dat blijft het reviewpunt.

**Bron:** `N-AVG-2016` (art. 5 lid 1 onder d), `N-ASVS-5.0` (16.5.3)

**Toetsing:** ArchUnit-regel: `PagineringRegels.geenItemsVanAfgekapteLijst`, `PagineringRegels.resultsAlleenViaHelper`;
Reviewpunt: [volledige gegevens](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#volledige-gegevens)

### P-18 Ga uit van een inbreuk

**Statement:** NL Portal gaat ervan uit dat een inbreuk kan optreden, ook bij naleving van ASVS: een ontwerp beperkt de
schade en maakt de inbreuk zichtbaar. Dit is een aanvulling op P-01, geen vervanging.

**Rationale:** ASVS beschrijft hoe we een inbreuk voorkomen; geen verzameling eisen voorkomt alles. NL Portal is een
gedeelde runtime voor meerdere gemeenten en verwerkt overheidsidentiteit en BRP-gegevens, dus de schade van één
inbreuk kan meerdere gemeenten raken. Wat we vooraf beperken, hoeven we achteraf niet te herstellen.

**Implications:** Een ontwerp of wijziging aan authenticatie, autorisatie, geheimen, koppelingen of tenantscheiding
beantwoordt per relevant scenario drie vragen: hoe groot is de blast radius (beperken), welk signaal ziet een
beheerder zonder persoonsgegevens (ontdekken, P-05) en hoe trekken we toegang in en rouleren we geheimen (herstellen).
De scenario's zijn: een overgenomen pod, een gestolen sessie, een gelekt tenantgeheim, een besmette afhankelijkheid of
image, en een overgenomen buurcomponent (Keycloak, cloud gateway, Redis). Buiten scope, wel benoemd: een kwaadwillende
beheerder met volledige clustertoegang en een compromis van het hostingplatform. Het principe geldt bij nieuw werk en
refactoring; bestaande code wordt er niet in één keer aan aangepast, gaten gaan als kleine issues in het backlog
(uitwerking in [ADR 0032](../development/adr/0032-assume-breach-als-aanvulling-op-asvs.md)). Wat de toetsing niet
ziet: er is nog geen automatische controle; het hele principe is een reviewpunt.

**Bron:** `N-NIST-SP-800-207`, `N-BIO2-1.3` (ISO/IEC 27002:2022 5.24 t/m 5.28, 8.15 en 8.16), `N-ASVS-5.0`

**Toetsing:** Reviewpunt: [assume breach](https://github.com/pinkroccade/nl-portal/blob/main/CODING_STANDARDS.md#assume-breach)
