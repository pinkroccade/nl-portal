# Webkit-login in e2e-tenants: een verwachte mislukking, niet de oorzaak van de rode merge queue

Geraadpleegd op: 2026-12-18. Onderzoek naar de rode `e2e-tenants / smoke` van PR #1328 (epic #1322) in de merge queue.

## Samenvatting

- **De webkit-login faalde niet onverwacht.** Beide `[login-webkit]`-tests (`tests/login.spec.ts:32`) zijn bewust gemarkeerd als verwachte mislukking (`test.fail(browserName === "webkit", …)`, regel 40). Playwright 1.65 toont zo'n test in de `list`-reporter met `✘`, maar telt hem als geslaagd. **Bewezen:** in een groene run (merge queue PR #1087, job 155107674702) staan dezelfde twee webkit-regels met `✘` (25,9 s en 16,9 s) en eindigt de run met `27 passed`.
- **De rode job heeft één andere oorzaak:** `tests/zaakbronnen.spec.ts:105` (`1 failed, 26 passed`). Die wordt apart opgelost. Zie sectie 3 voor wat uit de log blijkt.
- **De hypothesen uit de opdracht** (SameSite=Strict na een cross-site-redirect, tijdsverloop van de meta-refresh, `*.localhost`) hoeven niet getoetst te worden om de merge queue te verklaren: de webkit-uitkomst is in de rode en de groene run gelijk. Wat WebKit werkelijk doet (Secure-cookies over http) staat **niet** door mij bewezen; zie sectie 4.
- **Aanbeveling:** de webkit-tests niet aanpassen om de queue te herstellen. Fix `zaakbronnen.spec.ts`. Los daarvan, optioneel en klein: laat de verwachte webkit-mislukking sneller falen en maak hem in de uitvoer herkenbaar (sectie 5, stap 2 en 3).

## 1. Bronnen en wat ik wel en niet deed

