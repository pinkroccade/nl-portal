---
name: frontend-slice
description: "Bouw of wijzig een frontend-feature (pagina, query, component, export) in frontend/packages: de route door de monorepo en de oordeelsregels die geen controle ziet."
---

Een feature loopt door de monorepo langs een vaste route. Controles (`mise run frontend:lint`, axe, bundelbudget)
vangen wat een tool kan vangen; dit zijn de oordeelsregels die overblijven. Achtergrond:
[walkthrough-frontend.md](../../../site/development/walkthrough-frontend.md), referentieslice `CasesPage`.

## Route

Elke stap is af als zijn uitvoer bestaat en de test van dat pakket groen is.

1. Query in `api/src/queries`.
2. `mise run frontend:codegen` (of `pnpm codegen` in `packages/api`); codegen leest de schemabestanden onder `backend/**/src/main/resources/graphql`, een draaiende backend is niet nodig. Commit de gegenereerde uitvoer; `frontend:codegen-check` (onderdeel van `lint`) faalt als die achterloopt.
3. Pagina in `user-interface/src/pages`, data via `useModuleQuery` ([ADR 0028](../../../site/development/adr/0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md)).
4. Route en menu-item in `app/src/constants`.
5. Mocks en tests in `src/tests`.

## Oordeel

- **Design-system-first.** Bestaat er een `@gemeente-denhaag`- of `@utrecht`-component? Zelfbouw is de
  uitzondering en de PR benoemt waarom.
- **Gepubliceerde API.** `api`, `authentication`, `localization` en `user-interface` staan als npm-package bij
  afnemers. Raakt de wijziging een export of een component-prop, zeg dan in de PR of ze _breaking_ is.
- **Nieuwe runtime-dependency.** Benoem waarom het design system, het platform of bestaande code het niet kan
  (P-07).
- **WCAG 2.2 AA, wat geen tool ziet.** Controleer per nieuw scherm: focusvolgorde, betekenisvolle labels,
  foutidentificatie, doelgrootte in context, reflow.
