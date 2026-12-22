# 36. Compatibiliteitsbelofte vanaf 1.0.0

## Status

Geaccepteerd (2026-12-21), voorgesteld op 2026-12-19. Vervangt [ADR 0012](./0012-breaking-changes-tot-eerste-productie-release.md).

## Context

[ADR 0012](./0012-breaking-changes-tot-eerste-productie-release.md) liet breaking changes zonder overgangsperiode toe tot de eerste
productie-release. De regels die daaruit volgden zitten verspreid in de repo: de versielogica rekende onder major 0 een breaking
change als minor ([`scripts/lib/versie.mjs`](https://github.com/pinkroccade/nl-portal/blob/main/scripts/lib/versie.mjs)), de
upgrade-notes-check waarschuwde alleen, en de securityscans draaiden wekelijks. NL Portal gaat nu naar 1.0.0; vanaf dat moment
draait een gemeente er productie op en kost elke breuk haar werk.

## Beslissing

1. **App en Helm-chart gaan samen naar 1.0.0.** De chart is wat een gemeente installeert; een chart onder 1.0 zou de belofte van
   de app tegenspreken. Daarna houden ze eigen versielijnen (zie [ADR 0025](./0025-helm-chart-in-app-repo-als-generieke-child-chart.md)).
2. **Zuivere SemVer vanaf 1.0.0.** Een breaking change vraagt een major-versie en een vermelding als breaking change in
   `CHANGELOG.md` ([ADR 0004](./0004-changelog-release-proces.md)).
3. **Deprecation-periode van minimaal één minor-release.** Een publiek onderdeel wordt eerst als deprecated gemarkeerd, met het
   alternatief in de release-notes, en verdwijnt pas in de eerstvolgende major na minstens één minor-release.
4. **Wat onder de belofte valt:** de Helm-values (en het schema) en de REST-API (NL API-strategie). Interne Kotlin-modules en
   frontendpackages vallen er niet onder.
5. **Upgrade-notes zijn verplicht.** `helm:upgrade-notes-check` faalt (geen waarschuwingsmodus meer) en is onderdeel van
   `ci-required`.
6. **Securityscans dagelijks.** `dependency-check.yml` en `frontend-vulnerability-scan.yml` draaien elke dag om 04:00
   Europe/Amsterdam in plaats van wekelijks. Hoog- en kritiekbevindingen worden logisch gebundeld in plaats van als losse issues
   aangemaakt, om issuevervuiling te voorkomen.
7. **1.0.0 is een bewuste handeling.** De tag komt niet uit de automatische versieberekening maar uit de handmatige
   `version`-invoer van `promote.yml`. Daarna is de major-0-regel uit `versie.mjs` verwijderd (#1401); de versieberekening is zuivere SemVer.

## Gevolgen

- ADR 0012 krijgt de status *Vervangen* en blijft als historie staan.
- Een bestaande securityfout wordt vanaf 1.0 niet meer als sub-issue van een epic opgelost maar krijgt een eigen fix-branch en PR
  vanaf `main` (zie [epic-werkwijze](../workflows/epic-werkwijze.md)).
- De opruimtickets uit ADR 0012 en de issues met het label `blokkeert-1.0` bepalen het moment van de release; de beheerder kiest
  welke ervan echt blokkeren.
