# 26. Least functionality in een gedeelde runtime

## Status

Geaccepteerd op 2026-12-20 (#1320; voorgesteld in #532, onderdeel van epic [#530](https://github.com/pinkroccade/nl-portal/issues/530)).
De beoordeling woog het CISO-perspectief mee. De centrale modulegate (T22, #521) is gebouwd; de removability fitness
function en de VEX-triage zijn dat nog niet (zie "Gevolgen"). Werkt principe
P-07 en P-08 uit het [principeregister](../../architectuur/principes.md) uit
([ADR 0023](./0023-architectuurprincipes-en-toetsing.md)). De aanvullingen bij
ADR 0014 en 0020 volgen uit dit ticket. Vult
[ADR 0014](./0014-feature-flags-via-openfeature.md) en
[ADR 0020](./0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md) aan. De eisen voor de centrale
modulegate (T22, [#521](https://github.com/pinkroccade/nl-portal/issues/521), gesloten) staan onder "Eisen aan #521". De routeindeling en het gedrag bij onbekende paden
(#1315, epic [#1311](https://github.com/pinkroccade/nl-portal/issues/1311)) staan onder besluit 8.

## Context

Least functionality (NIST SP 800-53 CM-7, BIO2 configuratiebeheer en hardening, ASVS 5.0) zegt: een systeem
biedt alleen de functies die nodig zijn. NL Portal draait als één codebase en één image voor alle klanten
([ADR 0019](./0019-trunk-based-continuous-delivery.md), [ADR 0021](./0021-gedeelde-multi-tenant-runtime-met-cellen.md)).
Code weglaten per klant kan dus niet. De huidige modulegate (`ModuleGate`, #157) laat de beans, de HTTP-clients
en het GraphQL-schema van een uitgeschakelde module altijd bestaan, en elke resolver moet zelf `require`
aanroepen. Een vergeten aanroep is een open endpoint. Wie alleen de code ziet, vraagt zich af waarom
uitgeschakelde modules toch aanwezig zijn en waarom de gate centraal moet.

## Beslissing

Uitgangspunt: **onbereikbaar voor wie geen recht heeft, inert waar het niet nodig is.** Dat werkt in vier lagen.

1. **Product.** Een module die Pink aan geen klant aanbiedt, verdwijnt uit de codebase (voorbeeld: de
   case-module, [ADR 0010](./0010-verwijderen-case-module.md)). Wat in de codebase staat, wordt onderhouden en
   gescand.
2. **Tenant.** Een module die voor een tenant uit staat, antwoordt niet. De beslissing loopt via de
   permission-flag `permission.<module>.enabled` (ADR 0020, aanvulling bij ADR 0021) en is fail-closed: een
   ontbrekende flag of een storing weigert.
3. **Koppelingen en secrets.** Voor een module waar een tenant geen recht op heeft, bestaan geen client en geen
   secret in de configuratie van die tenant (dataminimalisatie, AVG art. 25). Een flag die aan staat zonder
   koppelingsconfiguratie betekent uit, met een CI-waarschuwing (ADR 0021); configuratie zonder flag is
   toegestaan (dark uitrollen). Dit is een andere laag dan "geïnstalleerd" in ADR 0021 (de module is in de runtime
   aanwezig zodra minstens één tenant hem gebruikt): installatie is de unie over tenants en maakt niets bereikbaar,
   de gate en de afwezigheid van secrets bepalen dat per tenant.
4. **Dependencies.** Elke module heeft een kleine dependency-voetafdruk en de kern trekt geen
   moduledependencies binnen. Een bevinding in een library die alleen onbereikbare code gebruikt, wordt met VEX
   getrieerd en niet stilzwijgend genegeerd.

Daarbij:

5. **Eén centrale gate die standaard weigert (deny by default).** Eén centrale gate (GraphQL-instrumentation
   of WebFilter; de keuze voor de vorm is aan T22, ticket #521) vervangt de `require`-aanroep per resolver.
   Een module-endpoint dat niet bij de gate is geregistreerd, is niet bereikbaar. Een ArchUnit-regel dwingt af
   dat elk module-endpoint (GraphQL-controller, REST-resource) bij de gate hoort.
6. **GraphQL-introspectie staat uit in productie.** Zo is het schema van uitgeschakelde modules niet te
   ontdekken. Dat is al zo in `:app`; de dev-omgeving (`:app` met `backend/app/.env.properties`, voorheen `:app-dev`) zet introspectie aan omdat de frontend-codegen het volledige
   schema nodig heeft. Een test die dit voor `:app` borgt, bestaat (`ModuleGateEindpuntenIT`).
7. **Removability fitness function.** Een module kan uit de Gradle-build zonder dat de kern of een andere module
   breekt. Dit is een codetest en geen productvariant: er is geen tweede image. De test draait periodiek en
   niet bij elke PR, omdat hij per module een build kost.
8. **Elke route is publiek, sessie of beheer.** Publiek is wat de securityketen zonder sessie doorlaat
   (`/api/public/**`, `/graphql`, `/graphiql`, de health-probes); sessie is al het overige onder `/api/**`;
   beheer staat op de managementpoort en nooit op de applicatiepoort. `RestEndpointAuthorizationIT` ontdekt de
   routes uit de context en faalt bij een route zonder indeling of bij een beheerroute op de applicatiepoort. Een
   onbekend pad zonder sessie geeft op de applicatiepoort hetzelfde antwoord als een bestaand beschermd pad (401, zelfde
   body en headers), dus het antwoord verraadt niet of het pad bestaat. Dat volgt uit `anyExchange().authenticated()`
   als laatste regel van de keten; een aparte 404 vóór authenticatie is daarom niet nodig en zou het 401-gedrag voor
   de SPA bij beschermde paden juist verstoren. Onder het publieke deel (`/api/public/**`) is een onbekend pad
   een 404; dat is bedoeld.

## Overwogen alternatieven

- **Per-klant-images** (modules per klant uit de build): maximaal least functionality, maar dan zijn er
  N images om te bouwen, te scannen, te signeren en te testen. Dat botst met één build per commit (ADR 0019) en met
  de gedeelde runtime (ADR 0021). Afgewezen.
- **Celniveau** (een module die geen tenant in de cel gebruikt, is inert): in de hoofdcel is de vereniging van
  alle tenants vrijwel altijd alles, dus de winst is klein. Het levert wel een extra configuratievariant op die
  getest moet worden. Afgewezen.
- **Status quo** (gate per resolver, beans altijd aanwezig): een vergeten `require` is een open endpoint en het
  schema lekt wat er bestaat. Afgewezen voor een gedeelde runtime met meerdere tenants.

## Eisen aan #521

T22 moet halen, en is pas klaar als de volgende punten controleerbaar zijn:

- [x] Eén centrale gate beslist per request en per tenant op `permission.<module>.enabled`; geen `require`-aanroep per resolver meer.
- [x] Deny by default: een module-endpoint zonder registratie bij de gate weigert (test op de applicatiegrens: `ModuleGateHttpTest`).
- [x] ArchUnit-regel: elke GraphQL-controller en REST-resource van een module is bij de gate geregistreerd.
- [x] De tenant komt uit de `TenantContext`; de gate beslist per tenant (getest met twee tenants in de testconfiguratie).
- [x] Afhankelijkheden tussen modules (`ModuleFlag.requires`) blijven gelden; een uitgeschakelde afhankelijkheid sluit de module fail-closed.
- [x] Een module is alleen aan wanneer flag én koppelingsconfiguratie van de tenant aanwezig zijn (ADR 0021, beide); flag zonder configuratie wordt gesignaleerd.
- [x] Een test borgt dat GraphQL-introspectie in `:app` uit staat (`ModuleGateEindpuntenIT`).
- [x] Het [module-gate-patroon](../workflows/module-gate-patroon.md) en de flag-referentie zijn bijgewerkt.

## Gevolgen

- Het module-gate-patroon uit #157 (gate per resolver) was een tussenstap en is door T22 vervangen door de
  centrale gate (`ModuleGateInstrumentation`, `ModuleGateWebFilter`, `@ModuleEndpoint`).
- ADR 0014 en 0020 hebben een aanvulling gekregen: de moduleflag is een permission-flag en de gate is centraal.
- De removability fitness function en de VEX-triage zijn nieuwe controles. Ze bewaken P-07 en P-08, en horen
  bij de bestaande CI; ze zijn nog niet gebouwd en krijgen een eigen ticket. Zolang ze ontbreken, is de
  toetsing van P-07 een reviewpunt (zie het principeregister).
- Wijzigt een beoordeling later P-07 of P-08, dan volgt deze ADR.
