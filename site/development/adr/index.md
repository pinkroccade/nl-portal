# Architecture Decision Records

Elke map hier is één architectuurbeslissing (ADR), genummerd oplopend, nooit hernummerd of
verwijderd — een verworpen beslissing krijgt status `Afgewezen`/`Vervangen`, niet een verwijderd
bestand. Gebruik `0001-record-architecture-decisions.md` als sjabloon voor een nieuwe ADR.

## Wanneer een ADR schrijven

- Een structurele keuze die **moeilijk terug te draaien** is (bijv. "één Gradle-module per
  ZGW-bron", "GraphQL als extern contract van de backend").
- Een keuze die **tegen een eerder voorstel ingaat** uit een architectuurreview — zie de
  `improve-codebase-architecture`-skill: als een gebruiker een verdiepingskandidaat afwijst om een
  onderbouwde reden, hoort die reden hier, zodat een latere review niet hetzelfde kandidaat opnieuw
  voorstelt.
- Een keuze waar een nieuwe bijdrager **anders aan zou twijfelen** bij het lezen van de code.

Geen ADR nodig voor: een bugfix, een naamgevingskeuze binnen één module, iets dat al in
[`site/architectuur/arc42`](../../architectuur/arc42/index.md) hoofdstuk 4 (oplossingsstrategie) staat beschreven zonder dat er een
alternatief serieus is overwogen.

## Voorgesteld

- [ADR 0039: locatie van het referentie-endpoint](./0039-locatie-referentie-endpoint.md): `referentie.json` als onveranderlijk statisch artefact per release in plaats van een route op de beheerpoort; wacht op beoordeling door de architect (#1363).
- [ADR 0039: locatie van het referentie-endpoint](./0039-locatie-referentie-endpoint.md): `referentie.json` als onveranderlijk statisch artefact per release in plaats van een route op de beheerpoort; wacht op beoordeling door de architect (#1363).
- [ADR 0037: assume breach binnen een cel](./0037-assume-breach-binnen-een-cel.md): de celgrens is de scheiding tussen tenants; geen sessiesleutel of Redis-ACL per tenant, eigen cel bij hogere eisen; vult ADR 0021 aan; wacht op beoordeling door de architect.
- [ADR 0027: merge queue beschermt `main` tegen kruisende PR's](./0027-merge-queue-beschermt-main-tegen-kruisende-prs.md):
  merge queue op `main`, `ci.yml` voorbereid op `merge_group`, proef vóór het aanzetten; wacht op de beheerders (#764).
- [ADR 0032: assume breach als aanvulling op ASVS](./0032-assume-breach-als-aanvulling-op-asvs.md):
  principe P-18, vijf aangenomen inbreuken, drie vragen per ontwerp (beperken, ontdekken, herstellen), geldt bij nieuw werk en refactoring; wacht op beoordeling door de architect (#1239).
- [ADR 0033: foutcontract voor browsernavigaties van de BFF](./0033-foutcontract-voor-browsernavigaties-van-de-bff.md):
  echte status met JSON voor API-clients en een HTML-pagina met meta refresh naar het inlogscherm voor browsers, een referentienummer uit het securityevent, `TE_VEEL_VERZOEKEN` als vijfde uitkomst en een `type`-URN per fout; wacht op beoordeling door de architect (#1246).
- [ADR 0028: gedeelde datalaag en fouttaxonomie voor de frontend](./0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md):
  `useModuleQuery`, één lijstcomponent, een Apollo `errorLink` met vier uitkomsten en een zichtbaar referentienummer; `degraded` als
  toestand vooraf; gebouwd in #712.


## Recent geaccepteerd

- [ADR 0038: configuratiereferentie uit KDoc met KSP](./0038-configuratiereferentie-uit-kdoc-met-ksp.md): KDoc via KSP (geen annotatie), alleen `heeftStandaard` in plaats van standaardwaarden, een vlakke `referentie.json` per pad; open punt: standaardwaarden uit runtime (#1354).
- [ADR 0036: compatibiliteitsbelofte vanaf 1.0.0](./0036-compatibiliteitsbelofte-vanaf-1-0.md):
  zuivere SemVer, één minor deprecation-periode, verplichte upgrade-notes en dagelijkse securityscans; vervangt ADR 0012; geaccepteerd op 2026-12-21.
- [ADR 0023: architectuurprincipes en toetsing](./0023-architectuurprincipes-en-toetsing.md): principeregister
  in TOGAF-vorm, elk principe met een bron en een toetsing; geaccepteerd op 2026-12-20 (epic #530).
- [ADR 0026: least functionality in een gedeelde runtime](./0026-least-functionality-in-een-gedeelde-runtime.md):
  vier lagen, één centrale gate (deny by default), introspectie uit, removability fitness function en de
  eisen aan #521; geaccepteerd op 2026-12-20 (epic #530).
- [ADR 0034: upstream Keycloak zonder eigen image](./0034-upstream-keycloak-zonder-eigen-image.md): vaste upstream-versie,
  ingebouwde mapper, de BFF beëindigt de Keycloak-sessie vóór elke login; geaccepteerd op 2026-12-20 (epic #1280).

- [ADR 0035: claimcontract tussen Keycloak en de BFF](./0035-claimcontract-tussen-keycloak-en-de-bff.md):
  `inlogmiddel` en een genormaliseerde `acr` in het ID-token, `nin` en `nin_type` in de userinfo, verplichte claims per inlogmiddel en één generieke
  normalisatie van `nin` in de BFF; vult ADR 0034 aan; geaccepteerd op 2026-12-18 (epic #1280, #1294).
- [ADR 0030: koppelingen, één implementatie per gedrag](./0030-koppelingen-een-implementatie-per-gedrag.md):
  één pager in core met een uitkomsttype `Volledig`/`Afgekapt`, modulestatus in core, een bron-401 is nooit een sessiefout, twee lagen
  foutcode (inwoner en beheerder); geaccepteerd op 2026-12-14 (epic #1136).
- [ADR 0031: REST-fouten als `application/problem+json`](./0031-rest-fouten-als-problem-json.md):
  een REST-fout is RFC 9457 met `code` en `correlatieId` als extensies, één helper in core; frontend ongewijzigd; geaccepteerd op 2026-12-14 (#1151).
- [ADR 0029: Compliance in de hoofdnavigatie](./0029-compliance-in-hoofdnavigatie.md): vervangt het navigatiedeel van ADR 0006; Compliance is een vijfde sectie in plaats van een footer-link (2026-12-08).
- [ADR 0025: Helm-chart in de app-repo als generieke child-chart](./0025-helm-chart-in-app-repo-als-generieke-child-chart.md):
  chart in de app-repo, OCI op ghcr met cosign, secret-contract met `existingSecret`, contract met de base-chart en eigen SemVer (2026-11-25, epic #191).
- [ADR 0019: trunk-based continuous delivery](./0019-trunk-based-continuous-delivery.md):
  `main` als enige lijn, één build per commit, promotie op digest; vervangt de rc-stap uit
  [ADR 0004](./0004-changelog-release-proces.md) (2026-11-25, epic #604).
- [ADR 0024: eigen inlogpagina en afdwinging van inlogmiddelen](./0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md):
  eigen pagina `/inloggen`, Keycloak als ID-broker met een realm per gemeente, en afdwinging in lagen (2026-11-25, epic #485).

## Eerder geaccepteerd (2026-11-21)

- [ADR 0022: backend-for-frontend als authenticatiepatroon](./0022-backend-for-frontend-als-authenticatiepatroon.md):
  de backend is per tenant de vertrouwelijke OIDC-client; tokens blijven op de server.
- [ADR 0021: gedeelde multi-tenant runtime met cellen](./0021-gedeelde-multi-tenant-runtime-met-cellen.md):
  gedeelde runtime met logische tenantscheiding, ingedeeld in cellen; met aanvullingen bij acceptatie.
- [ADR 0016: stateless configuratie en thema via bestanden](./0016-stateless-configuratie-en-thema-via-bestanden.md):
  geaccepteerd; punt 2 vervangen door ADR 0021, punt 6 aangepast.
- ADR 0020 en ADR 0002 hebben een aanvulling gekregen (moduleflag als permission-flag; de diepe client in
  `core.koppeling` via het tenantregister).

Het besluitenlog van de grilling-sessie staat in
[`fase0-besluiten-multitenancy-bff.md`](../research/fase0-besluiten-multitenancy-bff.md).

## Status

Nog geen beslissingen vastgelegd op het moment van schrijven (2026-10-20) — dit is de eerste keer
dat dit project een ADR-log heeft. Zie [`site/architectuur/arc42/09-architectuurbeslissingen.md`](../../architectuur/arc42/09-architectuurbeslissingen.md).
