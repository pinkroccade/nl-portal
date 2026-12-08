# 29. Compliance in de hoofdnavigatie

## Status

Geaccepteerd (2026-12-08). Vervangt het navigatiedeel van [ADR 0006](./0006-unified-docs-site.md): daar stond dat
Compliance alleen in de footer staat. De andere onderdelen van ADR 0006 blijven gelden.

## Context

ADR 0006 zette vier secties in de hoofdnavigatie en Compliance alleen in de footer. De footer is onopvallend en
lezers met een compliance-vraag (verwerkingsregister, DPIA, SBOM, verificatierapporten) vinden die pagina's
daardoor slecht. De footer is bovendien niet de plek waar een gemeente-beheerder of auditor naar zoekt.

## Beslissing

Compliance is de vijfde sectie in de hoofdnavigatie, na Development. De sectie heeft een eigen sidebar, op
dezelfde manier als de andere secties. De footer toont geen Compliance-link meer; de footer houdt alleen het
copyright.

## Gevolgen

- `site/.vitepress/sections.ts` bevat de vijf secties; `sidebar.ts` heeft een sidebar voor `/compliance/`.
- `sections.test.ts` controleert de vijf secties en dat er elke sectie een sidebar heeft. Er is geen footer-test meer.
- Het navigatiedeel van ADR 0006 is vervangen; de rest van ADR 0006 (Diataxis, één VitePress-site) blijft staan.
- Bij een nieuwe hoofdsectie geldt weer een ADR: de navigatie is gedeeld en wijzigt de hele site.
