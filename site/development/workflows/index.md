# Workflows

Procesdocumentatie: hoe je met dit project werkt, naast `site/architectuur/arc42` (hoe het systeem in elkaar
zit) en `site/likec4` (het diagrammodel).

| Workflow | Samenvatting |
|---|---|
| [Dependency-updates](./dependency-updates.md) | Renovate (al aanwezig) + de handmatige major-update-check |
| [SBOM](./sbom.md) | Lokaal/on-demand SBOM genereren voor backend én frontend |
| [Security](./security.md) | Learn/Break/Defend/Repeat, geïnspireerd op nullpointer.studio |
| [Periodieke checks](./periodic-checks.md) | Maandelijkse cadans voor oordeel-vereisende checks + directe escalatie bij Critical/High |
| [Threat-model werkblad](./threat-model-template.md) | STRIDE per nieuwe externe integratie |
| [Spec-driven development](./spec-driven-development.md) | Hoe je nieuwe functionaliteit toevoegt, van issue tot PR |
| [Epic-werkwijze](./epic-werkwijze.md) | Een epic met agents bouwen: integratiebranch, CI-poort per ticket, route per risicoklasse |
| [Uitbesteden](./uitbesteden.md) | Bouwwerk van een afgebakend ticket naar een T-Systems-model: werkpakket, voorcontrole, autofix, rework en review |
| [Een release maken](./release.md) | How-to: een geteste build promoveren tot release; zie ook [uitleg](./release-uitleg.md) en [referentie](./release-referentie.md) |
| [Nieuwe koppeling](./nieuwe-koppeling.md) | Blauwdruk op basis van afval: registratiechecklist, opbouw per laag, testaanpak, toggle-patroon en epic-sjabloon |
| [Een volgende zaakbron aansluiten](./tweede-bron-op-bestaand-scherm.md) | Blauwdruk voor een extra bron op een bestaand scherm (zakenscherm): stappen, configuratie, mock, e2e, bewijs vóór productie |
| [Retro epic #1086](./retro-zaakbronnen-1086.md) | Terugblik op de leesbronnen voor het zakenscherm: wat ging goed, wat kostte tijd, wat is niet geverifieerd |
| [Module-flag](./module-gate-patroon.md) | Een backendmodule per request aan of uit zetten met een feature flag |
| [Performancetesten](./performance-testing.md) | Lokaal meten met k6, baseline bijwerken en de nachtelijke resultaten lezen |
| [E2E-suite en cross-tenant-rapport](./e2e-tenants.md) | Playwright tegen de twee demo-tenants: login in drie browsers, cross-tenant-scenario's en het rapport |
| [CI-toolchain](./ci-toolchain.md) | Waar CI zijn tools vandaan haalt: per taak declareren, cache, lockfile en ratelimits |
| [Documentatie onderhouden](./documentatie-onderhoud.md) | Bewerklink, laatst-bijgewerktdatum en de artikelstatus-badge (`outdated`, `needs-review`) |
| [Projectitems indelen](./project-indelen.md) | De mise-taak `project:indelen` vult Thema, Onderdeel, Fase en Risico in het GitHub-project; wat daarna handwerk blijft |
| [Feature-spec sjabloon](./feature-spec-template.md) | Kopieer dit in een issue van deze repository |

Begin bij [spec-driven-development.md](./spec-driven-development.md) als je nieuwe functionaliteit
gaat toevoegen — die bindt de rest samen.
