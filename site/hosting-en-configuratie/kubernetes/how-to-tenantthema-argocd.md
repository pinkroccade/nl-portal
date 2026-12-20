---
description: Stappen om het tenantbestand met thema en footer in de eigen configuratierepository te zetten, via Argo CD als ConfigMap te koppelen en de pods te herstarten.
---

# How-to: het tenantbestand met thema in de eigen configuratierepository, via Argo CD

*Diátaxis: how-to.* Een gemeente houdt haar tenantbestand (`<oin>.yaml`, met het blok `thema` en eventueel `thema.footer`) in de eigen
configuratierepository. Argo CD zet dat bestand als bestaande ConfigMap in de release, en een wijziging loopt via een pull request.
De voorbeelden gebruiken `gemeente.example` en een OIN als placeholder; vervang die door de eigen waarden.

Het tenantbestand bevat geen geheimen, alleen namen van geheimen. Het hoort daarom gewoon in Git, niet in een secret store.
Welke velden het bestand heeft, staat in [Tenantbestand, flag en secret store](../tenantbestand-flag-en-secret-store.md). Het thema en de footerlinks
staan in [Eigen vormgeving](../../gebruik-en-inrichting/eigen-vormgeving.md).

## Hoe de chart het tenantbestand leest

De chart mount de tenantbestanden als map op `/etc/nl-portal/tenants` (read-only). De bron is een ConfigMap met één sleutel per bestand: `base.yaml` (optioneel) en `<oin>.yaml`
per tenant. Je kunt die ConfigMap op twee manieren krijgen:

- **Inline**: de chart maakt zelf een ConfigMap `<fullname>-tenants` (de fullname volgt uit de release), met de inhoud uit `tenancy.tenants`. Die inhoud staat dan in je values.
- **Bestaand**: je zet `tenancy.existingConfigMap` op de naam van een ConfigMap die je zelf beheert. De chart maakt dan geen ConfigMap en laat `tenancy.tenants` leeg.

Voor een gemeente met een eigen configuratierepository is de tweede route de gebruikelijke. Dit volgt de chart in `helm/nl-portal/`
(`templates/configmap-tenants.yaml`, `templates/_helpers.tpl` en `templates/deployment-backend.yaml`). De namen van de values komen uit
`helm/nl-portal/values.yaml`, sectie `tenancy`. De [values-referentie](./referentie-values.md) beschrijft `tenancy` nog niet; daar is deze pagina de bron.

## 1. Het tenantbestand in de configuratierepository

Een mogelijke indeling van de repository (de structuur is aan jullie, zolang de bestandsnamen kloppen):

```text
gemeente-configuratie/
└── nl-portal/
    └── tenants/
        ├── base.yaml                  # optioneel: de gedeelde basis van de omgeving
        └── 00000099000000000001.yaml  # één bestand per tenant, de naam is de OIN
```

Een tenantbestand met thema en footer (verkort; de koppelingen en modules staan in de [opbouw van het tenantbestand](../tenantbestand-flag-en-secret-store.md)):

```yaml
oin: "00000099000000000001"   # altijd tussen aanhalingstekens
naam: Gemeente Voorbeeld
omgevingstype: productie
domeinen: [portaal.gemeente.example]
thema:
    titel: Mijn Gemeente
    stijl: ":root { --nlportal-header-bar-background-color: #03801f; }"
    footer:
        privacy: https://gemeente.example/privacy
        toegankelijkheid: https://gemeente.example/toegankelijkheid
        telefoon: "tel:+31701234567"
        contactformulier: https://gemeente.example/contact
```

Let op de regels die de backend bij het opstarten controleert: een footerlink is een `https://`-URL zonder spaties, `telefoon` is een `tel:`-link. Een andere waarde
laat het laden van het tenantbestand mislukken (code `ONGELDIGE_WAARDE`, pad `thema.footer.<sleutel>`).

Controleer het bestand voordat je het in een pull request zet. De validator is dezelfde code als de opstartcontrole:

```shell
# in de repository van NL Portal: bouw de validator
mise run backend:tenant-validator
# in de eigen repository: draai hem op de map met tenantbestanden
java -jar nl-portal-tenant-validator.jar nl-portal/tenants
```

