# Module aan- of uitzetten met een module-flag

Zo schakel je een backendmodule per tenant aan of uit met een permission-flag. Eén centrale gate beslist; een resolver of
resource roept de gate zelf niet aan. Het ontwerp staat in
[ADR 0026](../adr/0026-least-functionality-in-een-gedeelde-runtime.md) (least functionality), de keuze voor flags in
[ADR 0014](../adr/0014-feature-flags-via-openfeature.md) en de regels voor sleutels en context in
[ADR 0020](../adr/0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md). Berichten (`:zgw:berichten`) is de eerste
module op de centrale gate en het voorbeeld voor de andere.

Alle backendmodules staan op de gate. Een controller zonder `@ModuleEndpoint` is niet bereikbaar en laat de build falen
(`ModuleGateRegels`). De oude module-properties `nl-portal.config.<module>.enabled` bestaan niet meer: de beans van elke module zijn er altijd en de gate beslist per tenant en per request. Staat er nog een oude schakelaar gezet, dan weigert het opstarten met een verwijzing naar de permission-flag (`VervallenSchakelaars`).

## Wat de gate doet

Een module is **bruikbaar voor een tenant** als twee dingen kloppen, en allebei voor de module zelf en voor elke module die hij
vereist:

1. **Configuratie.** Het tenantbestand van de tenant bevat de koppelingen (`koppelingen.<naam>`) en de modulegegevens
   (`modules.<naam>`) die de module nodig heeft. Dit ligt bij het opstarten vast.
2. **Flag.** De permission-flag `permission.<module>.enabled` staat voor die tenant aan. Dit wordt per request beoordeeld.

Flag zonder configuratie betekent uit; configuratie zonder flag is toegestaan (dark uitrollen). Een ontbrekende flag, een flag die
niet te evalueren is en een request zonder tenant weigeren (fail-closed). Een flagwijziging vóór de eerstvolgende restart kan dus
nooit een andere tenant bereikbaar maken en nooit een module zonder configuratie aanzetten: de tenant komt uit de `TenantContext`
en de configuratie uit het tenantregister dat bij het opstarten is gebouwd.

De gate is eenmalig geregistreerd op de rand van de applicatie:

- **GraphQL**: `ModuleGateInstrumentation` (module `:graphql`) laat elk root-veld (query, mutatie, subscription) eerst door de gate
  lopen, vóór de data fetcher draait. Een module die niet bruikbaar is geeft de fout `Module '<module>' is niet beschikbaar` met
  `extensions.code = MODULE_NOT_AVAILABLE`. Een root-veld waar geen geregistreerde controller bij hoort geeft `ENDPOINT_NIET_GEREGISTREERD`.
- **REST**: `ModuleGateWebFilter` (module `core`) zoekt de controller die het request afhandelt en vraagt de gate. Een module die
  niet bruikbaar is geeft HTTP 503 met een `ProblemDetail`-antwoord; een niet-geregistreerde resource geeft 404. Het filter draait ná
  de security-keten en de tenantresolutie, dus een anoniem request op een beveiligd pad krijgt eerst 401.

Het GraphQL-schema verandert niet per tenant: de velden blijven bestaan, ook voor een tenant die de module niet heeft. Introspectie
staat in `:app` uit (`spring.graphql.schema.introspection.enabled=false`), zodat het schema van een uitgeschakelde module niet te
ontdekken is. In de dev-omgeving (`backend/app/.env.properties`) staat introspectie aan voor de codegen van de frontend.

## Deny by default: `@ModuleEndpoint`

Elke GraphQL-controller en elke REST-resource draagt `@ModuleEndpoint`. Zonder de annotatie is het endpoint niet bereikbaar
(404 voor REST, `ENDPOINT_NIET_GEREGISTREERD` voor GraphQL) en faalt de ArchUnit-regel.

```kotlin
@ModuleEndpoint("berichten")              // de module met een ModuleFlag-bean
@Controller
class BerichtenQuery(private val berichtenService: BerichtenService) { ... }

@ModuleEndpoint(ModuleEndpoint.KERN)      // hoort bij de kern: voor elke tenant bereikbaar
@RestController
class FrontendConfigurationResource(...) { ... }

@ModuleEndpoint("besluiten")             // een module met een ModuleFlag-bean
@Controller
class BesluitenQuery(...) { ... }
```

Een `@ModuleEndpoint` met een modulenaam zonder `ModuleFlag`-bean laat het opstarten falen.

Een veld dat een onderdeel is van een gegate bovenliggend object (zoals `Bericht.documenten`) hoeft niets te doen: de gate beslist op
het root-veld.

### Een module zonder root-velden: `@ModuleVeld`

Een module die alleen via het veld van een andere module bereikbaar is (besluiten via `Zaak.besluiten`) heeft geen root-veld waar de gate
op kan beslissen. Zet `@ModuleVeld("<module>")` naast de `@SchemaMapping` van dat veld: de gate toetst dan ook de module van het veld. Zonder de flag
geeft alleen dat veld `MODULE_NOT_AVAILABLE`; de rest van het bovenliggende object blijft beschikbaar (let op: is het veld non-null, dan vervalt het
bovenliggende object zoals GraphQL voorschrijft).

```kotlin
@ModuleVeld("besluiten")
@SchemaMapping(typeName = "Zaak", field = "besluiten")
suspend fun besluiten(zaak: Zaak): List<Besluit> = ...
```

