# Architectuurprincipes, ontwerppatronen en standaarden voor de gedeelde KoppelingClient

Geraadpleegd op: 2026-12-13. Onderzoek voor epic [#1136](https://github.com/pinkroccade/nl-portal/issues/1136) (gedeelde
`KoppelingClient` in core: één pager, modulestatus in core, foutvertaling via het faalbeleid, één `ResultPage`). Het onderzoek
voedt een interview en een ADR; het besluit niets. Scope: backend, met expliciete vermelding waar een backendkeuze de frontend
raakt (foutcontract, paginering, statuscodes).

Lezen: **Feit** = met bron; **Interpretatie** = onze conclusie, niet door een bron gedekt. Per bron staat de status van
raadpleging in hoofdstuk 1. Eisnummers zijn alleen genoemd waar ze in de bron zelf zijn gelezen; waar dat niet lukte staat
**niet geverifieerd**. Er is niets in de code, in `principes.md`, in de ADR's of in `GLOSSARY.md` gewijzigd.

## Samenvatting

- **Geen van de standaarden schrijft paginering aan de clientkant voor.** ASVS 5.0.0 noemt paginering nergens (gezocht in alle
  hoofdstukken); de Logius-paginamodule is een concept (2026-12-11) en regelt alleen API's die wij *aanbieden* (Link-header,
  maximum per pagina). Voor B1 en B5 zijn de dragende bronnen dus ASVS-eisen over beschikbaarheid en falen
  (15.1.3, 15.2.2, 13.1.3, 16.5.2, 16.5.3) en DRY, niet een pagineringsregel.
- **B1 en het faalbeleid botsen op één punt.** B1 laat `afval` de soort `PAGINA_LIMIET` vangen en naar `PERIODE_ONGELDIG`
  vertalen. `FaalbeleidRegels.noCatchOfKoppelingException` verbiedt precies dat buiten `core.koppeling` (ratchet die alleen korter
  mag). Zonder een core-helper of een nieuwe ratchet-ingang faalt T3 op de ArchUnit-regel.
- **B4 lost een bestaand risico in het foutcontract op.** `ZakenApiClient` vertaalt een 401 van de *bron* (onze eigen
  machine-identiteit wordt geweigerd) naar `ResponseStatusException(UNAUTHORIZED)`. ADR 0028 laat de frontend elke HTTP 401 als
  "sessie verlopen" behandelen. Een configuratiefout bij een bron kan zo als uitlogreden bij de inwoner aankomen (afgeleid uit de
  code, niet end-to-end getest). Daarnaast ziet de huidige status-ratchet `ZakenApiClient` niet, omdat die regel alleen
  `..service..`-pakketten toetst.
- **Het REST-foutcontract wijkt af van de API Design Rules.** `RestFaalbeleid` antwoordt met `application/json`
  `{code, correlatieId}`, terwijl `/core/error-handling/problem-details` (ADR 2.2.3) `application/problem+json` met `status`,
  `title` en `detail` eist. `ModuleGateWebFilter` doet het wel volgens RFC 9457. Of P-10 op deze BFF-endpoints van toepassing is,
  is een open vraag. Daarnaast lopen de versies in `principes.md` en het bronnenregister achter (2.2.1, "niet op de lijst";
  Logius publiceert 2.2.3, Forum Standaardisatie toont 2.2 als verplicht).
- **De patroonbronnen steunen B1, B2, B3 en B5.** DRY gaat over *kennis* ("single, unambiguous, authoritative representation"),
  niet over gelijke regels tekst: dat steunt één pager en één `ResultPage` (B1, B5) en laat de herhaalde eenregelige
  `koppeling()` toe (B2). Ousterhouts ondiepe module verklaart waarom een basisklasse daar niets oplevert. Fowlers circuit breaker
  zegt dat niet elke fout de breaker hoort te laten afslaan en dat statuswijzigingen gelogd en gemonitord horen te worden. Dat
  dekt B3 en de keuze om `PAGINA_LIMIET` en `HOST_BINDING` niet als storing te tellen. Let op: vandaag telt de paginalimiet
  wel als storing (`ANTWOORD_ONBRUIKBAAR`, `isStoring = true`).

## 1. Bronnen en status van raadpleging

