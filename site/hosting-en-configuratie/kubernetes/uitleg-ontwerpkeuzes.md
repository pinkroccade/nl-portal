---
description: Tabel met de ontwerpkeuzes van de chart en de afgewezen alternatieven, zoals de eigen chart in deze repository, geen subcharts en geen Secrets in de chart.
---

# Uitleg: ontwerpkeuzes van de chart

*Diátaxis: uitleg.* Welke keuzes zijn gemaakt, en welke alternatieven zijn afgewezen.

De keuzes komen uit epic [#191](https://github.com/pinkroccade/nl-portal/issues/191). De hard-omkeerbare keuzes staan in [ADR 0025](../../development/adr/0025-helm-chart-in-app-repo-als-generieke-child-chart.md); deze pagina geeft de volledige uitleg.

| Keuze | Waarom | Afgewezen alternatief |
|---|---|---|
| **Eigen chart in deze repository** | Chart en code evolueren samen; een wijziging van de app en de chart kan in één PR. | Een aparte charts-repo: levert alleen iets op bij een centrale catalogus of een ander eigenaarsteam. |
| **OCI-artifact op ghcr, gesigneerd met cosign** | Een vaste versie, verifieerbare herkomst, geen index om te beheren. | Een gh-pages-index. |
| **Eigen SemVer en tags `chart-nl-portal-X.Y.Z`** | Een chartfix kan zonder app-release; de tags botsen niet met de app-tags `X.Y.Z`. | Chartversie gelijk aan de appversie. |
| **Publicatie bij een versiebump op `main`, naast de tag-trigger** | Een chartfix hoeft geen handmatige tag: de merge van de bump publiceert, tagt en maakt de GitHub Release. De workflow is idempotent (bestaat de versie al in ghcr, dan gebeurt er niets) en wacht bij een push op de images van `appVersion`. De tag `chart-nl-portal-X.Y.Z` blijft als handmatige tweede trigger. Een promotie (`promote.yml`) opent na het retaggen een PR die `appVersion` en de chartversie bijwerkt; de merge publiceert, dus de images bestaan al. | Alleen een handmatig gepushte tag (vergeetbaar, geen release-notes), of de chart per `main`-commit bouwen (een chartversie per build, met een image-tag die nog niet bestaat). |
| **`appVersion` = laatste gepromoveerde release, dev overschrijft via values** | Prod volgt de promotie; dev rolt `<versie>-<sha>` of een digest uit via `image.tag`/`image.digest` zonder chart-release. | `appVersion` per commit bijwerken (een chart-release per build) of een verplichte tag zonder default (breekt `helm install` zonder values). |
| **De kind-installatie in CI test het image uit dezelfde run** | Een installatie met de `appVersion` bewijst niets over de commit van de PR. Een PR die de app raakt, test zijn eigen image; een chart-only PR test de laatste groene `main`-build (`<versie>-<sha>`), de image waar de chart bij de merge mee samenkomt. Zie [CI-toolchain](../../development/workflows/ci-toolchain.md#welk-image-test-de-kind-installatie). | De `appVersion` installeren (test de laatste release, niet de commit) of elke chart-PR een eigen image laten bouwen (zonder dat er iets veranderd is). |
| **Alleen de applicatie in de chart** | De base-chart van DevOps regelt clusterbeleid; zo botsen ze niet. | Een chart met NetworkPolicy, ExternalSecret, ServiceMonitor en Argo-resources. |
| **Geen subcharts** (Redis, Keycloak, database) | Afhankelijkheden hebben eigen beheer en updateritme. Er is geen database (ADR 0013). | De upstream-charts met meegebundelde (verouderde) Bitnami-subcharts. |
| **Geen Secrets in de chart; één bestaand Secret per component met vaste keys** | De GitOps-repository bevat geen geheimen; één `ExternalSecret` volstaat. | Secrets op drie manieren door elkaar zetten, of waarden in de values. |
| **Pod Security "restricted" als standaard** | Draait op Haven-clusters zonder uitzonderingen. | Securitycontexten aan de gebruiker overlaten. |
| **Actuator op een eigen poort buiten de Service** | `refresh` en `restart` kunnen niet publiek bereikbaar worden. | Actuator achter de gewone poort met een pad-filter. |
| **Een Ingress die standaard uit staat** | De base-chart regelt de routing. | Altijd een Ingress aanmaken. |
| **Een JSON-schema en renderfouten op ontbrekende waarden** | Typfouten en vergeten waarden vallen op vóór Argo synct. | Pas bij runtime falen. |
| **Een deterministische render** (geen `lookup`, `rand*`, `now`, hooks) | Argo CD vergelijkt het gerenderde resultaat; niet-determinisme geeft eeuwige diffs. | Hooks voor migraties of Secret-generatie. |
| **Checksum-annotaties en `backend.secretVersion`** | Een wijziging van config of secret herstart de pods echt. | Handmatig herstarten. |
| **`extraEnv` als ontsnappingsluik** | Je hoeft niet op een chart-release te wachten voor configuratie die nog niet gemodelleerd is. | Elke app-property direct in de chart modelleren. |
| **Alleen `global.imageRegistry` en `global.imagePullSecrets`** | Een klein, expliciet contract met de parent-chart. | Alle globals van de parent doorlezen. |

Het contract met de base-chart wordt pas definitief na de eerste beproeving: zie [de beproeving](./how-to-beproeving.md). De bijbehorende architectuuruitleg staat in
[Architectuur](./uitleg-architectuur.md); de achterliggende beslissingen voor stateless, sessies en multitenancy staan in
[ADR 0013](../../development/adr/0013-stateless-backend-zonder-database.md), [ADR 0017](../../development/adr/0017-vluchtige-state-toegestaan.md),
[ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) en [ADR 0022](../../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md).
