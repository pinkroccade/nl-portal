# 27. Merge queue beschermt `main` tegen kruisende PR's

## Status

Voorgesteld (2026-12-03), wacht op de beheerders: de repo-instelling is aan hen. Epic #754, ticket #764. De
onderbouwing met bronnen en metingen staat in [het onderzoek](../research/main-beschermen-kruisende-prs.md).

## Context

[#744](https://github.com/pinkroccade/nl-portal/pull/744) en [#745](https://github.com/pinkroccade/nl-portal/pull/745) waren
elk groen en maakten samen `main` rood (`TenantFileParityTest`). Ze zijn op 2026-12-02 binnen 23 seconden na elkaar gemerged;
geen enkele controle zag ze samen. `main` eist alleen `ci-required`, zonder "branch moet up-to-date zijn" (`strict: false`) en
zonder merge queue. Het patroon keert terug zolang PR's in parallelle sessies ontstaan: mediaan 9 gemergde PR's per dag, piek 34.

De backendbuild is het kritieke pad: mediaan 15,7 minuten, p90 18,4 minuten op een PR met backendwijzigingen. Alle andere PR's
zijn in mediaan 1 tot 2 minuten groen.

## Beslissing

1. **`main` krijgt een merge queue** ("Require merge queue" in de branch protection). Elke PR wordt vóór de merge getest op
   `main` plus de PR's die voor hem in de queue staan. `ci-required` blijft de verplichte check.
2. **Niet "branch moet up-to-date zijn".** Dat dekt hetzelfde scenario, maar serialiseert: drie gelijktijdige backend-PR's zijn
   klaar na 15,7, 31,4 en 47,1 minuten, tegen ongeveer 15,7 bij een queue. Niets doen is geen optie: dat is de stand waarin
   #744/#745 gebeurde.
3. **`ci.yml` krijgt de `merge_group`-trigger** en wordt daarop afgestemd (deze wijziging is in dezelfde PR als deze ADR
   gedaan, en laat de PR-flow ongemoeid zolang de queue uit staat):
   - `cancel-in-progress` alleen voor `pull_request`: een geannuleerde queue-run telt als falen en haalt de PR uit de queue;
   - `chart-docs-touched` en `fast-track-label` alleen op een PR: een `merge_group` heeft geen PR-nummer, en een falende
     `chart-docs-touched` zou `ci-required` en dus de hele queue laten vallen;
   - het paths-filter meet in een queue-groep tegen `main`, zodat de wijzigingen van de PR's ervoor meetellen. Zonder dat kan
     een docs-PR achter een backend-PR de backend overslaan, het #744/#745-scenario in het klein. Valt dit in de proef tegen,
     dan gaan in een groep alle filters op `true` (volle CI, +15,7 minuten per entry).
4. **Alleen `main`.** `release/*.x` blijft buiten de queue; dat staat in een ruleset met een wildcard, en of een queue daar kan
   is uit de documentatie niet vast te stellen.
5. **Eerst een proef, dan aanzetten.** Een wegwerp-PR die #744/#745 nabootst toetst `merge_group`, `concurrency`, het filter en
   `gh pr merge` op een queue-branch. Pas daarna zetten de beheerders de instelling aan.
6. **Startwaarden voor de instelling (voorstel, definitief na de proef):** merge method squash, "Only merge non-failing pull
   requests" aan, build concurrency 3, status check timeout 40 minuten (ruim twee keer het p90 van de backendbuild), minimum 1
   en maximum 5 PR's per groep.

## Gevolgen

- **Wachttijd:** elke PR draait de verplichte CI nog één keer op de queue-branch: +15,7 minuten voor een backend-PR, +1 tot 2
  minuten voor de rest. Dat is ongeveer 49 extra runnerminuten per dag (schatting: 9 PR's × 35% backend × 15,7).
- **`mise run pr:merge`** voegt de PR dan toe aan de queue in plaats van te mergen en moet blijven pollen tot `MERGED`, en
  melden als de PR uit de queue is gehaald. Dat is een vervolgticket onder #754.
- **Niet opgelost, bewust buiten dit besluit:**
  - de admin-bypass (`enforce_admins` staat uit): een beheerder omzeilt de queue, net als nu de checks;
  - alles buiten `ci-required` (`smoke`, `build-once`, SonarCloud, secret-scan): de queue beschermt alleen tegen wat
    `ci-required` ziet. Verbreden is een apart besluit.
- **Open voor de beheerders:** het limiet aan gelijktijdige jobs van de organisatie op het gratis plan (bepaalt of build
  concurrency 3 haalbaar is), de bypass-lijst van de ruleset, en of `release/*.x` ooit een queue krijgt.
- **Niet geverifieerd:** het gedrag van `concurrency` en het paths-filter op `merge_group`, en of `gh pr merge --squash` op een
  queue-branch werkt. Er is nog geen queue-run; de proef moet dat laten zien.