| Bron | Versie en datum | Status van raadpleging |
|---|---|---|
| [OWASP ASVS 5.0.0](https://github.com/OWASP/ASVS/tree/v5.0.0_release/5.0/en), hoofdstukken V2, V4, V9, V10, V12, V13, V14, V15, V16 | 5.0.0, tag `v5.0.0_release` (commit `5cf9b03`) | Ruwe Markdown via de GitHub-API opgehaald. Eisteksten letterlijk gelezen voor alle eisen in de tabellen hieronder |
| [BIO2 v1.3, Staatscourant 2026, 7416 n1](https://zoek.officielebekendmakingen.nl/stcrt-2026-7416-n1.html) | 1.3 definitief (2026-01-09), gepubliceerd 2026-03-05 | Via een samenvattende fetch-tool: overheidsmaatregelen bij 5.14, 5.15, 8.3, 8.6, 8.15, 8.16, 8.20, 8.21, 8.25 t/m 8.29. Citaten zijn kort; de ISO-controltitels staan niet in de tekst en zijn niet geverifieerd |
| [NLGov REST API Design Rules 2.2.3](https://gitdocumentatie.logius.nl/publicatie/api/adr/2.2.3/) | 2.2.3, *Definitive version*, pagina gedateerd 2026-12-08 | Via een samenvattende fetch-tool; regel-ID's en de normatieve zinnen zijn door de tool geciteerd |
| [API Design Rules Module: Pagination](https://logius-standaarden.github.io/API-mod-pagination/) | Concept (*draft*), 2026-12-11, geen versienummer | Via een samenvattende fetch-tool. De gepubliceerde URL op gitdocumentatie gaf HTTP 404 |
| [Forum Standaardisatie: REST API Design Rules](https://www.forumstandaardisatie.nl/open-standaarden/rest-api-design-rules) | Pagina zonder wijzigingsdatum | Via een samenvattende fetch-tool |
| [NL GOV Assurance profile for OAuth 2.0](https://gitdocumentatie.logius.nl/publicatie/api/oauth/v1.1.0/) | 1.1.0, definitief (2024-12-03); dit is de laatst gepubliceerde versie | Via een samenvattende fetch-tool. Een editor's draft 1.2.0 bestaat ([PDF](https://logius-standaarden.github.io/OAuth-NL-profiel/api-oauth-1.2.0.pdf)); niet gelezen |
| [OpenID NLGov](https://gitdocumentatie.logius.nl/publicatie/api/oidc/) | 1.0.1, definitief (2023-09-18) | Via een samenvattende fetch-tool, tot en met §7.3 |
| [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457.html) | Standards Track, juli 2023, vervangt RFC 7807 | Via een samenvattende fetch-tool |
| [RFC 8725](https://www.rfc-editor.org/rfc/rfc8725.html) | BCP 225, februari 2020 | Via een samenvattende fetch-tool (inhoudsopgave §3 en normatieve zinnen) |
| [RFC 9700](https://www.rfc-editor.org/rfc/rfc9700.html) | BCP 240, januari 2025 | Via een samenvattende fetch-tool; §2 en §4.13 |
| [WCAG 2.2](https://www.w3.org/TR/WCAG22/) | W3C Recommendation, REC-WCAG22-20241212 | Via een samenvattende fetch-tool: 2.2.1, 2.2.6, 3.1.5, 3.3.1, 3.3.3, 3.3.4, 3.3.7, 4.1.3 |
| [ETSI EN 301 549, versielijst](https://www.etsi.org/deliver/etsi_en/301500_301599/301549/) en [Europese Commissie: geharmoniseerde norm](https://digital-strategy.ec.europa.eu/en/policies/web-accessibility-directive-standards-and-harmonisation) | v4.1.1 gepubliceerd 2026-09-02; geharmoniseerd is nog v3.2.1 (EC-pagina bijgewerkt 2026-11-23) | Alleen versielijst en EC-pagina; de norm zelf niet gelezen |
| [Digitoegankelijk: wat is verplicht](https://www.digitoegankelijk.nl/wetgeving/wat-is-verplicht) | Pagina zonder datum | Via een samenvattende fetch-tool. De tekst van het Besluit digitale toegankelijkheid overheid op wetten.overheid.nl niet gelezen |
| [GraphQL-specificatie, september 2025](https://spec.graphql.org/September2025/) | Edition September 2025 | §7.1.6 Errors via een samenvattende fetch-tool |
| [GraphQL over HTTP](https://http-spec.graphql.org/draft/) | *Current Working Draft* | Via een samenvattende fetch-tool; de uitkomst over statuscodes was tegenstrijdig, dus **niet geverifieerd** |
| [Robert C. Martin, *The Clean Architecture*](https://blog.cleancoder.com/uncle-bob/2012/08/13/the-clean-architecture.html) | 2012-08-13 | Via een samenvattende fetch-tool |
| [Robert C. Martin, *The Single Responsibility Principle*](https://blog.cleancoder.com/uncle-bob/2014/05/08/SingleReponsibilityPrinciple.html) | 2014-05-08 | Via een samenvattende fetch-tool |
| [Hunt en Thomas, *The Pragmatic Programmer*, tips](https://pragprog.com/tips/) | 20th Anniversary Edition, tip 15 | Via een samenvattende fetch-tool |
| [Ousterhout en Martin, *A Philosophy of Software Design vs Clean Code*](https://github.com/johnousterhout/aposd-vs-clean-code) | Gesprekken september 2024 t/m februari 2025 | Via een samenvattende fetch-tool, eerste 100.000 tekens |
| [Martin Fowler, *Gateway*](https://martinfowler.com/articles/gateway-pattern.html) | 2021-08-10 | Via een samenvattende fetch-tool |
| [Martin Fowler, *CircuitBreaker*](https://martinfowler.com/bliki/CircuitBreaker.html) | 2014-03-06 | Via een samenvattende fetch-tool |
| [ArchUnit User Guide](https://www.archunit.org/userguide/html/000_Index.html) | 1.5.1 | Via een samenvattende fetch-tool; §8.6 (`FreezingArchRule`) |
| Code op `chore/keycloak-basisimage-glibc-1109` (gelijk aan `main` op `0506bbb2f` voor de gelezen bestanden) | 2026-12-13 | Zelf gelezen: `core/koppeling/*`, `FaalbeleidRegels`, `HttpClientRules`, `GraphQLExceptionHandler`, `RestFaalbeleid`, `ModuleGateWebFilter`, `ZakenApiClient` (delen) |

**Niet gelezen of niet geverifieerd:**

- De primaire tekst van SOLID (Martin, *Design Principles and Design Patterns*, 2000), van *Clean Code* en van *A Philosophy of
  Software Design*. Voor Ousterhout en Clean Code is het gesprek tussen beide auteurs gebruikt; voor OCP en DIP geen primaire bron.
- Eric Evans' *anti-corruption layer* en Fowlers *Layer Supertype*: genoemd als patroonnaam, bron niet geraadpleegd.
- ISO/IEC 27002:2022 zelf (betaald). BIO2-overheidsmaatregelen wel, ISO-maatregelen en -titels niet.
- De volledige tekst van het Besluit digitale toegankelijkheid overheid en van EN 301 549 v4.1.1.
- RFC 9110 (HTTP-semantiek van 401, 502, 504): uit kennis, niet opnieuw gelezen.
- Het gedrag van Kotlin `internal` en `inline` in bytecode (naammangeling, inlining bij de aanroeper): uit kennis, niet in deze
  sessie tegen de Kotlin-documentatie gecontroleerd. Het raakt twee voorgestelde ArchUnit-regels (hoofdstuk 5).

## 2. Per standaard: eis, betekenis voor onze backend, afdwingbaarheid

Kolom *Toetsing*: **ArchUnit**, **test** (unit-, integratie- of fitness test), **lint** of **review**. Het ASVS-niveau staat
tussen haakjes; P-01 neemt L2 als basis, L3 alleen waar de matrix het noemt.

### 2.1 OWASP ASVS 5.0.0

Feit: ASVS 5.0.0 bevat het woord *paginat* in geen enkel hoofdstuk (gezocht in V1 t/m V17 en de appendices van de tag). Er is
dus geen ASVS-eis die paginering aan de clientkant voorschrijft; de eisen hieronder dragen B1 en B5 indirect.

| Eis (niveau) | Kern van de eis (geverifieerd) | Betekenis voor onze backend | Toetsing |
|---|---|---|---|
| 16.5.1 (L2) | Generieke melding bij een onverwachte of beveiligingsgevoelige fout; geen stacktraces, queries, sleutels of tokens | Bestaat: `GraphQLExceptionHandler` en `RestFaalbeleid` geven code en `correlatieId`, nooit de melding van de bron. B4 houdt dat zo: een domeinfout in plaats van een `ResponseStatusException` met bronstatus | Test (bestaande handler-tests); ArchUnit (`noResponseStatusExceptionInServices`) bewaakt een deel |
| 16.5.2 (L2) | De applicatie blijft veilig werken als een externe bron faalt, bijvoorbeeld met circuit breakers of *graceful degradation* | Draagt B3: één passieve stand per (OIN, module, API) in core, en `lijstZonderMislukteBronnen` als benoemde degradatie | Test (core); review voor de keuze welke fouten degraderen |
| 16.5.3 (L2) | Falen is netjes en veilig; geen *fail-open*, bijvoorbeeld een transactie verwerken ondanks fouten | Interpretatie: stille afkapping (bevinding 3 van #1136) is geen fail-open in beveiligingszin, maar wel een uitkomst die doorgaat alsof alles goed is. B1 kiest bij de limiet een fout, niet een afgekapte lijst: dat past. B5 "bewust eerste N" past alleen als de uitkomst dat zichtbaar maakt | Test (pager: limiet geeft fout); review (B5-uitzonderingen) |
| 16.5.4 (L3) | Een *last resort*-afhandelaar vangt alle onafgehandelde excepties | Bestaat voor GraphQL (`else -> onbekend`) en voor REST via `RestFaalbeleid` alleen in twee resources (`BerichtDocumentResource`, `TaakDocumentResource`); `ZaakDocumentResource` erft er niet van | Test; review |
| 16.3.4 (L2) | Onverwachte fouten en falende beveiligingsmaatregelen loggen, zoals *backend TLS failures* | Een TLS-fout tussen de cloud gateway en de bron ziet de app alleen als het antwoord van de gateway. Zie open vraag 7 | Review; integratietest alleen voor TLS-fouten die de app zelf ziet |
| 16.2.1 (L2) | Elke logregel heeft metadata (wanneer, waar, wie, wat) | `KoppelingException` logt koppeling, soort en `correlatieId`; de tenant staat in de MDC. B3 voegt een statuswijziging toe die dezelfde sleutel moet loggen | Test (logregel-assertie); review |
| 16.2.5 (L2) | Gevoelige gegevens alleen loggen volgens hun beschermingsniveau | Bestaat: `problem` en `cause` van een `KoppelingException` gaan niet de log in. Een pager die een `next`-URL logt kan een zaak-URL of BSN-filter loggen | ArchUnit (`noWiretap`, `noRequestDetailLogging` bestaan); review voor eigen logregels in de pager |
| 16.4.1 (L2) | Logcomponenten coderen gegevens tegen log injection | Raakt de pager als hij `next` of een paginanummer van de bron logt | Review |
| 15.1.3 (L2) | Documentatie noemt tijd- of resourcevretende functionaliteit en hoe verlies van beschikbaarheid wordt voorkomen, ook als het antwoord langer duurt dan de timeout van de afnemer | `allePaginas` is zo'n functie: tot 100 sequentiële aanroepen per resolver. De limiet en de standaardwaarde horen in de documentatie (blauwdruk, arc42) | Review (documentatie); test (limiet) |
| 15.2.2 (L2) | Verdediging tegen verlies van beschikbaarheid door zulke functionaliteit, volgens de gedocumenteerde aanpak | `MAX_PAGINAS`, de gelijktijdigheidslimiet en de circuit breaker per tenant en koppeling. B1 maakt de limiet uniform | Test (pager) |
| 13.1.2 (L3) | Per gebruikte dienst het maximum aantal gelijktijdige verbindingen en het gedrag bij dat maximum documenteren | Bestaat in de code (`LIMIET`, 503); documentatie per koppeling is niet gecontroleerd | Review |
| 13.1.3 (L3) | Per externe dienst een resourcestrategie: timeouts, foutafhandeling, retries met limieten; voor synchrone HTTP korte timeouts en geen of beperkte retries | De pager herhaalt niets bij een fout (goed); B1 moet dat zo houden | Test; review |
| 13.2.6 (L3) | Per verbinding de gedocumenteerde configuratie volgen (parallelle verbindingen, timeouts, retries) | Valt samen met 13.1.2 en 13.1.3 | Review |
| 13.2.4 (L2) | Een allowlist bepaalt met welke externe systemen de applicatie mag praten | Host-binding in `KoppelingClient` (een `next`-URL buiten de basis-URL wordt niet aangeroepen). B1 houdt de host-binding in `KoppelingClient`: dat is precies deze eis | ArchUnit (`noOwnWebClient`, `noWebClientInModules` bestaan); test (host-binding) |
| 15.3.2 (L2) | De backend volgt geen redirects naar externe URL's, tenzij bedoeld | Niet gecontroleerd in `KoppelingWebClientFactory`. Een `next`-link is geen HTTP-redirect, maar heeft hetzelfde risico; de host-binding dekt het | Test |
| 4.2.5 (L3) | Geen URI's of headers bouwen die te lang zijn voor de ontvanger | Raakt de pager als hij query-parameters opnieuw aan een `next`-URL toevoegt; de huidige loop stuurt de query alleen bij pagina 1 mee | Test |
| 4.3.1 (L2) | Allowlist, diepte- of aantalbegrenzing of kostenanalyse tegen dure GraphQL-queries | Open in de matrix ([#214](https://github.com/pinkroccade/nl-portal/issues/214)). Interpretatie: de pager vermenigvuldigt het aantal bronaanroepen per veld; samen met geneste velden wordt de versterking groter. B1 en #214 horen samen gewogen te worden | Test (zodra #214 er is) |
| 2.4.1 (L2) | Anti-automatisering tegen overmatig gebruik van dure functies | Zelfde punt als 4.3.1, van de kant van de inwoner | Review |
| 13.2.1 (L2) | Backend-naar-backendverkeer geauthenticeerd met serviceaccounts, kortlevende tokens of certificaten, niet met vaste wachtwoorden of API-sleutels | Raakt het uitgaande verkeer: mTLS via de cloud gateway (certificaat, buiten de app) en ZGW-JWT's uit `ZgwJwtGenerator`. Hoe de ZGW-JWT's ondertekend worden, is niet onderzocht | Review |
| 12.3.1, 12.3.2 (L2) | TLS voor alle uitgaande verbindingen; TLS-clients valideren certificaten | App naar gateway: TLS niet gecontroleerd in dit onderzoek | Review; integratietest |
| 12.3.5 (L3) | Sterke authenticatie tussen interne diensten, zoals TLS-clientauthenticatie | Interpretatie: de gateway doet mTLS naar de bron; tussen app en gateway is dat niet vastgesteld | Review |
| 10.1.1 (L2) | Tokens alleen naar componenten die ze nodig hebben | Raakt de pager: credentials gaan alleen naar de eigen bron (host-binding) | ArchUnit (bestaand); test |
| 14.2.1 (L1) | Gevoelige gegevens niet in URL of querystring | Een `next`-URL van een ZGW-bron kan een BSN-filter bevatten (bijvoorbeeld `rol__betrokkeneIdentificatie__...`). Dat volgt uit de bron-API; wij loggen hem niet | Review |

### 2.2 BIO2 v1.3

Feit: BIO2 heeft bij 8.6 (capaciteitsbeheer), 8.25, 8.26 en 8.28 **geen overheidsmaatregel**; daar geldt alleen de
ISO/IEC 27002-maatregel, die niet is gelezen. De overheidsmaatregelen die wel raken:

| Maatregel | Kern (geverifieerd, verkort) | Betekenis voor onze backend | Toetsing |
|---|---|---|---|
| 8.15.01 | Een logregel bevat minimaal actie, object, resultaat, herkomst, actor en tijdstip | Een logregel van de pager of van een statuswijziging (B3) noemt koppeling (object), soort (resultaat), tenant en `correlatieId`. "Actor" is bij een passieve stand de tenant, niet de inwoner (P-05: geen BSN in de log) | Test; review |
| 8.15.02 | Een logregel bevat nooit gegevens die de beveiliging kunnen doorbreken | Dezelfde regel als ASVS 16.2.5; bestaat in `KoppelingException` | ArchUnit (bestaand); review |
| 8.15.03 | Overzicht van gegenereerde logbestanden | Geen effect van #1136 | n.v.t. |
| 8.16.02, 8.16.03 | Duidelijke escalatieregels en monitoring met detectie en respons | Interpretatie: de modulestatus van B3 is een monitoringsignaal per tenant. Wanneer "storing" naar beheer escaleert, is een operationele afspraak, geen code | Review (runbook) |
| 8.21.01, 8.21.02 | Maatregelen tegen beschikbaarheidsaanvallen bij koppelpunten met externe zones; verkeer bewaken | De gateway is het koppelpunt; in de app de limiet en de breaker | Review |
| 8.27.01 | Architectuurprincipes zoals *security by design* en *security by default* vastleggen, onderhouden en toepassen | Draagt het register van ADR 0023 zelf; #1136 hoort zijn principes te noemen | CI (`compliance:check`) |
| 8.29.01 | Gestructureerde, waar mogelijk geautomatiseerde acceptatietesten met verslag | ArchUnit-regels en pager-tests zijn het bewijs van "werking" | CI |
| 8.03.01 | Informatie met specifiek belang fysiek of logisch isoleren | B3: de stand per (OIN, module, API) mag niet over tenants lekken; de sleutel bevat de OIN | Test (stand per tenant) |
| 5.14.04 | Actuele registratie van internetfacing systemen en API's | Raakt alleen API's die wij aanbieden; geen effect van #1136 | n.v.t. |

### 2.3 NLGov REST API Design Rules 2.2.3

Feit: de regels gaan over REST-API's die een organisatie *aanbiedt*. Er is geen regel die GraphQL in- of uitsluit en geen regel
voor de clientkant. Paginering en rate limiting hebben in de kern **geen regel**; paginering staat in een conceptmodule.

| Regel | Kern (geverifieerd) | Betekenis voor onze backend | Toetsing |
|---|---|---|---|
| `/core/error-handling/problem-details` | Fouten met 4xx of 5xx MOETEN `application/problem+json` (of `+xml`) gebruiken, met `status`, `title` en `detail` | `ModuleGateWebFilter` voldoet. `RestFaalbeleid` niet: `application/json` met `{code, correlatieId}`. Geldt alleen als P-10 op deze endpoints van toepassing is (open vraag 3). Raakt de frontend: de `errorLink` uit ADR 0028 leest REST-statussen | Test (contracttest per REST-handler); ArchUnit kan niet zien welk media type een handler teruggeeft |
| `/core/http-response-code` | Semantisch passende HTTP-statuscode | B4: een 401 van de bron is geen 401 van onze API (de sessie van de inwoner is geldig); een 502 of 403 past beter. Raakt de frontend direct (zie 2.6) | Test |
| `/core/error-handling/invalid-input` | Ongeldige invoer geeft 400 | Geen effect van #1136 | n.v.t. |
| `/core/version-header` | `API-Version` in elke response | Geen effect van #1136; niet gecontroleerd of onze REST-endpoints hem zetten | n.v.t. |
| `/pagination/format`, `/pagination/limits`, `/pagination/links`, `/pagination/sorting` (concept) | Eén pagineringsmethode; standaard- en maximumgrootte (maximum SHOULD), boven het maximum 400; `Link`-header met `first`, `prev`, `next`; deterministische volgorde | Geldt voor API's die wij aanbieden, niet voor de ZGW-bronnen die wij lezen (die gebruiken `next` in de body, volgens hun eigen standaard). Voor onze pager is alleen "deterministische volgorde" een aandachtspunt: zonder vaste sortering kan een item over twee pagina's dubbel of niet voorkomen. Concept, dus niet normatief | Review |

**GraphQL en REST samen (interpretatie).** De Design Rules gelden voor de REST-kant (P-10); het GraphQL-contract valt er niet
onder en de uitleg staat open in epic #530. Een GraphQL-fout heeft geen HTTP-status per veld: de foutvorm zit in
`errors[].extensions` (GraphQL-specificatie §7.1.6: `extensions` is "reserved for implementers"). Het gevolg voor #1136: één
foutvertaling in core moet op twee oppervlakken landen, als `extensions.code` en als REST-status met problem+json. De lijst in
`foutcodes.snapshot` is al de ene bron voor beide; `RestFaalbeleid` gebruikt dezelfde codes maar niet de problem+json-vorm.

### 2.4 NL GOV OAuth 2.0-profiel 1.1.0 en OpenID NLGov 1.0.1

| Eis | Kern (geverifieerd via samenvatting) | Betekenis voor onze backend | Toetsing |
|---|---|---|---|
| OAuth 2.1.1, 2.3.3 | Vertrouwelijke client authenticeert met `private_key_jwt`; iGov-NL staat `tls_client_auth` toe | Bestaat voor de login (`InloggenTest`). Niet geraakt door #1136 | Test (bestaand) |
| OAuth 2.3.4 | Bij verschillende organisaties PKIoverheid-certificaten met OIN | Interpretatie: dit gaat over de sleutels van OAuth-clients. Het uitgaande mTLS-verkeer naar bronnen loopt via de cloud gateway, niet via de app | Review |
| OAuth 2.4.1 | Geautoriseerde verzoeken over TLS; de client valideert het certificaat van de resource server | Geldt voor de app als client van de gateway; niet onderzocht | Review |
| OAuth 4.2, 4.3 | Resource server: geen tokens in query-parameters; `aud` controleren; beperkt welke AS hij vertrouwt | NL Portal is geen resource server (ADR 0022, `AuthenticatiePadRulesTest`). Niet geraakt | ArchUnit (bestaand) |
| OAuth: foutantwoorden | Het profiel noemt geen eisen aan `WWW-Authenticate` of 401/403-foutcodes (gezocht, niet gevonden) | Geen eis vanuit het profiel voor het foutcontract van #1136 | n.v.t. |
| OIDC 4.3.1, 4.3.4 | RP authenticeert met `private_key_jwt` of mTLS; ID-token handtekening, `iss`, `aud`, `nonce`, tijden, `acr` valideren | Bestaat (BFF-login). Niet geraakt | Test (bestaand) |

Interpretatie over de relatie met het uitgaande verkeer: de bronnen achter de gateway (ZGW, Diftar) gebruiken geen OAuth uit dit
profiel maar hun eigen authenticatie (ZGW-JWT) plus mTLS op de gateway. Het profiel zegt daar niets over. De enige eis die
#1136 raakt is indirect: een weigering door de bron (401) is een fout van *onze* client-identiteit, niet van de inwoner. Dat
pleit voor B4.

### 2.5 RFC 9457, RFC 8725, RFC 9700

| Bron en sectie | Kern (geverifieerd) | Betekenis voor onze backend | Toetsing |
|---|---|---|---|
| RFC 9457 §3.1.1, §4.2.1 | Zonder `type` geldt `about:blank`: geen extra betekenis boven de statuscode | `KoppelingProblem` synthetiseert `urn:nl-portal:koppeling:<soort>`. Een nieuwe soort `PAGINA_LIMIET` krijgt zo een eigen type-URN | Test |
| RFC 9457 §3.1.2 | `status` is alleen advies; de generator MOET dezelfde code in de HTTP-response gebruiken | Raakt `RestFaalbeleid` als het naar problem+json gaat | Test |
| RFC 9457 §3.1.4 | `detail` helpt de client het probleem op te lossen, geen debuginformatie | Past bij ADR 0003: bronwaarden niet naar de browser | Test (bestaand) |
| RFC 9457 §3.2 | Clients MOETEN onbekende extensies negeren | Een extensie `correlatieId` of `code` in een REST-probleem is toegestaan en breekt geen client | n.v.t. |
| RFC 9457 §5 | Geen implementatiedetails zoals een stack dump via HTTP | Zelfde als ASVS 16.5.1 | Test (bestaand) |
| RFC 8725 §3.8, §3.9, §3.11, §3.12 | Issuer, subject en audience valideren; expliciete typing aanbevolen; validatieregels voor verschillende JWT-soorten wederzijds uitsluitend | Niet geraakt door #1136. Relevant voor `ZgwJwtGenerator` (uitgaand) en de logout-token-validatie | Test (bestaand voor logout) |
| RFC 9700 §2.3 | Access tokens SHOULD audience-beperkt zijn; een resource server MOET een token voor een ander weigeren | Niet geraakt (geen resource server) | ArchUnit (bestaand) |
| RFC 9700 §2.5 | Asymmetrische clientauthenticatie aanbevolen | Bestaat (`private_key_jwt`) | Test (bestaand) |
| RFC 9700 §4.13 | Een TLS-terminerende reverse proxy MOET inkomende headers saneren; de verbinding proxy-applicatie beschermen | Gaat over een *inkomende* proxy. Voor de uitgaande gateway is er geen equivalente eis in RFC 9700 | n.v.t. |

### 2.6 WCAG 2.2, EN 301 549, Besluit digitale toegankelijkheid overheid

Feit: WCAG 2.2 is W3C Recommendation (2024-12-12). EN 301 549 v4.1.1 is op 2026-09-02 gepubliceerd; de Europese Commissie noemt
op 2026-11-23 nog v3.2.1 als geharmoniseerde norm. Digitoegankelijk.nl noemt WCAG 2.1 A en AA als verplichting onder het
Besluit. P-11 kiest WCAG 2.2 AA; dat blijft een strengere eigen keuze.

Feit: de foutcriteria van WCAG (3.3.1, 3.3.3, 3.3.4) gaan over **invoerfouten** en transacties, niet over het falen van een
bron. Ze raken #1136 dus niet rechtstreeks. Wel relevant:

| Criterium | Kern | Wat het backend-foutcontract moet bieden (interpretatie) | Toetsing |
|---|---|---|---|
| 4.1.3 Status Messages (AA) | Statusberichten zijn programmatisch te bepalen zonder focus | Frontendtaak. De backend levert een stabiele, machineleesbare code (`extensions.code`) zodat de frontend het juiste bericht en de juiste rol kiest | Lint en review (frontend) |
| 3.3.1, 3.3.3 (A, AA) | Invoerfout aanwijzen en in tekst beschrijven; correctiesuggestie als die bekend is | Alleen waar een bronfout een invoerfout is (bijvoorbeeld `PERIODE_ONGELDIG` in afval). De backend levert dan een domeincode, geen tekst | Test (code per geval) |
| 3.1.5 Reading Level (AAA, streven) | Tekst boven het niveau van lager voortgezet onderwijs krijgt een eenvoudiger versie | De GraphQL-`message` is "intended for the developer" (specificatie §7.1.6). De burgertekst hoort dus uit de vertaling in de frontend te komen, niet uit de backend | Review |
| 2.2.1 Timing Adjustable (A) | Tijdslimieten aanpasbaar of te verlengen | Niet geraakt door #1136; wel door de foutcode die de frontend als "sessie verlopen" leest (zie B4) | Test (frontend `errorLink`) |

Interpretatie voor #1136: het backendcontract hoeft geen burgertekst te leveren, maar wel **genoeg onderscheid** om een
*juiste* tekst te kiezen. Drie gevallen waar dat nu of na #1136 misgaat:

1. Een 401 van de bron die als HTTP 401 bij de frontend aankomt: de inwoner leest "sessie verlopen" terwijl de koppeling faalt (B4).
2. `PAGINA_LIMIET` als `KOPPELING_FOUT`: de inwoner leest "het bronsysteem is tijdelijk niet bereikbaar" terwijl de bron werkt
   en te veel resultaten geeft. Opnieuw proberen helpt dan niet.
3. Een lijst die bewust de eerste N toont (B5): zonder signaal in het contract kan de frontend niet melden dat de lijst
   onvolledig is. ADR 0028 besluit 4 eist dat de gebruiker nooit denkt dat een pagina compleet is.

### 2.7 Clean Architecture, SOLID, DRY, Clean Code en deep modules

| Bron | Kern (geverifieerd) | Verhouding tot de andere bronnen (interpretatie) | Afdwingbaar met ArchUnit? |
|---|---|---|---|
| Clean Architecture (Martin, 2012) | *Dependency Rule*: broncode-afhankelijkheden wijzen alleen naar binnen; grenzen kruisen via een interface die de binnenste laag bezit; alleen eenvoudige datastructuren kruisen de grens | De regel is in deze repo al P-08 (`coreDoesNotDependOnFeature`). B1 volgt hem: `Pagina<T>` is een interface van core die modules implementeren (`DiftarPagina`) | Ja, goed: richting van afhankelijkheden is bytecode-zichtbaar |
| SRP (Martin, 2014) | Eén reden om te veranderen; die reden is een groep belanghebbenden | Een pager verandert alleen als de pagineringsconventie van bronnen verandert; een module verandert om zijn domein. Dat steunt de pager in core | Nauwelijks: "reden om te veranderen" is niet in bytecode zichtbaar. Review |
| OCP, DIP (SOLID) | Niet in primaire bron gelezen | DIP is hetzelfde mechanisme als de grenskruising in Clean Architecture; OCP zie je in `maxPaginas` als parameter en `haal` als functie-argument | DIP deels (richting); OCP niet |
| DRY (Hunt en Thomas, tip 15) | "Every piece of knowledge must have a single, unambiguous, authoritative representation within a system" | DRY gaat over kennis. De 404-regel op de eerste pagina, de limiet en de paginavorm zijn kennis: één plek (B1, B5). Negen keer `register.current(MODULE)` is geen herhaalde kennis maar herhaalde syntaxis (B2) | Deels: een tweede `ResultPage` of een eigen limietexceptie is zichtbaar (naam, type). Een eigen loop niet |
| Deep modules (Ousterhout) | Een diepe module biedt veel functionaliteit achter een kleine interface; een ondiepe module heeft een interface die bijna even groot is als de implementatie | Werkt DRY uit naar ontwerp: een basisklasse voor `koppeling()` (B2) is ondiep, een pager met één functie en een callback is diep | Nee, alleen indirect: een ratchet tegen de *symptomen* van een omzeilde diepe module |
| Clean Code versus APOSD | Beide auteurs zijn het eens dat modulair ontwerp waardevol is en overdecompositie bestaat; oneens over methodelengte en commentaar | B1 kiest "een functie, geen klassenhiërarchie": de kant van Ousterhout. De mutatiegate (80 %) is een praktisch argument voor dezelfde keuze | Nee. Review |

Verhouding tot ArchUnit (interpretatie): ArchUnit ziet bytecode (User Guide §1, §6.1). Daarmee zijn richting (Clean
Architecture, P-08), aanwezigheid van types en aanroepen (een tweede `ResultPage`, een aanroep van `recordSuccess` buiten core) en
`catch`-blokken toetsbaar. Niet toetsbaar zijn de bedoeling (SRP), de diepte van een interface en een loop over pagina's. Voor dat
deel is het patroon in deze repo een **ratchet op het symptoom** plus een reviewpunt; ArchUnit kent hiervoor `FreezingArchRule`
(§8.6), de repo gebruikt eigen ratchet-lijsten met een `verouderd`-controle.

## 3. Bestaande principes versus bronnen

| Onderwerp | Wat er al is | Dekking | Gat of afwijking |
|---|---|---|---|
| Foutafhandeling naar de browser (ASVS 16.5.1, RFC 9457 §5) | ADR 0003 (aanvulling 2026-12-04), `GraphQLExceptionHandler`, `RestFaalbeleid`, P-01 | Gedekt in code en ADR | Geen principe noemt het faalbeleid; het hangt aan P-01 algemeen. Geen matrixrij voor 16.5.x in de [normatieve bronnen](../../compliance/normatieve-bronnen.md) |
| Degradatie en circuit breaker (ASVS 16.5.2) | ADR 0003 punt 5 en `lijstZonderMislukteBronnen`, de breaker in `KoppelingBewaker`, de modulestatus | Gedekt in code | Geen matrixrij; geen principe. De definitie "welke fout telt als storing" staat alleen in code (`isStoring`) en straks in het ADR van T10 |
| Volledigheid voor de inwoner | ADR 0028 besluit 4 ("de gebruiker mag nooit denken dat een pagina compleet is"), `isOnvolledig` in `lijstZonderMislukteBronnen` | Gedekt voor mislukte bronnen in een lijst | Niet voor afkapping op paginagrootte (bevinding 3) en niet voor "bewust eerste N" (B5). Geen principe; kandidaat voor een nieuw principe of een uitbreiding van P-05 of P-13 |
| Uitgaand verkeer (ASVS 13.1.x, 13.2.x, 15.1.3, 15.2.2) | `HttpClientRules`, host-binding, limiet, breaker | Gedekt in code en ArchUnit | Geen matrixrijen voor 13.1.2, 13.1.3, 13.2.4, 13.2.6, 15.1.3, 15.2.2, 15.3.2. Documentatie van limieten per koppeling niet gecontroleerd |
| REST-foutvorm (ADR `/core/error-handling/problem-details`) | P-10 (Design Rules 2.2), ADR 0002 (RFC 9457 voor de ZGW-laag) | Deels: `ModuleGateWebFilter` voldoet | `RestFaalbeleid` wijkt af. RFC 9457 staat niet als bron in het register (ADR 0002 en `KoppelingProblem` gebruiken hem wel) |
| Versie van de Design Rules | P-10 en register noemen 2.2 en 2.2.1, "staat nog niet op de lijst" | Achterhaald | Logius publiceert 2.2.3 (definitief, 2026-12-08); de Forum-pagina toont 2.2 als verplicht. Wat precies is besloten op 2025-11-25, is niet vastgesteld |
| Modulaire kern (Clean Architecture) | P-08 met vier ArchUnit-regels | Gedekt | B3 zet de module- en API-naam als *gegeven* in core; dat is geen afhankelijkheid en botst niet met P-08 |
| Diepe modules, DRY | Vocabulaire van `codebase-design`; ADR 0003 (consequenties *locality* en *leverage*) | Alleen als werkwijze | Geen principe. P-14 gaat over mappen, niet over moduleontwerp. Kandidaat-principe zonder ID (zie open vraag 1) |
| Logging (BIO2 8.15.01, ASVS 16.2.1) | P-05 (geen BSN in logs), `KoppelingException`-documentatie | Gedekt voor privacy | Geen controle op de minimale velden van 8.15.01 |
| Toegankelijk foutcontract (WCAG 2.2) | P-11 (frontend), ADR 0028 (vier uitkomsten) | Gedekt aan de frontendkant | P-11 zegt niets over wat de backend moet leveren. Het onderscheid tussen de drie gevallen in 2.6 ontbreekt in het contract |
| ADR 0003 punt 4 | "Geen nieuw exception-type" | Al als achterhaald gemarkeerd in de aanvulling | Geen gat |
| ADR 0023 | Elk principe heeft een bron en een toetsing | Werkt | Een nieuw principe uit #1136 krijgt een ID via een PR op het register; dit onderzoek noemt geen ID om `compliance:check` niet te laten falen |

## 4. Koppeling met #1136

Per besluit: welk principe, welk patroon, welke standaard, en waar #1136 afwijkt of spanning heeft. Een afwijking vraagt uitleg
en goedkeuring door de eigenaar.

### B1. Eén pager in core

- **Principes:** P-08 (de pager staat in core, modules implementeren `Pagina<T>`); P-01 via ASVS 15.2.2 en 16.5.3; DRY.
- **Patronen:** *Iterator* als hogere-ordefunctie met strategie-argument (`haal`); *Dependency Inversion* (interface in core);
  *Gateway* (Fowler: één toegangspunt dat de mechaniek van de externe API verbergt).
- **Standaarden:** ASVS 15.1.3, 15.2.2, 13.1.3, 13.2.4 (host-binding blijft in `KoppelingClient`), 16.5.3. Geen pagineringsregel
  voor clients in ASVS of de Design Rules.
- **Spanning 1 (expliciet benoemen):** B1 laat `afval` een `KoppelingException` van soort `PAGINA_LIMIET` vangen. Dat is een
  overtreding van `FaalbeleidRegels.noCatchOfKoppelingException`; de catch-ratchet mag alleen korter worden. Opties: een
  core-helper in de stijl van `nietGevondenAlsNull` (bijvoorbeeld een functie die een benoemde soort naar een domeinwaarde
  vertaalt), of `afval` op de ratchet met reden en ticket.
- **Spanning 2:** `PAGINA_LIMIET` met status 502. RFC 9110 noemt 502 een ongeldig antwoord van de upstream (uit kennis). De bron
  antwoordt geldig, maar te veel. Voor de frontend wordt het `KOPPELING_FOUT` met de tekst "tijdelijk niet bereikbaar"; dat is
  niet juist (zie 2.6 punt 2).
- **Gedragswijziging:** vandaag maakt `paginaLimietBereikt()` een `ANTWOORD_ONBRUIKBAAR` met `isStoring = true`, dus telt de
  limiet voor de breaker. B1 maakt hem niet-storing. Dat is een bewuste wijziging die in het ADR hoort.
- **Frontend:** geen schemawijziging; wel een andere uitkomst als een lijst nu stil wordt afgekapt en straks volledig of met fout komt.

### B2. Geen gedeelde client-basisklasse of `koppeling()`-helper

- **Principes:** geen principe in het register; de onderbouwing is *deep modules* en DRY als kennis.
- **Patronen:** afgewezen *Layer Supertype* (bron niet geraadpleegd); wel modulegrens via `internal`.
- **Standaarden:** geen.
- **Afwijking:** geen. Wel een toetsingsvalkuil: Kotlin `internal` is in bytecode `public` met een gemangelde naam (uit kennis,
  niet geverifieerd). Een ArchUnit-regel "`koppeling()` is niet publiek" moet daar rekening mee houden.

### B3. Modulestatus in core

- **Principes:** P-08 (module- en API-naam als gegeven); P-01 via ASVS 16.5.2; P-05 (geen BSN in de stand of log).
- **Patronen:** *Circuit Breaker* (Fowler: niet elke fout laat de breaker afslaan; statuswijzigingen loggen en monitoren);
  passieve *health check* (patroonbron niet geraadpleegd); cross-cutting concern in de *Gateway*.
- **Standaarden:** ASVS 16.5.2, 16.2.1; BIO2 8.15.01, 8.16.02 en 8.16.03, 8.03.01 (stand per OIN).
- **Spanning:** de definitie "een 4xx van de bron is bereikbaar" gaat uit van een 4xx van de *bron*. Achter de cloud gateway kan
  een 4xx ook van de gateway komen (bijvoorbeeld een geweigerde policy of een mTLS-fout als 403). Dan staat de stand op "werkend"
  terwijl niemand de bron bereikt. Niet geverifieerd hoe de gateway zulke fouten meldt.
- **Frontend:** ADR 0028 besluit 4 leest `degraded` als toestand vóór het verzoek. Meer modules met een passieve stand betekent
  meer kans op een melding "tijdelijk niet beschikbaar"; het risico "geen aanroep gedaan is geen storing" staat al in #1136.

### B4. Foutvertaling naar `ResponseStatusException` verdwijnt uit `zaken-api`

- **Principes:** ADR 0003 (faalbeleid); P-01 via ASVS 16.5.1; P-10 voor de REST-kant.
- **Patronen:** *exception translation* in de gateway (Fowler *Gateway*; *anti-corruption layer* van Evans, niet geraadpleegd).
- **Standaarden:** Design Rules `/core/http-response-code`; RFC 9457 §3.1.2 (status in body gelijk aan HTTP-status).
- **Afwijking:** geen; B4 *verwijdert* een afwijking. Bijkomende bevinding: `noResponseStatusExceptionInServices` toetst alleen
  `..service..`. `ZakenApiClient` en `ObjectsApiClient` staan in `..client..` en worden alleen door de catch-ratchet gezien.
- **Frontend (expliciet):** dit wijzigt wat de frontend ziet. Een bron-404 wordt `null` (lege weergave) of `KOPPELING_FOUT`,
  afhankelijk van de aanroeper; een bron-401 wordt `KOPPELING_FOUT` in plaats van een 401 die de `errorLink` als verlopen sessie
  leest. Welke REST-endpoints de 401 vandaag doorgeven, is niet getest.

### B5. Eén `ResultPage`

- **Principes:** DRY; P-14 (één plek, één doel).
- **Patronen:** gedeeld datatype in core (*Published Language* in DDD-termen; bron niet geraadpleegd).
- **Standaarden:** ASVS 16.5.3 indirect; ADR 0028 besluit 4 (intern).
- **Spanning (expliciet benoemen):** "bewust eerste N, met een commentaar" informeert de ontwikkelaar, niet de inwoner. Volgens
  ADR 0028 besluit 4 en de lijn "stille afkapping is een bug" hoort een bewuste afkapping zichtbaar te zijn in de uitkomst
  (zoals `isOnvolledig`), of moet het endpoint aantoonbaar nooit meer dan N geven.

### B6. Eerste migratie: `afval`

- **Principes:** geen; procesbesluit volgens `epic-werkwijze.md` (patroonticket).
- **Standaarden:** geen.
- **Spanning:** T3 is ook het ticket waar spanning 1 van B1 (catch van `PAGINA_LIMIET`) het eerst optreedt. Het patroonticket
  legt dus ook vast hoe een module een benoemde koppelingsfout naar een domeinuitkomst vertaalt.

## 5. Voorgestelde ArchUnit-regels

Kandidaatnamen; de definitieve naamgeving hoort bij T9 (#1145). **Bestaat** = al in `backend/architecture-test`.

| Status | Kandidaatnaam | Wat hij toetst | Principe of bron | Opmerking |
|---|---|---|---|---|
| Bestaat | `FaalbeleidRegels.noCatchOfKoppelingException` | Geen `catch` van `KoppelingException` buiten `core.koppeling`; ratchet | ADR 0003, ASVS 16.5.3 | Botst met B1 voor `afval` (spanning 1) |
| Bestaat | `FaalbeleidRegels.noResponseStatusExceptionInServices` | Geen `ResponseStatusException` in `..service..`; ratchet | ADR 0003, ASVS 16.5.1 | Ziet `..client..` niet |
| Bestaat | `HttpClientRules.noOwnWebClient`, `noWebClientInModules`, `noStoredKoppelingClient`, `koppelingPackagesOnlyInCore`, `noWiretap`, `noRequestDetailLogging` | Alle uitgaande HTTP via `KoppelingClient`; geen logging van headers en bodies | ASVS 13.2.4, 16.2.5, 10.1.1 | Ongewijzigd |
| Bestaat | `ArchitectureRules.coreDoesNotDependOnFeature` | Core kent geen module | P-08, Clean Architecture | Bewaakt B3 (module als gegeven, niet als type) |
| Bestaat (test, geen ArchUnit) | `FoutcodesTest` met `foutcodes.snapshot` | Elke foutcode die een handler kan zetten | ADR 0028 besluit 3 | Een eigen code voor `PAGINA_LIMIET` zou hier zichtbaar worden |
| Nieuw | `PagineringRegels.geenEigenResultPage` | Geen klasse met eenvoudige naam `ResultPage` buiten `core.koppeling`; ratchet met de zes modules | DRY, B5 | Eenvoudig; bytecode-zichtbaar |
| Nieuw | `PagineringRegels.geenEigenPaginaLimiet` | Geen exceptieklasse met `PaginaLimiet` in de naam en geen veld of constante `MAX_PAGINAS` buiten core; geen aanroep van `paginaLimietBereikt` buiten core (zodra die privé is, vervalt dit deel) | DRY, B1, ASVS 15.2.2 | Toetst het symptoom van een eigen loop, niet de loop zelf |
| Nieuw | `PagineringRegels.resultsAlleenMetNext` | Een klasse buiten core die `ResultPage.getResults()` aanroept, roept ook `getNext()` aan of staat op een allowlist met reden ("bewust eerste N") | B5, ADR 0028 besluit 4 | Heuristiek: vangt bevinding 3; een allowlist maakt de bewuste gevallen zichtbaar |
| Nieuw | `ModuleStatusRegels.alleenCoreLegtStatusVast` | Geen aanroep van `ModuleStatusRegistry.recordSuccess` of `recordFailure` buiten `core`; ratchet met `ZakenApiClient` tot T4 | B3, ASVS 16.5.2 | Al gepland in T9 |
| Nieuw | `FaalbeleidRegels.noResponseStatusExceptionInClients` (of de bestaande regel verbreden naar alles buiten `..web..`) | Geen `ResponseStatusException` in `..client..`-pakketten | ADR 0003, Design Rules `/core/http-response-code` | Dicht het gat bij B4 |
| Nieuw | `KoppelingClientRegels.koppelingNietPubliek` | Een methode buiten core met retourtype `KoppelingClient` is niet publiek | B2 | Kotlin `internal` en `suspend` veranderen naam en signatuur in bytecode (uit kennis, niet geverifieerd); de regel moet op gemangelde namen en het `Continuation`-argument letten |
| Geen ArchUnit (test) | Pager-tests in core | 404 op pagina 1 geeft `null`; 404 op pagina 2 is een fout; limiet geeft `PAGINA_LIMIET`, niet-storing; `next` buiten de basis-URL wordt niet aangeroepen; query alleen bij pagina 1 | B1, ASVS 13.2.4, 4.2.5 | Hoort bij T1 en de mutatiegate |
| Geen ArchUnit (test) | Contracttest REST-fouten | Elke REST-handler geeft bij een fout `application/problem+json` met `status`, `title`, `detail` | Design Rules, RFC 9457 | Alleen als open vraag 3 met "ja" wordt beantwoord |
| Geen ArchUnit (review) | Diepte van de pager, één reden om te veranderen | Niet in bytecode zichtbaar | Ousterhout, SRP | Reviewpunt in `CODING_STANDARDS.md`, bijvoorbeeld onder *Structuur* |

Interpretatie: Kotlin `inline`-functies (zoals de `reified`-varianten van `getAllPages`) worden bij de aanroeper ingevoegd. Een
regel die op een aanroep van zo'n functie toetst, ziet de aanroep zelf niet maar wel wat erin staat (uit kennis, niet
geverifieerd). Toets daarom op de niet-inline lidfunctie van `KoppelingClient`.

## 6. Open vragen voor het interview

1. **Principe of niet?** Moet "één implementatie per koppelingsgedrag in core (pager, status, foutvertaling)" een principe in het
   register worden, of blijft het een ADR? Als principe: welke normatieve bron (ADR 0023 eist er een) en welke toetsing?
2. **Volledigheid als principe.** Wordt "de inwoner ziet nooit een stil afgekapte of onvolledige lijst als volledig" een principe
   (bron: ADR 0028, AVG-juistheid?) met de regel `resultsAlleenMetNext` als toetsing? Wat is dan het contract voor "bewust eerste N" (B5)?
3. **Geldt P-10 voor de BFF-REST-endpoints?** Zo ja, dan wijkt `RestFaalbeleid` af van `/core/error-handling/problem-details`
   en hoort dat in #1136 of in een eigen ticket. Zo nee, dan hoort die uitleg (pas toe of leg uit, P-09) in een ADR, samen met de
   GraphQL-uitleg uit #530.
4. **Catch van `PAGINA_LIMIET` in `afval`.** Core-helper of ratchet-ingang? En hoort `PERIODE_ONGELDIG` als domeincode in
   `foutcodes.snapshot` en in de vier uitkomsten van ADR 0028?
5. **Status en code van `PAGINA_LIMIET`.** 502 en `KOPPELING_FOUT` ("tijdelijk niet bereikbaar"), of een eigen code zodat de
   frontend kan zeggen dat er te veel resultaten zijn en dat opnieuw proberen niet helpt?
6. **Breaker-gedrag.** Akkoord dat de paginalimiet niet meer als storing telt (vandaag wel)? Een bron die structureel meer dan 100
   pagina's geeft, is misschien een configuratie- of misbruiksignaal dat beheer wel wil zien. Logregel of metriek in plaats van breaker?
7. **Gateway-fouten.** Hoe meldt de cloud gateway een mTLS- of policyfout aan de app (status, problem+json)? Zonder onderscheid
   telt B3 een 4xx van de gateway als "bron bereikbaar" en is ASVS 16.3.4 (backend TLS-fouten loggen) voor de app niet te halen.
8. **Bron-401.** Wat moet de frontend zien als de bron onze machine-identiteit weigert: `KOPPELING_FOUT` met referentie (voorstel
   B4) of iets eigens? Welke REST-endpoints geven vandaag een 401 door (te testen vóór T5)?
9. **GraphQL-versterking.** Wegen we B1 samen met #214 (ASVS 4.3.1)? Eén GraphQL-query kan nu tot 100 bronaanroepen per veld kosten.
10. **Deterministische volgorde.** Vraagt de pager een vaste sortering bij bronnen die dat ondersteunen, om dubbele of ontbrekende
    items over pagina's te voorkomen (conceptregel `/pagination/sorting`, voor aanbieders)?
11. **Register bijwerken.** Wie werkt de versie van de Design Rules (2.2.3, status op de lijst) en RFC 9457 als bron bij, en de
    ontbrekende matrixrijen voor ASVS 13.1.x, 13.2.x, 15.1.3, 15.2.2 en 16.5.x? Dat valt buiten #1136, maar het ADR van T10 verwijst ernaar.
12. **Afwijkingen goedkeuren.** Welke van de spanningen in hoofdstuk 4 (B1 spanning 1 en 2, B3 gateway-4xx, B5 bewust eerste N)
    accepteert de eigenaar als bewuste afwijking, en waar wordt dat vastgelegd: in het ADR van T10 of per ticket?