### Elke module heeft tenantconfiguratie

Alle modules met een externe bron (besluiten, openklant en openproduct als laatste) lezen hun bronnen uit het tenantbestand: een
`ModuleFlag` noemt de `koppelingen` en de `moduleConfiguratie` die de tenant nodig heeft, en bruikbaar is de flag plus de vereiste
modules plus die koppelingen en configuratie. De startweigering `NietGemigreerdeModule` en de uitzonderingenlijst
`HttpClientRules.NOT_YET_MIGRATED` bestaan niet meer (epic #644): een nieuwe module zonder tenantconfiguratie en `KoppelingClient`
haalt de architectuurchecks niet. Een optionele koppeling (zoals `openproduct-dmn`) staat niet in `koppelingen`: de module gebruikt hem alleen
waar hij hem nodig heeft en faalt zonder de koppeling met een duidelijke fout op dat pad.

## De module-flag

Een `ModuleFlag` is de permission-flag `permission.<module>.enabled` en weet wat de module van de tenant nodig heeft. De module maakt
hem bekend als bean, zodat de gate, de frontend-lijst en de modulematrix hem kennen:

```kotlin
val DOCUMENTENAPIS_MODULE = ModuleFlag("documentenapis", moduleConfiguratie = DocumentenApiTenantConfiguratie.NAAM)

val BERICHTEN_MODULE =
    ModuleFlag(
        "berichten",
        requires = listOf(DOCUMENTENAPIS_MODULE),
        koppelingen = setOf(ObjectsApiClient.MODULE),
        moduleConfiguratie = BerichtenTenantConfiguratie.NAAM,
    )

@Bean
fun berichtenModuleFlag(): ModuleFlag = BERICHTEN_MODULE
```

`ops.*`-flags blijven bestaan voor noodremmen en bedrijfsvoering; een module aan- of uitzetten per tenant is een permissie
([ADR 0020](../adr/0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md)).

## Afhankelijkheden tussen modules

Een module-flag declareert de flags die hij vereist, in de code bij de flag zelf (`requires`). De gate kijkt naar de eigen flag en
configuratie en naar die van alle vereiste modules, ook de indirecte. Staat een vereiste flag uit of ontbreekt hij, of mist de tenant
de configuratie van een vereiste module, dan is de module fail-closed niet beschikbaar, ook als zijn eigen flag aan staat. Cycli
kunnen niet voorkomen: een `ModuleFlag` bevat zijn vereisten als waarde. `ModuleGate.dependencies()` geeft de graaf als lijst per
geregistreerde module; de tabel staat in de [feature flags-referentie](../../hosting-en-configuratie/feature-flags.md).

## Frontend en beheer

- De `modules`-lijst van `GET /api/public/frontend` is per tenant en toont alleen de bruikbare modules van een module op de gate.
- Het beheerendpoint `/actuator/modulestatus` (beheerpoort) toont per module de status van de bronnen en, voor een module op de gate,
  de **modulematrix** over alle tenants: per tenant `geconfigureerd`, `flag` en `bruikbaar`.

## Wat startup-gebonden blijft

De gate werkt per request. Dit blijft bij het opstarten vastliggen en valt buiten de gate: de HTTP-clients, de security filter chain,
het GraphQL-schema, de property-binding en de configuratie in het tenantbestand. De beans van alle modules worden altijd geregistreerd, ook voor een runtime waarin geen enkele tenant de module gebruikt; of een module voor een tenant werkt, beslist alleen de gate. De virusscan (`nl-portal.config.virusscan.clamav.enabled`) is bedrading die bij het opstarten vastligt en blijft een opstartinstelling.

## Testen

Test op de applicatiegrens: start de applicatie met een flagbestand en doe een echt GraphQL- of REST-request. `BerichtenQueryIT` en
`BerichtDocumentResourceIT` doen dat voor aan, uit en een uitgeschakelde afhankelijkheid. Let op: OpenFeature is een globale singleton
in de JVM. Laat alle testcontexts van een module daarom hetzelfde flagbestand gebruiken (`ModuleFlagBestand` uit de testFixtures van core, per module in een eigen `<Module>FlagFile`; openklant en openproduct zetten het via de meta-annotatie `Met<Module>Vlaggen` in elke IT, en een module zonder eigen koppelingen haalt zijn testtenant uit `EenTenantTestConfiguratie` van core) in plaats van elk een
eigen bestand. Een test met twee tenants zet de flag voor één OIN aan (zie `ModuleGateTest`).

## Een module overzetten

1. Declareer de `ModuleFlag` met `koppelingen` en `moduleConfiguratie` en registreer hem als bean.
2. Zet `@ModuleEndpoint("<module>")` op elke controller van de module en verwijder de `ModuleGate`-parameter
   en elke `require`-aanroep.
3. Voeg `permission.<module>.enabled` toe aan `default.flagd.json` (uit) en aan de flagbestanden van compose en de tenants (aan).
4. Declareer de vereiste modules met `requires`, schrijf de tests voor aan, uit, een uitgeschakelde afhankelijkheid en een tweede tenant,
   en neem de flag en de afhankelijkheid op in de [feature flags-referentie](../../hosting-en-configuratie/feature-flags.md).
5. Zet geen `@ConditionalOnProperty` op de autoconfiguratie: de beans van de module zijn er altijd.
