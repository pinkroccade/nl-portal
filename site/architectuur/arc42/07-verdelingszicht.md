# 7. Verdelingszicht (deployment view)

## 7.1 Lokale ontwikkeling

`docker-compose/` start de portal op dezelfde manier als bij livegang: elke service een eigen hostname op
een benoemd netwerk (`mijngemeente`) en eigen poorten op `127.0.0.1`.

| Opzet | Wat draait er |
|---|---|
| `compose.yaml` | Frontend (nginx), backend, Keycloak met `keycloak-config-cli` (een realm per tenant, uit één template), Redis voor de sessies (ACL, geen persistentie) en de module Haal Centraal BRP Personen. Frontend en backend worden uit de checkout gebouwd; de gepubliceerde images bevatten de BFF nog niet |
| Profielen | `brp-mock`, `bewoning`, `openzaak`, `objecten`, `openklant`, `openproduct`, `clamav`: elk los op te starten |
| `compose.demo.yaml` | Plus Open Zaak, Open Object en Open Notificaties met demo-fixtures en de ZGW-modules aan |
| `compose.dev.yaml` | Backend en frontend gebouwd uit de sources, met debugger |

De browser krijgt geen tokens: alleen het sessiecookie van de backend (8.1). De browser wordt wel naar Keycloak
(`localhost:8082`) gestuurd om in te loggen; de backend bereikt Keycloak via het netwerk (`authenticatie.interneBasisUrl` in het
tenantbestand) en controleert de issuer. Twee fictieve tenants draaien naast elkaar op dezelfde stack: **De Bosrand**
(`debosrand.localhost`, ook `localhost`) en **Het Wijde Veld** (`hetwijdeveld.localhost`), elk met een eigen tenantbestand, realm,
clientsleutel en BRP-bron; zie de sectie *Twee gemeenten* in
[`docker-compose/README.md`](https://github.com/pinkroccade/nl-portal/blob/main/docker-compose/README.md) voor
poorten en profielen.

## 7.2 Build en packaging

- **Backend**: Gradle multi-module build → `nl-portal-backend`-image (`backend/Dockerfile`).
- **Frontend**: pnpm-workspace build → `nl-portal-frontend`-image (`frontend/Dockerfile`).
- **Bibliotheken**: de backendmodules en de `@nl-portal/*`-pakketten worden niet los gepubliceerd
  (geen Maven Central of npm); alleen de twee images worden uitgeleverd.
- **CI** (`.github/workflows/`): `ci.yml` (algemene build/test), `_stage-be.yml`/`_stage-fe.yml`
  (buildartefacten + reports/SBOM), `build-once.yml` (één build per commit op `main`: `_image-build.yml` bouwt elk image één keer en pusht het op digest, de smoke-poort test die digest en `_build-app-image.yml` tagt, tekent en attesteert dezelfde digest) en `promote.yml` (retagt dezelfde digest tot release),
  `sonarcloud.yml` (kwaliteitspoort), `dependency-check.yml` (beveiligingspoort — zie deliverable 6).

## 7.3 Productie

De repository levert een generieke Helm-chart (`helm/nl-portal`, [ADR 0025](../../development/adr/0025-helm-chart-in-app-repo-als-generieke-child-chart.md))
voor de twee images; Redis, Keycloak en de bronsystemen horen bij het platform en zitten er niet in. Het contract met de
base-chart is nog niet beproefd en er draait niets in productie; zie [epic #191](https://github.com/pinkroccade/nl-portal/issues/191)
en [Deployen op Kubernetes](../../hosting-en-configuratie/kubernetes/index.md). Dit
arc42-document beschrijft die laag niet in detail, maar benoemt wel de aanname die eruit volgt:
**NL Portal heeft geen eigen
database**: de backend vereist geen persistentielaag. Een BFF vraagt wel Redis voor sessies, zonder back-up ([ADR 0017](../../development/adr/0017-vluchtige-state-toegestaan.md)). Elke overheidsorganisatie
draait haar eigen instantie tegen haar eigen ZGW-landschap, of deelt een runtime met cellen (7.4).

## 7.4 Doelbeeld: gedeelde runtime met cellen

> **Geaccepteerd (2026-11-21); de runtime is gebouwd, de productie-inrichting niet.** Dit beschrijft het doelbeeld uit
> [ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md). De applicatiekant (tenantresolutie,
> tenantbestand, BFF per tenant, modulegate) bestaat; de cellen, de gitops-uitrol, de Gateway API-routing en de gedeelde
> Keycloaks zijn platforminrichting buiten deze repository en nog niet ingericht. Er draait niets in productie.

Pink biedt NL Portal als SaaS aan voor circa 50 gemeenten (tenants) binnen twee jaar. In plaats van een
instantie per gemeente (7.3) draait één multi-tenant runtime, ingedeeld in **cellen**:

- Een **cel** is dezelfde runtime (zelfde images en chart): een Helm-release met eigen values (cel,
  replica's, tenantlijst) voor een groep tenants. De uitrolvolgorde canarycel naar hoofdcel, met wachttijd
  en health-controle, is een eis aan de gitops-tooling en geen onderdeel van de chart.
  Een cel laadt alleen de tenants en secrets van die cel, en beperkt zo de gevolgen van een fout of
  kwetsbaarheid tot die cel.
- Livegang met minimaal twee productiecellen: een **canarycel** (Pink-eigen tenant en één of twee
  pilotgemeenten) en een **hoofdcel**. Een release gaat eerst naar de canarycel en daarna, na vaste
  controles, naar de hoofdcel. Een tenant met hogere eisen of een eis tot fysieke scheiding krijgt een eigen
  cel (een cel met één tenant).
- Per cel minimaal twee replica's, een PodDisruptionBudget en spreiding over nodes of zones.
- Verkeer loopt via de Kubernetes Gateway API (`HTTPRoute` per gemeentedomein, naar de juiste cel). De
  host-allowlist en het certificaat per tenant horen op die edge. De runtime is alleen via de ingress te
  bereiken; de actuator draait op een aparte managementpoort (8091) die nooit in een Service of route staat.
- Zones, poorten en eisen per cel (Redis eigen instantie per cel, cloud gateway gescheiden per tenant, egress) en een
  voorbeeld-NetworkPolicy staan in de [productietopologie](../../hosting-en-configuratie/kubernetes/referentie-productietopologie.md);
  de verificatie in [de verificatiehandleiding](../../hosting-en-configuratie/kubernetes/how-to-netwerkscheiding-verifieren.md).
  De celgrens is de scheiding ([ADR 0037](../../development/adr/0037-assume-breach-binnen-een-cel.md)). Niet getoetst op een cluster.
- Per omgeving twee gedeelde Keycloaks: een **publieke ID-broker** (met een realm per tenant, beheerd als code
  via gitops) en een **private ID-broker**, waarvan de portal-runtime nooit tokens accepteert.
- Configuratie komt per tenant uit een bestand in Git (uitgerold door gitops-tooling); secrets via External Secrets Operator,
  per tenant een eigen pad. Elke wijziging is een rolling restart van de eigen cel. Zie
  [8.9](./08-dwarsdoorsnede-concepten.md#89-tenantscheiding-en-configuratiemodel).

**Context: ArgoCD.** De beoogde gitops-tool is ArgoCD. De Helm-charts blijven gitops-tool-agnostisch; Argo is
alleen de context waartegen we verifiëren dat de generieke charts niet botsen met Argo-best practices (zie
ADR 0021, "Vóór livegang").

De backend heeft geen database en bewaart geen persistente state
([ADR 0013](../../development/adr/0013-stateless-backend-zonder-database.md)); "stateless" geldt in die zin. Een cel vereist wel
Redis voor de BFF-sessies ([ADR 0022](../../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md)).

**Stand van de runtime.** Een cel bedient meerdere tenants: de loader en de validator staan ze toe en de modulegate
([#521](https://github.com/pinkroccade/nl-portal/issues/521)) beslist per tenant. Lokaal draaien twee demo-gemeenten
([#522](https://github.com/pinkroccade/nl-portal/issues/522)) en een Playwright-suite bewijst de scheiding (cross-tenant-scenario's,
back-channel logout). Niet bewezen: een echte cel op Kubernetes met meerdere replica's achter een ingress, en Redis-uitval of
-geheugendruk in productie (alarmregel: [#785](https://github.com/pinkroccade/nl-portal/issues/785)).

## 7.5 Open vraag

Er is geen architectuurdocument gevonden dat de productie-topologie (hoeveel replica's, welke
externe systemen zijn per-omgeving vs. gedeeld, hoe secrets worden aangeleverd) beschrijft binnen
déze repository. Als dat elders bestaat (bijv. in het helm-charts-repository), is een verwijzing
hiernaar een goede eerste aanvulling op dit hoofdstuk.
