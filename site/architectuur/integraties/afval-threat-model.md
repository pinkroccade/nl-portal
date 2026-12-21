# Threat model afval (Diftar)

Threat model voor de keten browser → BFF → Haal Centraal BRP → Diftar Ledigingen API (NewWaste, bij de eerste
gemeente de implementatie van Ecologium), opgesteld vóór de bouw van de AfvalService. Ingevuld volgens het
[threat-model-werkblad](../../development/workflows/threat-model-template.md) voor ticket
[#927](https://github.com/pinkroccade/nl-portal/issues/927), onderdeel van epic
[#616](https://github.com/pinkroccade/nl-portal/issues/616).

Bronnen:

- de besluiten in [#396](https://github.com/pinkroccade/nl-portal/issues/396) met de
  [herijking van 2026-12-06](https://github.com/pinkroccade/nl-portal/issues/396#issuecomment-7459356999);
- `diftar-openapi.yaml` 1.2.0 en
  [ADR 0001](https://github.com/pinkroccade/diftar-api/blob/main/docs/adr/0001-client-credentials-security.md) en
  [ADR 0002](https://github.com/pinkroccade/diftar-api/blob/main/docs/adr/0002-security-conform-nl-gov-oauth-profiel.md)
  in [pinkroccade/diftar-api](https://github.com/pinkroccade/diftar-api), en de README van de mock daar;
- de code op de integratiebranch `feat/afval-616` (stand 2026-12-06): de klassen die hieronder als aanwezige
  beheersing staan, zijn daar gelezen. De module `afval` zelf bestaat nog niet.

De termen Woonadres, Inschrijfdatum, Verblijfsobject, Lediging, Storting, Afvalverbruik en Belastingjaar volgen het
[glossarium](../../development/glossarium.md).

## Integratie / wijziging

- **Wat**: de module `afval`. Een ingelogde burger ziet het Afvalverbruik op het eigen Woonadres in één
  Belastingjaar: de Ledigingen van de minicontainer en de Stortingen in verzamelcontainers. Alleen lezen. De
  GraphQL-oppervlakte is `afvalVerbruik(belastingjaar: Int!)` en `afvalBelastingjaren` (#931).
- **Trust-boundary**: een nieuwe pijl `nlPortal.backend -> diftar` naast de bestaande pijlen `burger ->
  nlPortal.frontend` en `nlPortal.backend -> haalCentraalBrp` in `site/likec4` (view `index`). De pijl naar Diftar
  staat nog niet in het model (zie [Open punten](#open-punten)). Het verkeer loopt van de backend via de cloud gateway
  en een besloten lijn naar NewWaste; TLS is verplicht.
- **Data die de boundary oversteekt**:
  - browser → BFF: alleen het belastingjaar; terug het Afvalverbruik en het gebruikte Woonadres ter informatie
    (straat, huisnummer, postcode, woonplaats).
  - BFF → BRP: het BSN van de ingelogde burger (bestaande koppeling); terug de verblijfplaats, de datum aanvang
    adreshouding (Inschrijfdatum) en `adresseerbaarObjectIdentificatie`.
  - BFF → Diftar: óf postcode, huisnummer, huisletter en huisnummertoevoeging, óf `verblijfsobjectIdentificatie`, plus
    `vanaf` en `totEnMet`, als queryparameters, en een access token (`private_key_jwt`) of een API-key. **Nooit een
    BSN.** Terug: per Lediging datum, fractie en gewicht; per Storting datum, fractie, volume en container.

Het kernprobleem: de Diftar-API kent geen burgers en controleert niet wie welk adres opvraagt (diftar-api ADR 0001,
"Consequenties"). Wie de API met een geldig token aanroept, krijgt de gegevens van elk adres. De regel "alleen het
eigen Woonadres, en alleen sinds de Inschrijfdatum" bestaat dus uitsluitend in NL Portal, in de AfvalService (#930).

## STRIDE

| Categorie | Vraag | Van toepassing? | Mitigatie |
|---|---|---|---|
| **S**poofing | Kan de andere partij zich voordoen als iemand anders (bijv. een vervalst OIDC-token, een nagemaakte ZGW-bron)? | Ja | Burger: de bestaande BFF-sessie en `PortalAuthentication`; een gemachtigde krijgt geen Afvalverbruik in v1 ([R3](#r3-vertegenwoordiging-en-machtiging)), een bedrijf nooit ([R16](#r16-een-bedrijf-of-bedrijfsgemachtigde-ziet-afvalverbruik)). Bron: host-binding en verplichte HTTPS in productie en acceptatie ([R10](#r10-geheim-of-sleutel-van-de-koppeling)). |
| **T**ampering | Kan data onderweg of bij de bron worden gemanipuleerd zonder dat NL Portal het merkt? | Ja | Adres en periode komen alleen uit de BRP, niet uit de query ([R2](#r2-een-query-die-het-adres-laat-sturen)); een fout wordt nooit een lege lijst ([R9](#r9-een-fout-wordt-een-lege-lijst)); onnauwkeurige adresmatch bij de bron blijft een restrisico ([R14](#r14-adresmatch-bij-de-bron)). |
| **R**epudiation | Kan een actie (bijv. een ingediend verzoek) achteraf worden ontkend bij gebrek aan logging? | Beperkt | Alleen lezen, voor de eigen gegevens. Geen verwerkingslog in v1; volgt met #940 ([R15](#r15-herleidbaarheid-van-inzage)). |
| **I**nformation disclosure | Kan deze boundary gevoelige data lekken (aan de verkeerde klant, in een log, in een foutmelding)? | Ja, hoofdrisico | [R1](#r1-diftar-autoriseert-niet-hoofdrisico) tot en met [R5](#r5-gegevens-van-vorige-bewoners), [R7](#r7-de-verkeerde-tenant-of-een-module-die-uit-staat), [R8](#r8-bsn-of-adres-in-logs-en-foutmeldingen) en [R17](#r17-een-burger-ingeschreven-in-een-andere-gemeente). |
| **D**enial of service | Kan deze integratie NL Portal (of andersom het externe systeem) laten vastlopen bij misbruik of overbelasting? | Ja | Paginalimiet, host-binding van `next`, limiet per tenant en koppeling, timeout en circuit breaker ([R12](#r12-paginering-en-aanroepvolume-als-dos)). |
| **E**levation of privilege | Kan een klant/ketenpartner iets zien of doen dat niet bij zijn rol hoort via deze boundary? | Ja | Een bedrijf of bedrijfsgemachtigde ziet Afvalverbruik van een adres ([R16](#r16-een-bedrijf-of-bedrijfsgemachtigde-ziet-afvalverbruik)); een gecompromitteerde backend ziet alle adressen ([R11](#r11-gecompromitteerde-backend)); verkeerde toggle-evaluatie ([R6](#r6-verkeerde-toggle-evaluatie)); verschil tussen mock en echte API ([R13](#r13-verschil-tussen-de-mock-en-de-echte-api)). |

## Risico's, maatregelen en bewijs

Per risico: de dreiging, wat er al in de code staat, de maatregel en de test die hem bewijst. Een test zonder
bestaande naam is een opdracht aan het genoemde ticket; de naam is een voorstel, de bewering is bindend.

### R1. Diftar autoriseert niet (hoofdrisico)

- **Dreiging**: elke aanroep van de Diftar-API met een geldig token en een willekeurig adres of Verblijfsobject geeft
  het Afvalverbruik van dat adres terug. Een fout in NL Portal die een ander adres doorlaat dan het Woonadres van de
  ingelogde burger, lekt dus direct de gegevens van andere huishoudens, zonder dat Diftar het merkt.
- **Aanwezig**: `HaalCentraalBrpService.getPersoon` haalt de persoon op met het BSN uit
  `PortalAuthentication.identiteit`, via de BRP-koppeling van de tenant. ArchUnit (`AuthenticatieParameterRegels`)
  dwingt af dat elke root-handler de identiteit ontvangt; `IdentityRules` dat alleen de authenticatiemodule een
  `Identiteit` bouwt.
- **Maatregel**: de AfvalService is de enige plek die een Diftar-aanvraag samenstelt, en de enige invoer is
  `PortalAuthentication` en het belastingjaar. Het adres of het Verblijfsobject komt altijd uit de BRP-verblijfplaats
  van de ingelogde burger, in hetzelfde request opgehaald. Er gaat geen aanvraag naar Diftar voordat alle controles
  uit R3 tot en met R6, R16 en R17 geslaagd zijn.
- **Bewijs**:
  - #930 `AfvalServiceTest`: "de Diftar-aanvraag bevat precies de adresvelden uit de BRP van de ingelogde burger";
    "bij elke weigering (machtiging, geen Woonadres, geen Inschrijfdatum, ongeldig belastingjaar) gaat er geen
    aanvraag naar Diftar" (de stub van de client registreert nul aanroepen).
  - #931 `AfvalQueryIT`: "een inwoner ziet de Ledigingen en Stortingen van het eigen BRP-adres; de Diftar-aanvraag
    bevat dat adres" (`MockWebServer` controleert de queryparameters van de aanvraag).

### R2. Een query die het adres laat sturen

- **Dreiging**: een argument voor adres, postcode, BSN of id in de GraphQL-query, nu of bij een latere uitbreiding,
  of een interne overload van de service die zo'n argument aanneemt. Dan bepaalt de browser welk adres Diftar
  bevraagt (R1). Een verborgen menu-item in de frontend beschermt niets.
- **Aanwezig**: GraphQL weigert een onbekend argument bij de validatie van de query, vóór de resolver draait.
- **Maatregel**: het schema heeft alleen `belastingjaar: Int!`; `afvalBelastingjaren` heeft geen argumenten. De
  publieke functies van de AfvalService nemen geen adres, BSN, Verblijfsobject of periode aan. Het teruggegeven
  `adres` is alleen ter informatie en wordt nergens als invoer gelezen.
- **Bewijs**:
  - #931 `AfvalQueryIT`: "een query met een extra argument zoals `postcode` of `bsn` wordt geweigerd en er gaat geen
    aanvraag naar Diftar"; "`afvalVerbruik` heeft precies één argument, `belastingjaar`" (introspectie van het schema).
  - #930 `AfvalServiceTest`: de signatuur zelf (alleen `PortalAuthentication` en het belastingjaar) is het bewijs
    tijdens het compileren; de review van #930 controleert dat er geen tweede publieke ingang is.

### R3. Vertegenwoordiging en machtiging

- **Dreiging**: `HaalCentraalBrpService.getPersoon` bevraagt de BRP met het BSN van de **vertegenwoordigde**, niet van
  de ingelogde gebruiker. Logt een gemachtigde in namens een ander, dan zou de module het Afvalverbruik op het Woonadres
  van de vertegenwoordigde tonen, zonder de verwerkingslog die het besluit daarvoor vraagt (#939, #940).
- **Aanwezig**: `Identiteit` scheidt `gebruiker` (actor) en `vertegenwoordigde`; `Inlogmiddel.DIGID_MACHTIGEN`
  bestaat; `machtigingsbereikUuids` staat op de identiteit.
- **Maatregel**: in v1 krijgt alleen een burger die voor zichzelf handelt Afvalverbruik. Elk teken van
  vertegenwoordiging geeft `AFVAL_NIET_BIJ_MACHTIGING`; is niet vast te stellen of er vertegenwoordiging is, dan ook
  (fail closed). Een bedrijf valt onder [R16](#r16-een-bedrijf-of-bedrijfsgemachtigde-ziet-afvalverbruik). Welke signalen
  vertegenwoordiging aantonen, legt het werkpakket van #930 vast (zie [Open punten](#open-punten)).
- **Bewijs**: #930 `AfvalServiceTest`: "een gemachtigde krijgt `AFVAL_NIET_BIJ_MACHTIGING` en er gaat geen aanvraag
  naar BRP of Diftar"; #931 `AfvalQueryIT`: "een gemachtigde krijgt
  `AFVAL_NIET_BIJ_MACHTIGING` in `extensions.code`".

### R4. Geen Woonadres

- **Dreiging**: een briefadres, een verblijf in het buitenland, een onbekende verblijfplaats of een locatie zonder
  adres wordt toch als Woonadres gebruikt. Bij een briefadres bevraagt de module het adres van een ander huishouden.
- **Aanwezig**: niets specifieks; `getPersoon` geeft de verblijfplaats zoals de BRP die levert.
- **Maatregel**: een toelatingslijst, geen uitsluitingslijst: alleen een verblijfplaats die een binnenlands Woonadres
  is, telt. Al het andere, ook een soort verblijfplaats die de code niet kent, geeft `AFVAL_GEEN_ADRES`, zonder
  aanvraag naar Diftar. Een binnenlands Woonadres in een andere gemeente valt hier niet onder; dat is
  [R17](#r17-een-burger-ingeschreven-in-een-andere-gemeente).
- **Bewijs**: #930 `AfvalServiceTest`: "een briefadres, een verblijf in het buitenland, een onbekende verblijfplaats en
  een locatie zonder adres geven elk `AFVAL_GEEN_ADRES`"; "een onbekend soort verblijfplaats geeft `AFVAL_GEEN_ADRES`".

### R5. Gegevens van vorige bewoners

- **Dreiging**: een nieuwe bewoner ziet de Ledigingen en Stortingen van de vorige bewoners van hetzelfde
  Verblijfsobject, omdat de periode vóór de Inschrijfdatum begint.
- **Aanwezig**: niets; de Inschrijfdatum (datum aanvang adreshouding) zit niet per se in de BRP-velden die een tenant
  configureert (`modules.brp`).
- **Maatregel**:
  - `vanaf` = max(1 januari van het belastingjaar, Inschrijfdatum); `totEnMet` = 31 december. Een latere
    Inschrijfdatum is altijd leidend.
  - Het toegestane bereik is max(huidig jaar − 2, jaar van de Inschrijfdatum) tot en met het huidige jaar; daarbuiten
    `AFVAL_PERIODE_ONGELDIG`.
  - Ontbreekt de Inschrijfdatum, dan `AFVAL_INSCHRIJFDATUM_ONTBREEKT` (fail closed).
  - Een onvolledige datum uit de BRP (alleen jaar, of jaar en maand) wordt nooit naar beneden afgerond: de periode
    begint nooit vóór de laatst mogelijke dag. Of zo'n datum wordt afgerond of als ontbrekend telt, is een
    [open punt](#open-punten).
  - Aanvulling uit dit threat model (verdediging in de diepte): de AfvalService laat elke Lediging of Storting met een
    datum buiten `vanaf`..`totEnMet` weg, ook als Diftar die toch teruggeeft. Zo hangt de regel niet af van een correct
    periodefilter bij de bron.
- **Bewijs**: #930 `AfvalServiceTest`: "de periode begint nooit vóór de Inschrijfdatum"; "een Inschrijfdatum midden in
  het belastingjaar zet `vanaf` op die datum"; "een belastingjaar vóór het jaar van de Inschrijfdatum geeft
  `AFVAL_PERIODE_ONGELDIG`"; "een ontbrekende Inschrijfdatum geeft `AFVAL_INSCHRIJFDATUM_ONTBREEKT` en geen
  Diftar-aanvraag"; "een Lediging vóór `vanaf` in het antwoord van Diftar wordt niet getoond"; "`afvalBelastingjaren`
  begint niet vóór het jaar van de Inschrijfdatum".

### R6. Verkeerde toggle-evaluatie

- **Dreiging**: de toggle `ops.afval.zoeken-op-verblijfsobject` wordt verkeerd of niet geëvalueerd, met drie mogelijke
  gevolgen: beide adresvormen gaan tegelijk mee (Diftar matcht dan op iets anders dan bedoeld), er volgt een stille
  terugval naar de adresvelden als het Verblijfsobject ontbreekt, of het BSN belandt in de evaluatiecontext.
- **Aanwezig**: `FeatureGate` gooit nooit en geeft bij een fout de standaardwaarde (`FeatureGateTest`: `an unknown ops
  flag falls back to its default`). `FeatureContextFactory` bouwt de context per request uit de tenant, de omgeving en
  het gebruikerstype, zonder persoonsgegeven (ADR 0020; `FeatureContextFactoryTest`: `the context never holds a user
  id, only tenant, environment and user type`); zonder tenant is er geen context.
- **Maatregel**: de toggle wordt één keer per request geëvalueerd, met de context van `FeatureContextFactory`. Uit,
  of niet te evalueren: de adresvelden. Aan: alleen `verblijfsobjectIdentificatie`; ontbreekt
  `adresseerbaarObjectIdentificatie` in de BRP, dan `AFVAL_GEEN_ADRES`, zonder terugval. De client kent een gesloten
  type (`Adresvelden` óf `Verblijfsobject`), zodat beide vormen tegelijk niet te bouwen zijn.
- **Bewijs**:
  - #930 `AfvalServiceTest`: "toggle uit: de aanvraag bevat de adresvelden en geen `verblijfsobjectIdentificatie`";
    "toggle aan: alleen `verblijfsobjectIdentificatie`"; "toggle aan zonder Verblijfsobject in de BRP:
    `AFVAL_GEEN_ADRES` en geen aanvraag"; "een evaluatiefout gedraagt zich als uit"; "de evaluatiecontext bevat geen
    BSN".
  - #929 `DiftarClientTest`: "met een Verblijfsobject gaat alleen `verblijfsobjectIdentificatie` mee, geen
    adresvelden".
  - #931 `AfvalQueryIT`: "met de toggle aan bevat de aanvraag alleen `verblijfsobjectIdentificatie`".

### R7. De verkeerde tenant, of een module die uit staat

- **Dreiging**: een burger van gemeente A raakt de Diftar-koppeling of de BRP-koppeling van gemeente B, of bereikt de
  module bij een gemeente waar hij uit staat.
- **Aanwezig**: `KoppelingRegister.current` leest de tenant uit de `TenantContext` en faalt zonder tenant (fail closed,
  nooit een standaardtenant). De module-gate (`ModuleFlag`, `@ModuleEndpoint`, ADR 0026) laat een endpoint alleen door
  als `permission.afval.enabled` aan staat én de tenant de koppeling `afval` heeft (`ModuleGateTest`: `a missing flag
  and an unknown tenant mean off`). ArchUnit (`ModuleGateRegels`) eist de annotatie op elke controller.
- **Maatregel**: de module gebruikt alleen `KoppelingRegister.current("afval")` en de bestaande
  `HaalCentraalBrpService`; de `ModuleFlag` van `afval` noemt de koppeling `afval` en vereist `haalcentraal-brp`. De
  module bewaart geen client en geen resultaat tussen requests.
- **Bewijs**: #931 `AfvalQueryIT`: "module uit: `MODULE_NOT_AVAILABLE`"; "twee tenants (`TestTenants`): de aanvraag van
  een inwoner van tenant A komt alleen bij de Diftar van tenant A aan"; #928: de ArchUnit-regels voor de module-gate en
  de afhankelijkheid van `haalcentraal-brp` slagen voor `afval`.

### R8. BSN of adres in logs en foutmeldingen

- **Dreiging**: het BSN, het Woonadres, het Verblijfsobject of de Inschrijfdatum komt in een logregel, een
  exceptiebericht, een `toString` of een foutmelding in de browser. Concreet: de Diftar-mock zet het opgevraagde adres
  in de `detail` van een 404, en de echte API mag dat ook. Een onbekende exceptie komt bij `GraphQLExceptionHandler`
  terecht als `ONBEKENDE_FOUT`, en dan gaat de volledige uitzondering met stacktrace naar de log.
- **Aanwezig**: `KoppelingException` heeft een generiek bericht met alleen de `correlatieId`; de bronwaarden staan
  alleen in `problem`, dat niet gelogd mag worden (ADR 0003, ADR 0028). `GraphQLExceptionHandler` geeft de browser bij
  een koppelingsfout alleen `KOPPELING_FOUT` en de `correlatieId` (`GraphQLExceptionHandlerTest`: `een fout van een
  koppeling toont de browser alleen een generieke melding en de referentie, nooit de details van de bron`).
  `KoppelingClient` logt geen headers en geen bodies. `Vertegenwoordigde` maskeert het BSN in `toString`.
- **Maatregel**:
  - Elke `AFVAL_*`-fout heeft een vast Nederlands bericht zonder BSN, adres, Verblijfsobject of datum, en wordt een
    bekende fout in de GraphQL-afhandeling, nooit een `ONBEKENDE_FOUT`.
  - Een Diftar-404 wordt `AFVAL_ADRES_ONBEKEND` zonder de `detail` van de bron.
  - De AfvalService logt geen invoer of uitvoer van BRP en Diftar, en ook niet `KoppelingException.problem`.
  - Domeintypen met een adres of Verblijfsobject maskeren dat in `toString`.
  - Restrisico: de adresvelden staan als queryparameters in de URL (contract van de API), dus in de toegangslogs van
    de cloud gateway en van NewWaste. Dat zijn geen logs van NL Portal; ze bevatten geen BSN. In de backend is geen
    tracing-exporter gevonden die volledige URL's wegschrijft; komt die er, dan valt de Diftar-URL onder deze regel.
- **Bewijs**:
  - #930 `AfvalServiceTest`: "geen enkele `AFVAL_*`-fout bevat het BSN, de postcode, het huisnummer of het
    Verblijfsobject in bericht of `toString`"; "de logregels van een geslaagde en een mislukte bevraging bevatten geen
    BSN, postcode, huisnummer of Verblijfsobject" (logcapture).
  - #931 `AfvalQueryIT`: "een Diftar-404 met het adres in `detail` geeft de browser alleen `AFVAL_ADRES_ONBEKEND` met de
    vaste tekst"; "elke `AFVAL_*`-code komt in `extensions.code`, nooit als `ONBEKENDE_FOUT`"; "`KOPPELING_FOUT` heeft
    een `correlatieId`". De `Foutcodes`-snapshot in `architecture-test` bevat de nieuwe codes.

### R9. Een fout wordt een lege lijst

- **Dreiging**: faalt de aanroep van Ledigingen of Stortingen en geeft de module dan een lege lijst, dan lijkt het of
  het huishouden niets heeft aangeboden. Voor een overzicht dat bij een heffing hoort, is dat misleidend.
- **Aanwezig**: `KoppelingClient` geeft bij elke bronfout een `KoppelingException`; ADR 0003 verbiedt
  slikken-en-leeg-teruggeven.
- **Maatregel**: beide soorten worden opgehaald; faalt er één, dan faalt het geheel. Een lege lijst komt alleen uit
  een geslaagd antwoord.
- **Bewijs**: #929 `DiftarClientTest`: "400, 401, 403 en 500 geven `KoppelingException`, nooit een lege lijst"; "een
  bekend adres zonder Ledigingen geeft een lege lijst"; #930 `AfvalServiceTest`: "faalt Stortingen, dan faalt het
  geheel, ook als Ledigingen slaagde"; #931 `AfvalQueryIT`: "één van de twee Diftar-aanroepen faalt: de hele query
  faalt".

### R10. Geheim of sleutel van de koppeling

- **Dreiging**: de private sleutel (`private_key_jwt`) of de API-key van de koppeling lekt, belandt in de gedeelde
  basis of in het bestand van een andere tenant, of het token gaat naar een andere host dan Diftar.
- **Aanwezig**:
  - Het tenantbestand bevat alleen een `GeheimVerwijzing` (de naam in de secret store) of een pad naar het
    sleutelbestand, nooit het geheim zelf. Beide moeten onder de OIN van de eigen tenant vallen; anders weigert het
    opstarten (`TenantRegels`; `TenantNaamruimteTest`: `een geheimverwijzing naar de naamruimte van een andere OIN
    weigert het opstarten`).
  - `@NietErfbaar` houdt credentials uit de gedeelde basis; `TenantKoppelingAuth.toString` toont geen geheim.
  - `ClientAssertion` maakt per tokenaanvraag een kortlevende, ondertekende assertion met een unieke `jti`.
  - `HostBinding` stuurt credentials alleen naar URL's onder de basis-URL van de koppeling (`KoppelingClientTest`:
    `een volgende pagina op een andere host wordt geweigerd zonder aanroep en zonder credentials`).
  - In productie en acceptatie is HTTPS verplicht (`TenantRegels`).
- **Maatregel**: de module gebruikt alleen deze gedeelde koppeling; geen eigen WebClient (ArchUnit
  `HttpClientRules`). De scopes zijn alleen `diftar.ledigingen.lezen` en `diftar.stortingen.lezen`. Auth `geen` staat
  alleen in het tenantbestand van de lokale ontwikkeltenant (#932). De API-key van Ecologium blijft buiten de repo en
  CI (#938).
- **Bewijs**: de bestaande tests hierboven; #929: ArchUnit `HttpClientRules` slaagt voor `nl.nlportal.afval.client`;
  #932: de review controleert dat `auth.type: geen` voor `afval` alleen in
  `docker-compose/imports/tenants/00000099000000000001.yaml` staat.

### R11. Gecompromitteerde backend

- **Dreiging**: wie de backend overneemt, heeft de sleutels van alle tenants en kan voor elk adres van elke gemeente
  het Afvalverbruik opvragen. Diftar kan dat niet onderscheiden van normaal gebruik (diftar-api ADR 0001).
- **Aanwezig**: één sleutel per tenant en koppeling in de eigen naamruimte (R10); NewWaste krijgt nooit een BSN, dus
  een buitgemaakte koppeling geeft adressen met afvalgegevens, geen persoonsidentiteit; leesscopes alleen.
- **Maatregel**: geen nieuwe maatregel in deze epic. Het restrisico is bewust geaccepteerd in diftar-api ADR 0001;
  de algemene hardening van de backend (sessies, secret store, netwerkscheiding) geldt. Kortlevende tokens met alleen
  leesscopes beperken de schade in de tijd; intrekken van de sleutel bij de autorisatieserver van de gemeente beëindigt
  de toegang.
- **Bewijs**: geen eigen test; de scopes en de sleutelscheiding zijn bewezen onder R10. De verwerkingsregister-tekst
  (#935, #936) noemt dit restrisico.

### R12. Paginering en aanroepvolume als DoS

- **Dreiging**: een bron die eindeloos `_links.next` teruggeeft, `next` naar een andere host laat wijzen, of zeer veel
  items levert, houdt de backend bezig of lekt het token (R10). Andersom kan één burger met herhaalde queries of veel
  aliassen in één GraphQL-request Diftar en de BRP belasten: elke `afvalVerbruik` kost één BRP-aanroep en tot twintig
  Diftar-aanroepen.
- **Aanwezig**: `HostBinding` op elke `next`; per tenant en koppeling een limiet op gelijktijdige aanroepen (standaard
  25), een timeout (standaard 30 seconden) en een circuit breaker (`KoppelingBewaker`). De jaarkiezer begrenst het
  bereik tot drie jaar.
- **Maatregel**: `pageSize=200`, maximaal 10 pagina's per soort; meer is een getypeerde fout die de AfvalService
  vertaalt naar `AFVAL_PERIODE_ONGELDIG`. Een belastingjaar buiten het bereik geeft een fout vóór elke aanroep (R5).
  Een limiet op het aantal velden of aliassen per GraphQL-request is niet gevonden in de backend; zie
  [Open punten](#open-punten).
- **Bewijs**: #929 `DiftarClientTest`: "meer dan 10 pagina's geeft de getypeerde limietfout"; "alle pagina's worden
  opgehaald tot `next` ontbreekt"; #930 `AfvalServiceTest`: "een overschreden paginalimiet geeft
  `AFVAL_PERIODE_ONGELDIG`"; de host-binding is bewezen door `KoppelingClientTest` (R10).

### R13. Verschil tussen de mock en de echte API

- **Dreiging**: alles is groen tegen de mock, maar de echte API gedraagt zich anders. Volgens de README van de mock
  controleert die geen token (alleen of de header `Authorization` er is) en geen scope, dwingt hij "adresvelden óf
  Verblijfsobject" niet af, en zet hij het adres in de `detail` van een 404. In modus `none` is helemaal geen token
  nodig. Een test tegen de mock bewijst dus niets over authenticatie of over de exclusiviteit van de adresvormen.
- **Aanwezig**: de mock volgt spec 1.2.0; #932 pint het image op versie en digest.
- **Maatregel**: wat de mock niet afdwingt, bewijst NL Portal zelf, met `MockWebServer` die de aanvraag controleert
  (R6, R8). De Playwright-e2e (#934) toont het gedrag van de keten, niet de beveiliging. Authenticatie en scopes worden
  pas bewezen in de handmatige smoketest tegen Ecologium (#938).
- **Bewijs**: #929 `DiftarClientTest`: "elke aanvraag heeft de header `Authorization` van de koppeling" en de tests van
  R6; #938: de smoketest legt vast dat een aanvraag zonder of met een ongeldig token 401 geeft en dat het eigen
  Woonadres gegevens geeft.

### R14. Adresmatch bij de bron

- **Dreiging**: NewWaste koppelt een aanvraag op postcode en huisnummer aan een ander Verblijfsobject dan bedoeld,
  bijvoorbeeld door huisletter of huisnummertoevoeging te negeren. Het antwoord bevat geen adres of Verblijfsobject,
  dus NL Portal kan dat niet controleren.
- **Aanwezig**: `HostBinding` codeert queryparameters, dus een huisnummertoevoeging uit de BRP kan geen extra
  parameter injecteren.
- **Maatregel**: huisletter en huisnummertoevoeging uit de BRP gaan altijd mee als ze er zijn; de postcode wordt
  genormaliseerd (hoofdletters, zonder spatie). Met de toggle aan is de match exact op Verblijfsobject. Hoe NewWaste
  matcht, is een vraag aan de leverancier (zie [Open punten](#open-punten)).
- **Bewijs**: #929 `DiftarClientTest`: "huisletter en huisnummertoevoeging gaan allebei mee"; "de postcode wordt
  genormaliseerd".

### R15. Herleidbaarheid van inzage

- **Dreiging**: achteraf is niet vast te stellen wie het Afvalverbruik van een adres heeft ingezien.
- **Aanwezig**: een fout van de bron (HTTP-fout, time-out, netwerkfout, onbruikbaar antwoord) staat met het
  `correlatieId` in de log; de limiet op gelijktijdige aanroepen, de circuit breaker en een leeg antwoord staan er niet in
  (zie [Afval (Diftar)](./afval.md)). Diftar ziet alleen de client van de gemeente.
- **Maatregel**: in v1 ziet alleen de burger zijn eigen gegevens; een verwerkingslog is daarvoor niet nodig. Voor
  inzage door een gemachtigde (#939) komt eerst de generieke verwerkingslog (#940).
- **Bewijs**: geen eigen test in deze epic; R3 bewijst dat een gemachtigde in v1 niets ziet.

### R16. Een bedrijf of bedrijfsgemachtigde ziet Afvalverbruik

- **Dreiging**: Afvalverbruik is alleen voor burgers. Een bedrijf (eHerkenning, KvK-nummer) of iemand die namens een
  bedrijf handelt, krijgt toch het Afvalverbruik van een adres te zien, bijvoorbeeld van het vestigingsadres of, via
  een fout in de afleiding, van het adres van een persoon. De module staat per tenant aan, dus de module-gate houdt
  een bedrijf niet tegen; het verbergen van pagina en menu-item in de frontend is geen beveiliging.
- **Aanwezig**: `Vertegenwoordigde` is een gesloten type (`Burger` of `Bedrijf`);
  `HaalCentraalBrpService.getPersoon` geeft `null` voor een vertegenwoordigde die geen burger is.
- **Maatregel**: de AfvalService controleert als eerste stap dat de vertegenwoordigde een `Vertegenwoordigde.Burger`
  is. Elke andere vertegenwoordigde, ook een toekomstige nieuwe soort, krijgt `AFVAL_ALLEEN_VOOR_BURGER`, ook als de
  module aan staat, zonder aanvraag naar BRP of Diftar. Dat geldt voor beide queries (`afvalVerbruik` en
  `afvalBelastingjaren`). Bij machtiging (#939) mag het later alleen namens een vertegenwoordigde burger. De frontend
  verbergt pagina en menu-item voor een bedrijf (#933), als gemak, niet als maatregel. Deze aanvulling vervangt de
  regel in #930 dat een bedrijf `AFVAL_GEEN_ADRES` krijgt.
- **Bewijs**:
  - #930 `AfvalServiceTest`: "een bedrijf krijgt `AFVAL_ALLEEN_VOOR_BURGER` en er gaat geen aanvraag naar BRP of
    Diftar"; "een bedrijf met een vestigingsnummer krijgt `AFVAL_ALLEEN_VOOR_BURGER`"; "`afvalBelastingjaren` geeft
    een bedrijf ook `AFVAL_ALLEEN_VOOR_BURGER`".
  - #931 `AfvalQueryIT`: "een met eHerkenning ingelogd bedrijf krijgt `AFVAL_ALLEEN_VOOR_BURGER` in
    `extensions.code`, met de module aan, en Diftar krijgt geen aanvraag"; de `Foutcodes`-snapshot bevat
    `AFVAL_ALLEEN_VOOR_BURGER`.

### R17. Een burger ingeschreven in een andere gemeente

- **Dreiging**: `HaalCentraalBrpService.getWoonadres` accepteert elk binnenlands Woonadres. Een inwoner van een andere
  gemeente die het portaal van deze gemeente opent, stuurt zijn postcode en huisnummer naar de Diftar van deze gemeente.
  Diftar geeft dan naar verwachting niets terug, maar het adres is zonder grondslag aan een verwerker van een andere
  gemeente verstrekt: een doelbindingskwestie (AVG), ook als er geen gegevens terugkomen (#1042, uit de securityreview
  van #616, Medium).
- **Aanwezig**: de module-gate beslist per tenant; de BRP geeft de gemeente van inschrijving
  (`gemeenteVanInschrijving.code`), maar niets vergeleek haar met de gemeente van de tenant.
- **Maatregel**:
  - Het tenantbestand heeft een optioneel veld `gemeentecode` (de viercijferige CBS-code, tussen aanhalingstekens),
    naast de `oin`. Het is geen tenantsleutel en komt nooit uit de gedeelde basis.
  - De tenantvalidatie weigert een tenant met de koppeling `afval` of het blok `modules.afval` zonder
    `gemeentecode` (fail-closed), en een gemeentecode die geen vier cijfers is.
  - De AfvalService vergelijkt `gemeenteVanInschrijving.code` uit de BRP met de gemeentecode van de tenant, voor elke
    aanvraag naar Diftar en voor beide queries. Bij een afwijking volgt `AFVAL_GEEN_ADRES`, zonder aanvraag naar
    Diftar. Ontbreekt de gemeente in het BRP-antwoord of de gemeentecode bij de tenant (een tenant die niet uit de
    loader komt), dan is het antwoord hetzelfde: geen gegevens is geen toestemming.
  - De weigering logt één WARN-regel zonder BSN, postcode, adres of gemeentecode; de foutmelding is de vaste melding
    van `AFVAL_GEEN_ADRES`.
- **Restrisico**: de BRP-aanvraag zelf (BSN naar de BRP van de eigen gemeente) vindt wel plaats voor de check; dat is de
  bron die de gemeente zelf beheert. Een verhuizing is pas zichtbaar als de BRP haar kent. Een tenant met een onjuiste
  gemeentecode in het tenantbestand weigert alle burgers (veilig, niet stil onvolledig).
- **Bewijs**:
  - #1042 `AfvalServiceTest`: "een burger ingeschreven in een andere gemeente krijgt `GEEN_ADRES` bij afvalVerbruik en
    belastingjaren, zonder Diftar aan te roepen"; "een burger zonder gemeente van inschrijving in de BRP krijgt
    `GEEN_ADRES` zonder Diftar aan te roepen"; "een tenant zonder gemeentecode krijgt `GEEN_ADRES` zonder Diftar aan
    te roepen"; "een weigering om de gemeente logt zonder BSN, postcode of gemeentecode en geeft een vaste melding".
  - #1042 `AfvalQueryIT`: "een burger ingeschreven in een andere gemeente krijgt `AFVAL_GEEN_ADRES` zonder Diftar aan te roepen".
  - #1042 `AfvalServiceTest`: "een gemeentecode met afwijkende opmaak in de BRP is geen overeenkomst, want de vergelijking is exact".
  - #1042 `AfvalGemeentecodeTenantTest`: de echte module, via de ServiceLoader, weigert een tenant met afval zonder gemeentecode.
  - #1042 `TenantGemeentecodeTest` (core) en `AfvalTenantConfiguratieTest`: de validatie weigert een tenant met afval
    zonder gemeentecode, een ongeldige gemeentecode en een gemeentecode in `base.yaml`.

## Besluit

- **Risiconiveau**: Hoog. De autorisatie "alleen het eigen Woonadres, sinds de Inschrijfdatum" ligt volledig bij NL
  Portal, en de gegevens zijn per huishouden te herleiden. Met de maatregelen hierboven blijft R11 (gecompromitteerde
  backend) als bewust geaccepteerd restrisico over.
- **Vervolgstap**:
  - Geen nieuwe ADR: de keuze voor client credentials zonder user-delegation staat in diftar-api ADR 0001, en de
    keuzes van de module zijn omkeerbaar (#396).
  - De regels hieronder gaan naar het werkpakket van #930; de tests per risico gaan naar #929, #930, #931, #932 en
    #938.
  - De pijl `nlPortal.backend -> diftar` en het restrisico van R11 komen in de documentatie van #936.

## Open punten

Deze vragen laten de besluiten open; dit threat model beslist ze niet.

1. **Herkennen van machtiging** (#930): welke signalen in `Identiteit` vertegenwoordiging aantonen
   (`Inlogmiddel.DIGID_MACHTIGEN`, `machtigingsbereikUuids`, of iets anders). De regel staat vast: bij twijfel
   weigeren.
2. **Onvolledige Inschrijfdatum** (#930): een datum met alleen een jaar, of een jaar en een maand, afronden naar de
   laatst mogelijke dag of behandelen als `AFVAL_INSCHRIJFDATUM_ONTBREEKT`.
3. **Tijdzone** (#930): in welke tijdzone "het huidige jaar" en de periodegrenzen gelden, en hoe `datumTijd` uit
   Diftar met `vanaf` en `totEnMet` wordt vergeleken (nodig voor het nafilter uit R5).
4. **Route van de `AFVAL_*`-codes naar GraphQL** (#931): `GraphQLExceptionHandler` kent geen route voor eigen codes
   van een module; een niet-gemapte fout wordt `ONBEKENDE_FOUT` en komt met stacktrace in de log (R8).
5. **Paginalimiet en circuit breaker** (#929): `KoppelingClient.paginaLimietBereikt()` geeft
   `ANTWOORD_ONBRUIKBAAR`, en dat telt als storing voor de circuit breaker. Of een overschreden limiet voor één adres
   de koppeling voor de hele tenant mag laten openklappen, is niet besloten.
6. **Volume per GraphQL-request** (R12): er is geen limiet op velden of aliassen per request gevonden. Of de module
   die nodig heeft, of dat het een generieke maatregel wordt, is niet besloten.
7. **BRP-velden en doelbinding** (#930, #935): hoe de AfvalService de Inschrijfdatum en
   `adresseerbaarObjectIdentificatie` opvraagt als ze niet in de velden van `modules.brp` van de tenant staan, en of
   de BRP-autorisatie van de gemeente dit doel dekt.
8. **Adresmatch bij NewWaste en Ecologium** (#938): matcht de bron exact op huisletter en huisnummertoevoeging, en wat
   geeft een aanvraag zonder toevoeging voor een adres dat er wel een heeft?
9. **API-key van Ecologium** (#938): rotatie, bewaarplaats en de datum waarop de koppeling overgaat op
   `oauth2-private-key-jwt`; daarnaast de waarde van `aud` bij de autorisatieserver van de gemeente.
10. **C4-model**: de pijl `nlPortal.backend -> diftar` in `site/likec4` (#936 of #937).

## Regels voor het werkpakket van de AfvalService (#930)

1. De publieke functies van de AfvalService nemen alleen `PortalAuthentication` en het belastingjaar aan; geen adres,
   BSN, Verblijfsobject of periode, ook niet als optionele parameter of interne overload. (R1, R2)
2. Er gaat geen aanvraag naar Diftar voordat de regels 3 tot en met 7 geslaagd zijn; een test controleert per weigering
   dat de client nul keer is aangeroepen. (R1)
3. Afvalverbruik is alleen voor burgers. Is de vertegenwoordigde geen `Vertegenwoordigde.Burger`, dan volgt
   `AFVAL_ALLEEN_VOOR_BURGER`, ook als de module aan staat, voor beide queries; dit is de eerste controle, vóór elke
   BRP- of Diftar-aanroep. Een burger die niet voor zichzelf handelt (elk teken van vertegenwoordiging, of
   vertegenwoordiging die niet uit te sluiten is) krijgt `AFVAL_NIET_BIJ_MACHTIGING`. (R3, R16)
4. Het adres komt uit de BRP-verblijfplaats van de ingelogde burger, via `HaalCentraalBrpService`, in hetzelfde
   request. Alleen een binnenlands Woonadres telt (toelatingslijst); een briefadres, een verblijf in het buitenland,
   een onbekende verblijfplaats, een locatie zonder adres en elk onbekend soort verblijfplaats geven
   `AFVAL_GEEN_ADRES`. (R1, R4)
   De gemeente van inschrijving uit de BRP moet gelijk zijn aan de gemeentecode van de tenant, vóór elke aanvraag naar
   Diftar; anders, of als een van beide ontbreekt, `AFVAL_GEEN_ADRES`. (R17)
5. De Inschrijfdatum is de datum aanvang adreshouding uit de BRP. Ontbreekt die, dan
   `AFVAL_INSCHRIJFDATUM_ONTBREEKT`. Een onvolledige datum wordt nooit naar beneden afgerond. (R5)
6. Het toegestane bereik is max(huidig jaar − 2, jaar van de Inschrijfdatum) tot en met het huidige jaar; daarbuiten
   `AFVAL_PERIODE_ONGELDIG`. `vanaf` = max(1 januari, Inschrijfdatum), `totEnMet` = 31 december.
   `afvalBelastingjaren` volgt hetzelfde bereik. (R5, R12)
7. De toggle `ops.afval.zoeken-op-verblijfsobject` wordt één keer per request geëvalueerd met de context van
   `FeatureContextFactory` (tenant, geen BSN). Uit, of niet te evalueren: de adresvelden. Aan: alleen
   `verblijfsobjectIdentificatie`; ontbreekt `adresseerbaarObjectIdentificatie`, dan `AFVAL_GEEN_ADRES`, zonder
   terugval. Nooit beide vormen. (R6)
8. Ledigingen en Stortingen worden allebei opgehaald; faalt er één, dan faalt het geheel. Een fout wordt nooit een
   lege lijst. (R9)
9. Na ontvangst laat de service elke Lediging en Storting met een datum buiten `vanaf`..`totEnMet` weg. (R5)
10. Een Diftar-404 wordt `AFVAL_ADRES_ONBEKEND`, zonder de `detail` van de bron. Een overschreden paginalimiet wordt
    `AFVAL_PERIODE_ONGELDIG`. Een `KoppelingException` gaat ongewijzigd door, zodat de browser `KOPPELING_FOUT` met
    `correlatieId` krijgt. (R8, R12)
11. Geen BSN, adres, postcode, huisnummer, Verblijfsobject of Inschrijfdatum in logregels, exceptieberichten of
    `toString`; log ook `KoppelingException.problem` niet. Elke `AFVAL_*`-fout heeft een vaste tekst en is een bekende
    fout voor de GraphQL-afhandeling, nooit een `ONBEKENDE_FOUT`. (R8)
12. De koppeling komt alleen uit `KoppelingRegister.current("afval")`; geen eigen WebClient. De service bewaart geen
    client, BRP-gegevens of Afvalverbruik tussen requests; een cache vraagt eerst een aanvulling op dit threat model.
    (R7, R10)