| Bron | Gebruik |
|---|---|
| CI-log job 155434441669 (run 50380656255, `merge_group`, PR #1328, gefaald) | Volledig gelezen rond de Playwright-uitvoer |
| CI-log job 155107674702 (run 50286596228, `merge_group`, PR #1087, geslaagd) | Vergelijking van de webkit-regels |
| [playwright.config.ts](../../../frontend/packages/e2e/playwright.config.ts), [login.spec.ts](../../../frontend/packages/e2e/tests/login.spec.ts), [rapport-reporter.ts](../../../frontend/packages/e2e/support/rapport-reporter.ts), [mise-tasks/e2e/run](../../../mise-tasks/e2e/run) | Gelezen |
| `git log -S"test.fail(" -- tests/login.spec.ts` | De markering staat er sinds de eerste commit van de suite (`05a6f6da5`, #781) |

Niet gedaan: lokaal reproduceren (geen Docker-stack gestart; `node_modules` van de e2e-package was niet geïnstalleerd) en de claim in de testcommentaar dat WebKit Secure-cookies niet over http verstuurt niet zelf nagemeten. Ik heb ook niet gecontroleerd of Playwright-bron de `✘`-weergave voor verwachte mislukkingen bevestigt; het bewijs is de vergelijking met de groene run.

## 2. Bewijs: de webkit-uitkomst is in rood en groen gelijk

Rode run (job 155434441669), Playwright-uitvoer:

```
✘   5 [login-webkit] › tests/login.spec.ts:32:3 › login: burger logt in bij Gemeente De Bosrand, … (19.3s)
✘   6 [login-webkit] › tests/login.spec.ts:32:3 › login: burger logt in bij Gemeente Het Wijde Veld, … (16.4s)
…
1 failed
  [tenants] › tests/zaakbronnen.spec.ts:105:1 › zaken: het detail van een zaak toont zijn bron, …
26 passed (1.3m)
```

Groene run (job 155107674702):

```
✘   5 [login-webkit] › tests/login.spec.ts:32:3 › … De Bosrand, … (25.9s)
✘   6 [login-webkit] › tests/login.spec.ts:32:3 › … Het Wijde Veld, … (16.9s)
…
27 passed (1.4m)
```

- De samenvatting van de rode run noemt **alleen** de zaakbronnen-test als gefaald: 1 failed, 26 passed. Waren de webkit-tests echt gefaald, dan stonden er 3 failed.
- In de uitvoer staan de webkit-tests één keer, zonder `retry #1` (CI heeft `retries: 1`): een verwachte mislukking die faalt telt als geslaagd en wordt niet herhaald. Alleen de zaakbronnen-test staat er twee keer in.
- De duur van 16–26 s is de `expect`-timeout van 15 s (playwright.config.ts:33) plus overhead: de test wacht op "Welkom" dat nooit komt omdat de callback in `/?inloggen=mislukt` eindigt (zo staat het in de testcommentaar, login.spec.ts:36-39).
- Chromium en Firefox slagen echt (1,3–2,7 s).

Conclusie over de aard: geen regressie, geen instabiele test. Het is een **bekende beperking** die sinds #781 in de suite zit; de CI-uitvoer is daarover alleen misleidend.

## 3. Wat wel rood was: `zaakbronnen.spec.ts:105`

Foutmelding (twee pogingen, beide rood):

```
Error: strict mode violation: getByText('ZAAK-2026-0001102') resolved to 2 elements:
  1) <div class="denhaag-case-card__context"> aka getByRole('tabpanel', { name: 'Lopende zaken' })…
  2) <div class="denhaag-case-card__context"> aka getByLabel('Afgeronde zaken')…
> 115 |     await expect(page.getByText(ZAAK_VERGUNNING)).toBeVisible();
```

Opmerkelijk: de voorafgaande `toHaveURL(/\/zaken\/vergunningen\/<uuid>$/)` op regel 114 slaagde, en toch staan de lijstkaarten nog in de DOM. De zaakbronnen-mock negeert het filter open/gesloten (opmerking in de spec, regel 61-64), dus dezelfde zaak staat in beide panelen. De test pakte op regel 115 de hele pagina, niet het detail. De test slaagde in de groene queue-run van #1087 (job 155107674702, regel 26 van de lijst, 2,6 s). Of hij op de PR-runs van #1322 draaide en slaagde, heb ik niet nagelezen: die runs waren wel groen. Wat in de queue-samenvoeging verschilde van die runs, heb ik niet onderzocht; dat valt buiten deze opdracht en wordt door de zustersessie opgepakt.

## 4. Wat bewezen is en wat vermoed

| Stelling | Status |
|---|---|
| De webkit-tests zijn `test.fail` en tellen als geslaagd | Bewezen (code + groene run) |
| De webkit-regels zijn in rood en groen gelijk, dus ze verklaren de rode queue niet | Bewezen |
| Reden van de webkit-mislukking: WebKit stuurt `__Host-*`/Secure-cookies niet over http, ook niet naar `*.localhost` | Vermoed: alleen de testcommentaar (login.spec.ts:36-39) beweert dit, door de schrijver "getoetst op Windows en Ubuntu 24.04"; door mij niet herhaald |
| Dat de hypothesen over SameSite=Strict-redirects of meta-refresh-timing meespelen | Niet getoetst; de login-flow zelf is niet gewijzigd |
| De CI-runner gebruikt Ubuntu 26.04 en WebKit 27.2 (playwright webkit v2388) | Bewezen (log regel 1732) |

## 5. Keuzes

| Optie | Afweging |
|---|---|
| **A. Niets aan webkit doen** (alleen zaakbronnen fixen) | Herstelt de queue. De misleidende `✘` en 16–26 s verspilde wachttijd blijven. |
| **B. Verwachte mislukking sneller en leesbaarder maken (in de test)** | Kleine wijziging in `login.spec.ts`: korte `expect`-timeout voor webkit of een vroege, gerichte controle op `?inloggen=mislukt`, zodat de test in een paar seconden faalt, en een duidelijke annotatie. Bespaart ±30 s per run. Risico: te korte timeout maakt een toekomstige "unexpectedly passed" onbetrouwbaar; houd de gewone timeout voor de eerste `Welkom`-controle. |
| **C. Webkit https geven** (de quickstart stack achter TLS, of een lokale CA) | De echte oplossing: de test slaagt dan echt en `test.fail` kan weg. Groot: raakt `docker-compose`, het frontend-nginx, Keycloak (`KC_HOSTNAME`), certificaten in Playwright (`ignoreHTTPSErrors`) en de tenant-hosts. Eigen epic, niet in deze context. |
| **D. Webkit-project uit de verplichte set halen** | Afgeraden: het project is nu al geen blokkade, en verwijderen verliest het signaal "unexpectedly passed" zodra WebKit of de stack verandert. |

## 6. Aanbeveling en bouwstappen (voor een Sonnet-sessie)

Kies A voor de queue en B voor de opruiming. Branch vanaf `main`, bijvoorbeeld `fix/e2e-webkit-verwachte-mislukking`.

1. **Zaakbronnen** (los ticket, door de zustersessie): niet hier.
2. **Webkit sneller laten falen** in [login.spec.ts](../../../frontend/packages/e2e/tests/login.spec.ts): na `test.fail(…)` voor webkit alleen de eerste controle (`Welkom`, regel 86) met `{ timeout: 5_000 }` uitvoeren, andere browsers houden de standaardtimeout. Houd de rest van de test ongewijzigd.
3. **Herkenbaar in CI**: laat `rapport-reporter.ts` (regel 56-58) de uitkomst "bekende beperking" ook geven wanneer `test.expectedStatus === "failed"` en `result.status === "failed"` (nu alleen bij `passed`, dus de logica lijkt omgekeerd: een verwachte mislukking die faalt hoort als beperking te staan, niet als "mislukt"). Controleer dit eerst met een lokale run en schrijf er een unit-test voor als de reporter er een heeft; zo niet, laat dit achterwege.
4. Draai `mise run e2e:test` (Docker nodig) en `mise run lint`.

**Acceptatiecriteria**

- `e2e:run` meldt voor `login-webkit` een uitkomst die als verwachte mislukking leesbaar is, en de totale run blijft groen.
- De webkit-tests duren elk minder dan 10 s.
- Chromium en Firefox ongewijzigd (zelfde assertions, standaardtimeout).
- Komt WebKit ooit door de test, dan meldt Playwright nog steeds "unexpectedly passed" en wordt de run rood.

**Buiten deze aanbeveling:** optie C als eigen ticket, als https voor de quickstart ooit op de agenda komt.

## 7. Open punten

- Reproductie op een Docker-stack ontbreekt; wie stap 2 bouwt, meet daar de werkelijke duur.
- Stap 3 berust op lezen van de reporter, niet op uitvoeren.
