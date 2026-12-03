# 27. Merge queue beschermt `main` tegen kruisende PR's

## Status

Geaccepteerd (2026-12-03). De beheerder heeft de merge queue op `main` aangezet en de proef is op `main` zelf gedraaid (zie
[Proefresultaten](#proefresultaten)). Epic #754, ticket #764. De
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
5. **Proef op `main`, geen aparte testbranch.** `main` is nog niet in productie en de queue is in seconden uit te zetten, dus een testrepo bewijst weinig: het gaat om het gedrag van onze eigen `ci.yml`. De beheerders zetten
   de queue aan en twee bewust kruisende PR's (#825, #826) toetsten `merge_group`, `concurrency`, het filter en het indienen.
   #793 (de aparte proef) is daarmee vervallen.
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
- **Niet geverifieerd:** zie het slot van de [proefresultaten](#proefresultaten).

## Proefresultaten

Gemeten op 2026-12-03 met #825 (voegt `a.txt` toe) en #826 (voegt `b.txt` toe): elk groen op zichzelf; samen faalt
een tijdelijke test (`scripts/queue-proef.test.mjs`, hooguit één markering). #825 ging als eerste de queue in, #826 erachter.

| Vraag | Uitkomst |
|---|---|
| Valt de tweede kruisende PR eruit? | **Ja.** De groep van #826 faalde in `test-scripts`, `ci-required` meldde falen en #826 werd uit de queue gehaald; `main` bleef groen. #825 ging wel door. |
| Bouwt de queue de PR's erachter opnieuw? | **Ja.** #827 stond na #826 en werd opnieuw gebouwd op #825, zonder #826. |
| `concurrency` en `cancel-in-progress` | **Geen annulering gezien.** Groepen van #824, #825 en #826 liepen gelijktijdig (build concurrency 3) zonder dat er een werd geannuleerd. |
| `ci-required` op `merge_group` | **Werkt.** De check verscheen op elke groep (success of failure). |
| Stackjobs op `merge_group` | **Draaien en slagen:** `keycloak`, `keycloak-stack` en `e2e-tenants` in de groep van #826. |
| Paths-filter in een groep | **Meet de combinatie.** De groep van #826 draaide de volledige CI, hoewel #826 alleen scripts raakte: de groep bevatte #824 (wijzigt `.github/workflows/ci.yml`, dat in de filters van backend en stacks staat) en die stond nog niet op `main`. De groep van #827, toen `main` bijgewerkt was, draaide alleen de scriptjobs. De terugvaloptie (alle filters aan) is niet nodig. |
| Naam van de queue-branch | `gh-readonly-queue/main/pr-<nr>-<sha van de voorgaande entry>`, niet `main/pr-N`. |
| Doorlooptijd | Groep met backend: 9 min 18 s (#824), 10 min 8 s (#825), 10 min 15 s (#826); een groep met alleen scripts: 49 s (#827). De 40 minuten uit de startwaarden is ruim vier keer de gemeten waarde; bijstellen kan na meer groepen. |
| Falende groep stopt niet vroeg | `test-scripts` faalde na 16 s, maar `ci-required` meldde pas na 10 minuten (alle jobs moeten eerst klaar zijn), dus een falende PR houdt de queue tot dan bezig. |
| `gh pr merge --squash` op een queue-branch | **Strategie wordt genegeerd** ("The merge strategy for main is set by the merge queue"), maar `gh` voegt aan de queue toe via auto-merge en faalt met `Auto merge is not allowed for this repository` zolang "Allow auto-merge" uit staat. De documentatie zegt dat dat niet uitmaakt; dat klopt niet. `mise run pr:merge` dient de PR daarom zelf in met de GraphQL-mutatie `enqueuePullRequest` (#827). "Allow auto-merge" blijft uit. |

**Nog niet geverifieerd:** een docs-PR achter een backend-PR (de groep van #826 hield het filter al over de volledige stack,
maar een docs-only combinatie is niet apart gemeten), `release/*.x`, en gedrag bij meer dan drie gelijktijdige groepen
(het limiet aan gelijktijdige jobs van de organisatie is niet gemeten).
