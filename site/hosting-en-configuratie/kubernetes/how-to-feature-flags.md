---
description: Stappen om feature flags per tenant in het flagbestand van de release te zetten, de rolling update te volgen en het inlezen in de pods te testen.
---

# How-to: feature flags per tenant in Kubernetes

*Diátaxis: how-to.* Het flagbestand van een tenant (of cel) staat als ConfigMap in de release, en een wijziging komt bij de pods via een rolling update.
Er is geen hot reload en geen aparte flag-server ([ADR 0014](../../development/adr/0014-feature-flags-via-openfeature.md), [ADR 0020](../../development/adr/0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md)).
Welke flags er zijn staat in de [feature flags-referentie](../feature-flags.md); het formaat en de evaluatiecontext in de
[deployment guide](../deployment-guide.md#feature-flags).

## Het flagbestand instellen

Zet de flags als YAML onder `backend.featureFlags` (flagd-formaat) en geef de release zijn omgeving mee. De attribuut `tenant` in de evaluatiecontext is de OIN van de tenant van elk request (uit de host), dus targeting schrijf je op de OIN:

```yaml
backend:
  featureFlagContext:
    environment: productie
  featureFlags:
    flags:
      permission.berichten.enabled:
        state: ENABLED
        variants: { "on": true, "off": false }
        defaultVariant: "on"
      ops.frontend.message-count:
        state: ENABLED
        variants: { "on": true, "off": false }
        defaultVariant: "off"
        targeting:
          if:
            - "==": [{ var: tenant }, "00000099000000000001"]
            - "on"
            - "off"
```

Wat de chart ervan maakt:

| Onderdeel | Inhoud |
|---|---|
| ConfigMap `<release>-nl-portal-flags` | Het bestand `nl-portal.flagd.json`, als JSON uit je values. |
| Volume `flags` | De ConfigMap, als map gemount op `/etc/nl-portal/flags` (alleen lezen, **geen `subPath`**). |
| `NLPORTAL_FEATUREFLAGS_FILE` | Wijst naar `/etc/nl-portal/flags/nl-portal.flagd.json`. |
| `NLPORTAL_FEATUREFLAGS_CONTEXT_ENVIRONMENT` | Uit `backend.featureFlagContext.environment`; het attribuut `environment` voor targetingregels. Een `tenant` zet je niet in de chart: die is de OIN van het request (chart 0.2.0). |
| Annotatie `checksum/flags` | Hash van `backend.featureFlags` op de pod-template: een wijziging herstart de pods één voor één. |

Zonder `backend.featureFlags` maakt de chart geen ConfigMap en geldt het meegeleverde bestand: alles uit. Een flag die in je bestand ontbreekt, is uit; een
permission-flag valt bij twijfel altijd terug op uit.

Een kapot flagbestand laat de uitrol niet ongemerkt slagen (chart 0.12.0): de chart weigert te renderen bij een `state` die geen `ENABLED` of `DISABLED` is, een flag zonder of met lege `variants`, een flag zonder `defaultVariant`
en een `defaultVariant` die niet in `variants` staat, met de naam van de flag in de melding. Zonder die controle start de pod, wordt hij ready en negeert de provider de flag met alleen een `WARN Invalid flag configuration` in de log.
De controle zit bewust in de render en niet in de readiness: een readiness die faalt zou bij een noodrem juist de rollout blokkeren (#630). Een metric of alert op die logregel hoort bij #174. De flagbestanden in deze repo
bewaakt `mise run flags:check` met dezelfde regels. De chart en die controle weigeren ook een onbekende sleutel bij een flag (de typefout `targetting` valt dan niet stil weg) en een onbekende topsleutel.

`defaultVariant: null` weigert de chart bewust, hoewel flagd het toestaat (de code-default bepaalt dan het resultaat): we willen per flag een expliciete variant, zodat het flagbestand zelf zegt wat de flag doet.
Dat kan nog zonder overgangsperiode, tot en met de release van 1.0.0. Daarna geldt voor de Helm-values de deprecation-periode van [ADR 0036](../../development/adr/0036-compatibiliteitsbelofte-vanaf-1-0.md).

::: warning Zet `on` en `off` als variantnaam tussen quotes
YAML 1.1 leest een kale `on` of `off` als boolean. Schrijf `variants: { "on": true, "off": false }` en `defaultVariant: "on"`, zoals in het voorbeeld hierboven; anders wordt de sleutel `true` en vindt de chart de `defaultVariant` niet in `variants`.
:::

Eén release bedient één of meer tenants; het flagbestand van de release bevat per tenant de targeting op de OIN.

## Een wijziging uitrollen

1. Pas `backend.featureFlags` aan in de values van de tenant (in jullie GitOps-repo, via een pull request).
2. Laat Argo CD of `helm upgrade` de release bijwerken. De ConfigMap verandert, `checksum/flags` verandert, en de Deployment start nieuwe pods.
3. De readiness-probe bewaakt dat de nieuwe pods gezond zijn voordat de oude verdwijnen.

Reken niet op herladen zonder herstart. De backend controleert het bestand wel periodiek (`NLPORTAL_FEATUREFLAGS_POLLINTERVALMS`), maar Kubernetes zet een gewijzigde
ConfigMap pas na enige tijd in de pod en NL Portal belooft dit gedrag niet.

::: warning Mount nooit met `subPath`
Een ConfigMap die met `subPath` is gemount, wordt nooit bijgewerkt in een draaiende pod. De chart mount de map zelf; doe je het bestand via `extraVolumeMounts`
anders, gebruik dan ook geen `subPath`. Een flagwijziging blijft daarmee via de rolling update werken.
:::

## Testplan voor devops: tonen dat het flagbestand in k8s wordt ingelezen

Doel: aantonen dat (1) de flags uit de ConfigMap daadwerkelijk in de pod aankomen, (2) een wijziging een rolling update geeft en (3) je ziet wat er
gebeurt bij een fout in het bestand. Je hebt `kubectl`, `helm` en toegang tot een testnamespace nodig.
De namen hieronder gaan uit van release `nl-portal`; pas ze aan.

**Voorbereiding.** Installeer de release met `ops.frontend.message-count` uit (`defaultVariant: "off"`) en **zonder** targetingregel; die voeg je pas in stap 8 toe.
Een targetingregel die past op de tenant van het request wint van `defaultVariant`: met de regel uit het voorbeeld hierboven staat de flag meteen aan voor de tenant met die OIN.
Bepaal daarna de backendpod en de naam van de Deployment:

```shell
NS=nl-portal-test
kubectl -n $NS get deploy,cm | grep -E 'backend|flags'
kubectl -n $NS port-forward deploy/nl-portal-backend 8080:8080
```

| # | Stap | Verwacht resultaat |
|---|---|---|
| 1 | `kubectl -n $NS get cm nl-portal-flags -o jsonpath='{.data.nl-portal\.flagd\.json}'` | Het flagbestand uit je values, met `ops.frontend.message-count` op `off`. |
| 2 | `kubectl -n $NS exec deploy/nl-portal-backend -- cat /etc/nl-portal/flags/nl-portal.flagd.json` | Dezelfde inhoud: het bestand ligt in de pod. |
| 3 | `kubectl -n $NS get deploy nl-portal-backend -o jsonpath='{.spec.template.metadata.annotations.checksum/flags}'` | Een hash; noteer hem. |
| 4 | `curl -s localhost:8080/api/public/frontend` | In `toggles` staat `messageCountEnabled` op `false`. |
| 5 | Zet in je values `ops.frontend.message-count` op `defaultVariant: "on"` en voer `helm upgrade` uit. Volg met `kubectl -n $NS rollout status deploy/nl-portal-backend`. | Een rolling update: nieuwe pods starten één voor één, de rollout slaagt. |
| 6 | Herhaal stap 3. | De hash is veranderd. |
| 7 | Zet de port-forward opnieuw op en herhaal stap 4. | `messageCountEnabled` staat op `true`. |
| 8 | Test targeting: laat `message-count` op `defaultVariant: "off"` en voeg de targetingregel uit het voorbeeld toe, met een andere OIN dan die van de tenant waarmee je `curl`t, upgrade en herhaal stap 4. | `messageCountEnabled` staat op `false`: de regel past niet op deze tenant. Zet je de OIN in de regel op die van je tenant, dan staat hij na de volgende upgrade op `true`. |
| 9 | Zet in de ConfigMap een kapot bestand, bijvoorbeeld een flag met `state: BAD` en zonder `variants`, upgrade en volg de rollout en de log van de nieuwe pod. | De rollout slaagt en de pod wordt ready. De log toont `Invalid flag configuration` (WARN) en de flag telt als afwezig: stap 4 geeft `false`. Zie de noot hieronder. |
| 10 | Draai terug: `helm rollback nl-portal` en herhaal stap 4. | `messageCountEnabled` staat op de waarde van vóór stap 9. |


**Terugkoppeling.** Wijkt iets af van de verwachting, dan is dat een fout in deze pagina of in de chart: meld het als issue, zodat de tekst wordt gecorrigeerd. Dit
plan toont het inlezen en de rolling update; metrics en de flagcatalogus vallen erbuiten (zie [#174](https://github.com/pinkroccade/nl-portal/issues/174)).

::: warning Een kapot flagbestand stopt de rollout niet
Gemeten op kind (stap 9): de pod start en wordt ready, de provider logt een waarschuwing en de kapotte flag valt terug op de standaard in de code. Een
permission-flag staat dan uit (fail-closed), een ops-flag op zijn code-default. De readiness-probe merkt niets. Controleer een flagwijziging daarom vóór de merge
en zoek na de uitrol in de log van de nieuwe pod naar `Invalid flag configuration`. Een geautomatiseerde controle volgt in
[#630](https://github.com/pinkroccade/nl-portal/issues/630).
:::
