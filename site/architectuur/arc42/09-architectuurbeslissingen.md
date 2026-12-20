# 9. Architectuurbeslissingen

Individuele beslissingen staan als Architecture Decision Records (ADR's) in
[`site/development/adr`](../../development/adr/index.md), niet in dit arc42-document — zo kan een beslissing worden toegevoegd zonder dit
hele hoofdstuk te herschrijven, en kan naar één beslissing specifiek gelinkt worden.

De eerste ADR, [`0001-record-architecture-decisions.md`](../../development/adr/0001-record-architecture-decisions.md),
legt vast *dat* en *hoe* beslissingen worden vastgelegd.

## Vastgelegde beslissingen

- [`0002-zgw-client-consolidation.md`](../../development/adr/0002-zgw-client-consolidation.md) — **in uitvoering**.
  Vervangt "kandidaat-ADR 1" hieronder: in plaats van één Gradle-module per ZGW-bron met een eigen
  HTTP-client, komt er één gedeelde, diepe `AuthenticatedZgwClient` (module `backend/zgw/zgw-client`)
  met een uniform, RFC 9457-gebaseerd foutafhandelingsbeleid. Zie de bijbehorende
  [spec](../../development/adr/0002-zgw-client-consolidation-spec.md) voor de concrete, nog te zetten
  implementatiestappen (nog niet uitgevoerd op het moment van schrijven).

- [`0004-changelog-release-proces.md`](../../development/adr/0004-changelog-release-proces.md) — **geaccepteerd (2026-12-21)**.
  `CHANGELOG.md` (Keep a Changelog + SemVer) wordt automatisch afgeleid uit Conventional Commits via
  de changelog-bot bij de promotie van een release (ADR 0019). Zie de bijbehorende
  [spec](../../development/adr/0004-changelog-release-proces-spec.md).

- [`0005-build-test-gates.md`](../../development/adr/0005-build-test-gates.md) — **geaccepteerd**. AGENTS.md,
  CONTRIBUTING.md en CI beschrijven elk een andere build/test-commando-set; dit legt vast dat het
  vier bewust verschillende tiers zijn (agent-fast-loop, lokale pre-push-gate, CI PR-gate, CI
  post-merge stage-gate) die voortaan vanuit één gedeeld document (`site/development/workflows/
  build-and-test-gates.md`, nog te schrijven) geciteerd worden in plaats van elk hun eigen kopie te
  onderhouden.

- [`0006-unified-docs-site.md`](../../development/adr/0006-unified-docs-site.md) — **geaccepteerd**. `docs/` en
  `documentation/` (de oude GitBook-export) worden één VitePress-site volgens het
  [Diataxis](https://diataxis.fr/)-framework, met secties Architectuur (arc42-leidend),
  Gebruik & inrichting, Hosting & configuratie, Development (incl. productmanagement-proces) en Compliance (in de hoofdnavigatie, ADR 0029). Root-conventiebestanden
  (AGENTS.md, CONTRIBUTING.md, ...) verhuizen niet mee.

- [`0011-mutation-testing-backend-core.md`](../../development/adr/0011-mutation-testing-backend-core.md) — **geaccepteerd**.
  Mutation testing met pitest op `backend/core`: ratchet op de gemeten baseline voor het totaal,
  80% voor nieuwe en gewijzigde klassen, in CI op PR's (gewijzigde klassen) en nachtelijk.

- [`0012-breaking-changes-tot-eerste-productie-release.md`](../../development/adr/0012-breaking-changes-tot-eerste-productie-release.md) — **vervangen door ADR 0036**.
  Tot en met de release van 1.0.0 mochten breaking changes zonder deprecation-periode; de 0.x-versies zijn historie.
  De versie is teruggezet van 4.1.0 (upstream) naar 0.1.0.

- [`0036-compatibiliteitsbelofte-vanaf-1-0.md`](../../development/adr/0036-compatibiliteitsbelofte-vanaf-1-0.md) — **geaccepteerd (2026-12-21)**.
  Vanaf 1.0.0 zuivere SemVer met een deprecation-periode van minimaal één minor-release voor de Helm-values en de
  REST-API; securityscans dagelijks; 1.0.0 is een bewuste handmatige versie-invoer.
- [`0037-assume-breach-binnen-een-cel.md`](../../development/adr/0037-assume-breach-binnen-een-cel.md) — **geaccepteerd (2026-12-21)**.
  De celgrens is de scheiding tussen tenants; geen sessiesleutel of Redis-ACL per tenant; vult ADR 0021 aan.

- [`0013-stateless-backend-zonder-database.md`](../../development/adr/0013-stateless-backend-zonder-database.md) — **geaccepteerd**.
  De backend heeft geen eigen database meer (geen JPA, Liquibase of Postgres); module `data` is
  verwijderd. State blijft in de bronsystemen.

- [`0014-feature-flags-via-openfeature.md`](../../development/adr/0014-feature-flags-via-openfeature.md) — **geaccepteerd**.
  Feature flags via OpenFeature met een flagd-bestand als standaardprovider; de productie-provider is
  nog niet gekozen (#147).

- [`0015-copyright-headers-pink-edition.md`](../../development/adr/0015-copyright-headers-pink-edition.md) — **geaccepteerd**.
  Bestanden uit NL Portal houden de Ritense-header (jaartal bevroren); nieuwe bestanden krijgen
  `Copyright <jaar> PinkRoccade Local Government B.V.`, alles onder EUPL 1.2.

- [`0016-stateless-configuratie-en-thema-via-bestanden.md`](../../development/adr/0016-stateless-configuratie-en-thema-via-bestanden.md) — **geaccepteerd** (2026-11-21; punt 2 vervangen door ADR 0021, punt 6 aangepast; punt 3 voor de stijl aangepast op 2026-12-08).
  Configuratie en thema per omgeving uit config-files, zonder configuration panel; rolling restart in
  plaats van hot reload; validatie (incl. contrast) in CI en bij opstart.

- [`0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md`](../../development/adr/0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md) — **geaccepteerd**.
  Aanvulling op ADR 0014: toggle-typen en foutgedrag, naamgeving, eigenaar en vervaldatum, en een
  evaluatiecontext zonder persoonsgegevens en zonder gebruikers-id (nooit BSN of naam).

- [`0021-gedeelde-multi-tenant-runtime-met-cellen.md`](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) — **geaccepteerd** (2026-11-21, met aanvullingen; nog niet gebouwd).
  Eén gedeelde multi-tenant runtime met logische tenantscheiding, ingedeeld in cellen (canarycel en
  hoofdcel); tenant uit het hostdomein, issuer als binding, realm per tenant, tenantbestand/flag/secret store,
  core-seam met architectuurchecks. Wijzigt ADR 0016 punt 2 en 6.

- [`0022-backend-for-frontend-als-authenticatiepatroon.md`](../../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md) — **geaccepteerd** (2026-11-21, nog niet gebouwd).
  De backend is per tenant de vertrouwelijke OIDC-client `nl-portal-backend` (BFF, RFC 10017); tokens blijven op
  de server, de browser heeft een sessiecookie; token exchange en `nl-portal-m2m` vervallen; `private_key_jwt`.

- [`0023-architectuurprincipes-en-toetsing.md`](../../development/adr/0023-architectuurprincipes-en-toetsing.md) — **geaccepteerd** (2026-12-20; #531, #1320).
  Principeregister in TOGAF-vorm met per principe een bron en een toetsing, afgedwongen door
  `compliance:check`; een bron telt ook als gedekt via een getoetst principe.

- [`0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md`](../../development/adr/0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md) — **geaccepteerd** (2026-11-25, nog niet gebouwd; #485).
  Eigen inlogpagina `/inloggen`; Keycloak altijd ID-broker met een realm per gemeente en vaste IdP-aliassen; een uitgeschakeld
  inlogmiddel is geweigerd in realm, backend (session-note `identity_provider`) en baseline, de frontend is alleen UX.

- [`0025-helm-chart-in-app-repo-als-generieke-child-chart.md`](../../development/adr/0025-helm-chart-in-app-repo-als-generieke-child-chart.md) — **geaccepteerd** (2026-11-25; epic #191).
  Chart in de app-repo, OCI op ghcr met cosign; geen secrets in de chart (één `existingSecret` per component, gevuld via ESO); contract met de base-chart; eigen SemVer.

- [`0026-least-functionality-in-een-gedeelde-runtime.md`](../../development/adr/0026-least-functionality-in-een-gedeelde-runtime.md) — **geaccepteerd** (2026-12-20; #532, #1320).
  Least functionality in één image in vier lagen (product, tenant, koppelingen en secrets, dependencies); één centrale
  gate, deny by default; introspectie uit in productie; removability fitness function; eisen aan #521.

## Overige kandidaten

Nog niet als ADR vastgelegd:

1. **Keuze van test-dubbel-strategie voor de resterende ZGW-clients** (`openklant`, `taak`,
   `berichten`, `verificatie`, `besluiten`, `openproduct` — buiten de scope van ADR 0002):
   `MockWebServer` is het precedent dat ADR 0002 volgt voor de vier modules die het wél meeneemt;
   relevant zodra die overige modules aan de beurt zijn.

- [`0017-vluchtige-state-toegestaan.md`](../../development/adr/0017-vluchtige-state-toegestaan.md) — **geaccepteerd**.
  Verfijnt ADR 0013: geen *persistente* state; vluchtige state (sessies, cache) mag. Redis als
  sessieopslag is verplicht bij een BFF, als cache optioneel.
- [`0018-performancetesten-met-k6-en-otel-agent-in-overlay.md`](../../development/adr/0018-performancetesten-met-k6-en-otel-agent-in-overlay.md) — **geaccepteerd (2026-12-21)**.
  k6 als loadtool op de volledige compose-stack; tracing via een OTel-agent alleen in de perf-overlay,
  Micrometer in de app uitgesteld.
- [`0019-trunk-based-continuous-delivery.md`](../../development/adr/0019-trunk-based-continuous-delivery.md) — **geaccepteerd** (2026-11-25, epic #604).
  `main` als enige lijn, één build per commit, promotie van dezelfde digest naar `x.y.z` en `latest`;
  vervangt `rc/*` en `release/<major>.x`.
