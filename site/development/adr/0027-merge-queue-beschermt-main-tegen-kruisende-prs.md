# 27. Merge queue beschermt `main` tegen kruisende PR's

## Status

Voorgesteld (2026-12-03), wacht op de beheerders: de repo-instelling is aan hen. Epic #754, ticket #764. De
onderbouwing met bronnen en metingen staat in [het onderzoek](../research/main-beschermen-kruisende-prs.md).

## Context

[#744](https://github.com/pinkroccade/nl-portal/pull/744) en [#745](https://github.com/pinkroccade/nl-portal/pull/745) waren
elk groen en maakten samen `main` rood (`TenantFileParityTest`). Ze zijn op 2026-12-02 binnen 23 seconden na elkaar gemerged;
geen enkele controle zag ze samen. `main` eist alleen `ci-required`, zonder "branch moet up-to-date zijn" (`strict: false`) en
zonder merge queue. Het patroon keert terug zolang PR's in parallelle sessies ontstaan: mediaan 9 gemergde PR's per dag, piek 34.

De backendbuild is het kritieke pad. Vóór #758 was dat mediaan 15,7 minuten (p90 18,4); na #758 en de stackjobs
(`keycloak`, `keycloak-stack`, `e2e-tenants`, nu in `ci-required`) duurt een volledige run 7 tot 10 minuten (vier runs, een
indicatie). PR's zonder backend zijn in mediaan 1 tot 2 minuten groen (gemeten vóór #758).

## Beslissing

1. **`main` krijgt een merge queue** ("Require merge queue" in de branch protection). Elke PR wordt vóór de merge getest op
   `main` plus de PR's die voor hem in de queue staan. `ci-required` blijft de verplichte check.
2. **Niet "branch moet up-to-date zijn".** Dat dekt hetzelfde scenario, maar serialiseert: drie gelijktijdige backend-PR's zijn
   klaar na 1, 2 en 3 CI-runs achter elkaar (bij 10 minuten per run: 10, 20 en 30 minuten), tegen ongeveer 1 CI-run bij een queue. Niets doen is geen optie: dat is de stand waarin
   #744/#745 gebeurde.
3. **`ci.yml` krijgt de `merge_group`-trigger** en wordt daarop afgestemd (deze wijziging is in dezelfde PR als deze ADR
   gedaan, en laat de PR-flow ongemoeid zolang de queue uit staat):
   - `cancel-in-progress` alleen voor `pull_request`: een geannuleerde queue-run telt als falen en haalt de PR uit de queue;
   - `chart-docs-touched` en `fast-track-label` alleen op een PR: een `merge_group` heeft geen PR-nummer, en een falende
     `chart-docs-touched` zou `ci-required` en dus de hele queue laten vallen;
   - het paths-filter meet in een queue-groep tegen `main`, zodat de wijzigingen van de PR's ervoor zeker meetellen. Zonder
     `base` meet de action tegen `merge_group.base_sha`; of dat de tip van `main` of de vorige entry is, is niet vastgesteld, en
     in het tweede geval kan een docs-PR achter een backend-PR de backend overslaan (het #744/#745-scenario in het klein).
     Tegen `main` meten is in beide gevallen veilig. Valt dit in de proef tegen, dan gaan in een groep alle filters op `true`
     (volle CI per entry);
   - `ci-required` faalt voortaan als `changes` niet slaagt. Een falend filter liet anders alle jobs eronder overslaan en dus
     groen worden, nu op een nog ongetest `merge_group`-pad.

   `helm-manifest-diff` en `module-layers-comment` hoefden niet aangepast: hun voorwaarde
   (`head.repo.full_name == github.repository`) is op `merge_group` al onwaar, dus ze slaan daar over.
4. **Alleen `main`.** `release/*.x` blijft buiten de queue; dat staat in een ruleset met een wildcard, en of een queue daar kan
   is uit de documentatie niet vast te stellen. Bijkomend bestaand punt: `ci.yml` draait alleen op `main`, terwijl die ruleset
   `ci-required` op `release/*.x` eist.
5. **Eerst een proef, dan aanzetten.** Een wegwerp-PR die #744/#745 nabootst toetst `merge_group`, `concurrency`, het filter en
   `gh pr merge` op een queue-branch. Pas daarna zetten de beheerders de instelling aan.
6. **Startwaarden voor de instelling (voorstel, definitief na de proef):** merge method squash, "Only merge non-failing pull
   requests" aan, build concurrency 3, status check timeout 40 minuten (ruim vier keer de gemeten 7 tot 10 minuten; de proef
   bepaalt of dat korter kan), minimum 1 en maximum 5 PR's per groep.

## Gevolgen

- **Wachttijd:** elke PR draait de verplichte CI nog één keer op de queue-branch: voor een PR met backend ongeveer 7 tot 10
  minuten erbij (volledige run, vier runs gemeten), voor de rest 1 tot 2 minuten (gemeten vóór #758). Dat is ongeveer 30 tot
  35 extra runnerminuten per dag voor PR's met backend (schatting: 9 PR's × 35% backend × 10 minuten).
- **Sub-tickets onder #754:** [#792](https://github.com/pinkroccade/nl-portal/issues/792) `mise run pr:merge` laat de PR aan de
  queue toevoegen en blijft pollen tot `MERGED`, en meldt als de PR uit de queue is gehaald;
  [#793](https://github.com/pinkroccade/nl-portal/issues/793) de proef met een wegwerp-PR;
  [#794](https://github.com/pinkroccade/nl-portal/issues/794) de beheerders zetten "Require merge queue" aan met de
  startwaarden (geblokkeerd door #792 en #793).
- **Niet opgelost, bewust buiten dit besluit:**
  - de admin-bypass (`enforce_admins` staat uit): een beheerder omzeilt de queue, net als nu de checks;
  - alles buiten `ci-required` (`build-once`, SonarCloud, secret-scan): de queue beschermt alleen tegen wat `ci-required`
    ziet. Verbreden is een apart besluit;
  - controles die op `merge_group` stil als groen tellen omdat ze overslaan: `copyright-headers` (draait al op de PR),
    `chart-docs-touched` en de SonarCloud-stap.
- **Open voor de beheerders:** het limiet aan gelijktijdige jobs van de organisatie op het gratis plan (bepaalt of build
  concurrency 3 haalbaar is), de bypass-lijst van de ruleset, en of `release/*.x` ooit een queue krijgt.
- **Niet geverifieerd:** het gedrag van `concurrency` en het paths-filter op `merge_group`, en of `gh pr merge --squash` op een
  queue-branch werkt. Er is nog geen queue-run; de proef moet dat laten zien.
