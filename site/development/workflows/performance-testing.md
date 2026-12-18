# Performancetesten

Hoe je de performance van de backend meet, een baseline bijwerkt en de nachtelijke resultaten leest. De
keuzes staan in [ADR 0018](../adr/0018-performancetesten-met-k6-en-otel-agent-in-overlay.md); de scripts en
alle variabelen in [`performance/README.md`](https://github.com/pinkroccade/nl-portal/blob/main/performance/README.md).

## Wat er gemeten wordt

Read-only journeys van een ingelogde burger, zonder browser, via GraphQL. De login gaat zoals een browser via de BFF
(ADR 0022): authorization-code-flow en het gewone Keycloak-loginformulier, met de sessiecookie en het CSRF-cookie.
De journeys loggen de gebruikerspool eenmalig in (in `setup()`); de inlogtijd van de callback staat apart in de
thresholds (`bff_login_callback`). Daarna meten de VU's per journey: zakenlijst (`getZaken`), zaakdetail (`getZaak`),
taken (`getTakenV2`) en profiel (`getPersoonV2`, BRP). k6 rapporteert per GraphQL-operation de p95-latency, het
foutpercentage en de doorvoer.

| Profiel | Belasting | Taak |
|---|---|---|
| smoke | 1 gebruiker, 1 iteratie | `mise run perf:journeys` |
| load | oplopend naar `PERF_PEAK_VUS` (standaard 10), 5 minuten vasthouden | `mise run perf:load` |
| stress | in stappen naar `PERF_PEAK_VUS` (standaard 100) | `mise run perf:stress` |
| stap | vast aantal gebruikers (`PERF_PEAK_VUS`), `PERF_STAP_SECONDEN` lang | `mise run perf:omslagpunt` (alle stappen) |

## Lokaal draaien

Vereist Docker. Van een lege stack tot een vergelijking met de baseline:

```shell
mise run dev:setup            # verse secrets; daarna altijd met lege volumes starten
mise run perf:stack-down      # oude volumes weg (wachtwoorden passen anders niet meer)
mise run perf:stack-up        # haalt eerst het standaard Keycloak-image op, start dan de compose-stack met de perf-overlay, zonder tracing
mise run perf:wacht           # tot Keycloak, de imports en de backend klaar zijn
mise run perf:seed            # 10 testgebruikers met zaken, documenten en taken
PERF_PASSWORD=perf-wachtwoord mise run perf:meet       # 3 runs, profiel load
mise run perf:vergelijk       # delta t.o.v. performance/baseline/load.json
```

`perf:meet` bewaart de k6-summaries in `performance/resultaten/` (niet in Git). `perf:vergelijk` toont per
operation de mediaan van de runs naast de baseline, met een waarschuwing bij een p95 die meer dan 30% stijgt,
een doorvoer die meer dan 30% daalt of een foutpercentage dat meer dan 1 procentpunt stijgt. Die marges
liggen boven de ruis van gedeelde runners (±20–30%).

## Het omslagpunt vaststellen

Het omslagpunt is het aantal gelijktijdige gebruikers waarbij een operation de drempel overschrijdt (p95 boven 2 s of meer dan 1% fouten). `mise run perf:omslagpunt` draait de journeys per stap als aparte run met profiel `stap` (vast aantal gebruikers, standaard 90 seconden) en legt de metingen en het omslagpunt per operation vast in `performance/baseline/omslagpunt.json`.

```shell
PERF_SEED_GEBRUIKERS=50 mise run perf:seed          # minstens zoveel gebruikers als de hoogste stap
PERF_USERS=50 PERF_PASSWORD=perf-wachtwoord mise run perf:omslagpunt
```

| Variabele | Standaard |
|---|---|
| `PERF_STAPPEN` | `5,10,15,20,30,40,60,80` (aantal gelijktijdige gebruikers per stap) |
| `PERF_STAP_SECONDEN` | 90 |

Seed minstens zoveel gebruikers als de hoogste stap en zet `PERF_USERS` op datzelfde aantal. Delen gebruikers een account, dan wordt de uitkomst slechter: bij 40 gebruikers op 10 accounts was de p95 van `getZaak` 4,5 s, tegen 2,6 s op 50 accounts.

## Een scenario toevoegen

1. Zet de query in `performance/lib/queries.ts`; de sleutel is de operationnaam en ook de `name`-tag in k6.
2. Voeg de operation toe aan `OPERATIES` in `performance/lib/thresholds.ts`. Pas dan exporteert k6 de
   submetrics per operation en neemt `perf:vergelijk` hem mee.
3. Roep hem aan in `performance/scenarios/journeys.ts` en controleer met `mise run perf:check` en een
   smoke-run.
4. Werk de baseline bij (hieronder): een nieuwe operation zonder baseline wordt niet vergeleken.

## De baseline bijwerken

De baseline staat in `performance/baseline/load.json` en verandert alleen via een PR. Na `perf:meet`:

```shell
PERF_OMGEVING="<waar gemeten>" mise run perf:baseline
```

Vermeld in de PR waarom de baseline verandert (bewuste verbetering, nieuwe operation, andere runner) en
waar gemeten is: een meting op een laptop is niet vergelijkbaar met een GitHub-hosted runner. Neem bij
voorkeur de mediaan uit het artifact van een nachtelijke run als die de referentie moet worden.

## Nachtelijke resultaten lezen

De workflow [`performance.yml`](https://github.com/pinkroccade/nl-portal/blob/main/.github/workflows/performance.yml)
draait elke nacht op `main` en handmatig. Hij bouwt de stack uit de
broncode, seedt, meet 3 keer met profiel load en zet de vergelijking als tabel in de workflow-summary.
Een verslechtering verschijnt als waarschuwing (`::warning::`) boven de summary; de workflow blijft groen.
De k6-summaries staan als artifact `k6-summaries` bij de run.

## Bewaking: een gebroken run valt op

Een verslechtering signaleert alleen, maar een gebroken run is geen verslechtering. Drie lagen zorgen dat
dat niet ongemerkt blijft (#1071; de aanleiding was een nachtelijke run die 16 nachten achter elkaar faalde
zonder dat iemand het zag):

- **Nachtelijk faalt de workflow bij een gebroken run.** Faalt de stackstart of de seed, dan faalt die stap zelf. Zijn alle
  runs mislukt (een operation boven 5% fouten, zie `ONGELDIG_FOUTPERCENTAGE`), dan faalt `perf:vergelijk`
  zonder te vergelijken met de baseline. Zijn er wel geldige runs maar ligt de mediaan van een operation boven
  1% fouten (`FOUT_GRENS_PROCENT` in `performance/lib/baseline.ts`), dan faalt hij ook. Een gewone
  verslechtering (p95, doorvoer) blijft een waarschuwing.
- **Een falende nacht wordt gemeld.** De job `meld` in `performance.yml` opent bij een rode run één issue
  met het label `perf-nachtrun` (`mise run perf:meld failure`). Staat er al een open issue, dan komt er geen
  tweede en geen comment: de workflow-historie toont de volgende rode nachten. De eerste groene nacht sluit
  het issue weer (`perf:meld success`). Een geannuleerde run meldt niets.
  Test de melding met de workflow-input `testfout` (Actions, "Run workflow"): die laat de run
  opzettelijk falen. `PERF_MELD_DROOG=1 mise run perf:meld failure` toont lokaal wat er zou gebeuren.
- **De PR-CI draait een perf-smoke.** De job `perf-smoke` in `ci.yml` (onderdeel van `ci-required`) draait bij
  wijzigingen aan `performance/`, `docker-compose/`, `keycloak/`, de perf-taken, het opstartpad van backend en
  frontend en `performance.yml`: dezelfde stack als de nachtelijke run, de seed en één k6-smoke (BFF-login en
  één GraphQL-aanroep als `burger-001`). Een PR die de perf-stack breekt faalt zo in de PR.
  Dit is bewust niet `_smoke-stack.yml`: die start de quickstart-compose, zonder perf-overlay, perf-seed en
  BRP-perfdata. Hergebruik had dat script voor twee doelen moeten parametriseren; nu delen de PR-job en de
  nachtelijke run de mise-taken. De prijs is een tweede build van backend en frontend uit de bron in de PR.

Een waarschuwing is een signaal, geen oordeel: kijk of hij de volgende nacht terugkomt voordat je zoekt.
Komt hij terug, bisect dan op de commits sinds de laatste groene nacht en gebruik tracing (hieronder) voor
het waarom.

## Tracing aanzetten

Voor de vraag *waarom* iets traag is, draai je de stack met de OpenTelemetry Java-agent en Tempo:

```shell
mise run perf:stack-up-tracing
```

De agent zit alleen in de perf-overlay, niet in het release-artefact. Meet met tracing aan nooit een
baseline: de agent vertraagt de backend.