Exitcode 0 is geldig, 1 ongeldig en 2 verkeerd gebruik. Zet je modules aan die niet in de chart of de validator zitten, dan voeg je hun jars toe met `java -cp` (zie [de tenantbestand-pagina](../tenantbestand-flag-en-secret-store.md#validator-en-controles)).
Met `--sleutelmap=<map>` controleert de validator ook de clientsleutels. Die staan niet in deze repository: zie [secrets via ESO](./how-to-secrets-eso.md). Met `--assetmap=<map>` controleert hij ook de logo- en faviconbestanden.

## 2. De ConfigMap

De ConfigMap heeft een sleutel per bestand. Hij bevat geen geheimen en mag dus in Git staan.

```yaml
apiVersion: v1
kind: ConfigMap
metadata:
  name: gemeente-portaal-tenants   # de naam die je in tenancy.existingConfigMap zet
  namespace: nl-portal             # de namespace van de release
  annotations:
    argocd.argoproj.io/sync-wave: "-1"   # eerst de ConfigMap, dan de release
data:
  "00000099000000000001.yaml": |
    oin: "00000099000000000001"
    naam: Gemeente Voorbeeld
    # ... de rest van het bestand, zoals in stap 1
```

Het bestand maak je niet met de hand als je het uit de map `tenants/` genereert. Een generator van je gitops-tooling (bijvoorbeeld een ConfigMap-generator
die van bestanden een ConfigMap maakt) kan de naam met een hash-achtervoegsel laten maken. In dat geval moet `tenancy.existingConfigMap` de
precieze gegenereerde naam noemen, of je zet de generator op een vaste naam. Dit is een algemene eigenschap van zulke generators; NL Portal bevat er
geen en deze how-to is er niet op getest.

## 3. De release koppelen via Argo CD

In de `Application` van de release zet je de naam van de ConfigMap en laat je `tenancy.tenants` leeg (de standaard is `{}`):

```yaml
spec:
  source:
    helm:
      valuesObject:
        tenancy:
          existingConfigMap: gemeente-portaal-tenants
          # tenancy.tenants niet zetten: de ConfigMap komt van de eigen repository
          keys:
            - oin: "00000099000000000001"
              existingSecret: nl-portal-key-00000099000000000001
              key: clientsleutel.jwk.json
```

De volledige `Application` staat in [Installeren met helm install of Argo CD](./how-to-installeren.md#een-argo-cd-application). De ConfigMap moet er zijn voordat de
Deployment start. De annotatie `argocd.argoproj.io/sync-wave` in stap 2 zorgt dat Argo CD hem eerst aanmaakt. Zet je de ConfigMap in een eigen
`Application`, dan moet die vóór de release synchroniseren.

De clientsleutel per tenant (`tenancy.keys`) is een apart onderwerp: zie [secrets via ESO](./how-to-secrets-eso.md).

## 4. Een wijziging via een pull request

1. Maak een branch in de configuratierepository en pas het tenantbestand aan, bijvoorbeeld het thema of een footerlink.
2. Draai de validator (stap 1) en laat de CI van de configuratierepository dezelfde controle doen.
3. Open een pull request. Een wijziging van het tenantbestand raakt de productie van de tenant en vraagt een tweede paar ogen: ADR 0021 noemt
   goedkeuring door een tweede persoon als eis van BIO 8.32.01, met Git en de gitops-uitrol als administratie.
4. Na de merge synchroniseert Argo CD de ConfigMap en de release. De pods herstarten via de stap hieronder.

Een wijziging in de ConfigMap die niet tot een herstart leidt, is een fout (zie stap 5).

## 5. Pods herstarten: de checksum-annotatie

Het uitgangspunt is ADR 0016 en ADR 0021: er is geen hot reload. Een wijziging in het tenantbestand wordt pas actief na een rolling restart, en de
backend leest het bestand bij het opstarten. De chart zorgt voor die herstart met een checksum-annotatie op de pod-template, maar alleen als de chart de inhoud zelf
rendert.

- **Met `tenancy.tenants` (inline)**: de chart zet de annotatie `checksum/tenants` op de pod-template, met een hash van `tenancy.tenants`. Een wijziging
  van de inhoud verandert de hash en dus de pod-template. Kubernetes start dan een rolling update.
- **Met `tenancy.existingConfigMap`**: de chart zet **geen** `checksum/tenants`, want die annotatie wordt alleen gerenderd als `tenancy.tenants` gezet is.
  Een wijziging in de ConfigMap verandert de pod-template niet, dus de pods herstarten **niet** vanzelf. De bestanden in de pod worden wel bijgewerkt, maar de backend leest ze pas na een herstart.

Voor de bestaande ConfigMap is de herstart dus een eigen verantwoordelijkheid. Twee mogelijkheden:

- **Een versie-annotatie in dezelfde pull request.** Zet een waarde in `backend.podAnnotations` die je bij elke tenantwijziging ophoogt. Die wijziging
  verandert de pod-template en start de rolling update:

  ```yaml
  backend:
    podAnnotations:
      gemeente.example/tenantbestand-versie: "4"   # ophogen bij elke wijziging van de tenantbestanden
  ```

- **Inline werken.** Zet de tenantbestanden in `tenancy.tenants`; de chart rekent dan zelf de checksum uit. Dat maakt de values groter, en de
  tenantinhoud staat dan in de GitOps-values in plaats van in een aparte ConfigMap.

Controleer na de synchronisatie dat er een rolling update is geweest. Bij een release met de naam `nl-portal` heet de Deployment van de backend `nl-portal-backend`
(zie [how-to feature flags](./how-to-feature-flags.md#een-wijziging-uitrollen)):

```shell
kubectl -n nl-portal rollout status deployment/nl-portal-backend
kubectl -n nl-portal exec deploy/nl-portal-backend -- ls /etc/nl-portal/tenants
```

Een tenantbestand dat de validatie bij het opstarten niet haalt, laat de nieuwe pods niet ready worden. De oude pods blijven dan draaien. Een onvolledige tenant start dus niet, en de
oude versie blijft actief tot de fout is hersteld.

## Logo uit een ConfigMap

Een logo of favicon kan een bestand uit een eigen ConfigMap zijn in plaats van een `data:`-URI in het tenantbestand (zie [Logo en favicon uit de assetmap](../../gebruik-en-inrichting/eigen-vormgeving.md#logo-en-favicon-uit-de-assetmap) voor de eisen). De chart heeft hiervoor geen eigen values; je gebruikt de bestaande `backend.extraEnv`, `backend.extraVolumes` en `backend.extraVolumeMounts`.

Maak een ConfigMap per gemeente. Een SVG staat als tekst in `data`; een PNG, JPEG of WebP hoort in `binaryData` (base64). De ConfigMap is begrensd op 1 MiB; een logo van 17 KB past ruim.

```yaml
apiVersion: v1
kind: ConfigMap
metadata:
  name: gemeente-portaal-assets   # de naam die je in backend.extraVolumes zet
  namespace: nl-portal
  annotations:
    argocd.argoproj.io/sync-wave: "-1"   # eerst de ConfigMap, dan de release
data:
  logo.svg: |
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect width="10" height="10" fill="#03801f"/></svg>
binaryData:
  favicon.png: <base64 van favicon.png>
```

Zet in het tenantbestand `thema.logo: /api/public/tenant-assets/logo.svg` (en eventueel `thema.favicon` naar `favicon.png`; de frontend zet die op het tabblad, zonder favicon blijft de standaardfavicon). Koppel de ConfigMap in de Helm-values, met de assetmap als omgevingsvariabele en één mount per tenant, met de OIN in het pad:

```yaml
backend:
  extraEnv:
    - name: NL_PORTAL_ASSETMAP
      value: /etc/nl-portal/assets
  extraVolumes:
    - name: tenant-assets
      configMap:
        name: gemeente-portaal-assets
  extraVolumeMounts:
    - name: tenant-assets
      mountPath: /etc/nl-portal/assets/00000099000000000001   # <assetmap>/<oin>
      readOnly: true
```

Let op:

- De ConfigMap moet er zijn voordat de backend start. Een ontbrekend bestand (`ASSET_ONTBREEKT`) of een ongeldig of te groot bestand (`ASSET_ONGELDIG`) weigert het opstarten. Controleer vooraf met de validator: `java -jar nl-portal-tenant-validator.jar nl-portal/tenants --assetmap=<map>`.
- Een nieuwe inhoud onder dezelfde bestandsnaam is na de synchronisatie van de ConfigMap direct zichtbaar, omdat de backend het bestand per verzoek leest. Een andere bestandsnaam in het tenantbestand is een wijziging van het tenantbestand en vraagt daarom een herstart; zet dan de versie-annotatie uit stap 5 op.

## Wat de chart wel en niet controleert

- De chart rendert de inhoud van een bestaande ConfigMap niet en leest hem niet (geen `lookup`). Een ontbrekende ConfigMap of een onjuiste naam
  laat de pods niet starten; de fout zie je in de events van de pod.
- De inhoud van het tenantbestand (inclusief de footerlinks) controleert de backend bij het opstarten, niet de chart. Met de validator in je eigen CI vang je de fout eerder.
- Een wijziging die de chart niet als annotatie ziet, geeft geen herstart. Zie stap 5.

## Zie ook

- [Tenantbestand, flag en secret store](../tenantbestand-flag-en-secret-store.md): de opbouw van het tenantbestand en de drie lagen.
- [Eigen vormgeving](../../gebruik-en-inrichting/eigen-vormgeving.md): het thema en de footerlinks.
- [Installeren met helm install of Argo CD](./how-to-installeren.md): de `Application` en de tenantbestanden in de chart.
- [Secrets via ESO](./how-to-secrets-eso.md): de clientsleutels en de geheimen.
- `helm/nl-portal/values.yaml`: `tenancy.*` en `backend.podAnnotations`, de bron voor de namen op deze pagina.
- [ADR 0016](../../development/adr/0016-stateless-configuratie-en-thema-via-bestanden.md) en [ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md).
