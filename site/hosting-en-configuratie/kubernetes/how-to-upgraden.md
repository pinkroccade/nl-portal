---
description: Stappen om een nieuwe chartversie over te nemen, met de volgorde over omgevingen, de punten Toevoegen, Wijzigen en Opruimen en de validatie van de values.
---

# How-to: upgraden naar een nieuwe chartversie

*Diátaxis: how-to.*

## Wanneer neem je een nieuwe chart over?

- **App-release met config-wijziging** (nieuwe env-variabele, flag, secret of tenantveld): de release-notes noemen een `requiredChartVersion`. Neem minimaal die chartversie over bij de uitrol van die app-versie. Een chart die te oud is, hoort te falen in je pipeline (`helm lint --strict` tegen het schema van die versie).
- **Alleen een chartwijziging** (hardening, labels): neem hem op je vaste onderhoudsritme over.
- Lees altijd de changelog van elke chartversie tussen je huidige en de nieuwe versie, niet alleen de laatste.

## Wat doe je per upgrade?

Elke chartversie die de values of het schema wijzigt, en elke app-release, heeft drie labels: **Toevoegen:**, **Wijzigen:** en **Opruimen:**. Het schema weigert verwijderde sleutels in de geschematiseerde delen van de values (bijvoorbeeld `backend.modules.*` en `backend.featureFlagContext`), dus een vergeten opruimstap valt daar bij `helm lint --strict` op. Sleutels onder open objecten, zoals `backend.extraEnv`, weigert het schema niet: de notitie noemt ze expliciet. Wat buiten de values valt (secrets in Vault, gateway-regels en clientcertificaten, Keycloak-clients en redirect-URI's, verlopen flags) controleert geen tool: de notitie zegt wie het doet. Het app-team levert de lijst, het cloud team voert hem uit en vinkt hem af in het upgrade-ticket.

## Bijzondere upgrades

### Gemeentecode voor afval (#1042)

Een tenantbestand met de koppeling `afval` of het blok `modules.afval` zonder `gemeentecode` laat de backend niet starten, voor alle tenants: de tenantvalidatie weigert het bestand (`GEMEENTECODE_ONTBREEKT`). Zet vóór de uitrol in elk tenantbestand met afval de viercijferige CBS-code van de gemeente, tussen aanhalingstekens:

```yaml
gemeentecode: "0518"
```

De waarde komt nooit uit `base.yaml`. Een onjuiste code start wel, maar weigert elke burger met `AFVAL_GEEN_ADRES`, omdat de gemeente van inschrijving uit de BRP er exact mee moet overeenkomen. Zie [Afval (Diftar)](../../architectuur/integraties/afval.md).

## Volgorde over omgevingen

1. Rol de upgrade eerst uit op test of acceptatie. Controleer `helm lint --strict` en `GET /actuator/modulestatus`.
2. Rol daarna uit naar productie.
3. Voer een *Opruimen*-punt dat iets intrekt (secret, client, gateway-regel) in productie pas uit nadat de nieuwe versie daar draait. Zo blijft een rollback naar de vorige versie mogelijk.

## Stappen

1. Lees de wijzigingen van de nieuwe chartversie in de [CHANGELOG](https://github.com/pinkroccade/nl-portal/blob/main/helm/nl-portal/CHANGELOG.md) en de appversie in de release-notes.
2. Verifieer de handtekening van de nieuwe versie ([de handtekening verifiëren](./how-to-handtekening-verifieren.md)).
3. De chart gebruikt standaard de `appVersion` (de laatst gepromoveerde release) als image-tag, dus een nieuwe chartversie rolt die release uit. Zet voor een vaste uitrol een `image.digest`, of voor een build vóór de release `image.tag: <versie>-<sha>`; beide in je eigen values, zonder nieuwe chart.
4. Valideer je values tegen het schema van de nieuwe versie:

   ```shell
   helm pull oci://ghcr.io/pinkroccade/charts/nl-portal --version <nieuw> --untar
   helm lint --strict ./nl-portal -f values.yaml
   ```

5. Draai `helm upgrade` (of laat Argo CD syncen). De Deployments gebruiken een rolling update; de readiness-probe op de management-poort bepaalt wanneer een pod
   verkeer krijgt.
6. Controleer `GET /actuator/modulestatus` op de beheerpoort als je `backend.beheer` hebt aangezet.

**Upgraden naar chart 0.7.0 (#796).** Zet eerst de sessiesleutel in het Secret van `backend.existingSecret` ([Sessiesleutel van de cel](../deployment-guide.md#sessiesleutel-van-de-cel)); zonder sleutel start de backend buiten ontwikkeling niet.
Bij deze uitrol vervallen de bestaande sessies in Redis (ze stonden nog leesbaar opgeslagen): burgers moeten eenmalig opnieuw inloggen. Plan de uitrol daarop en kondig het aan.

Een breaking wijziging in de values is een major-bump van de chart, met een upgrade-notitie in de changelog. Een wijziging van de tenantbestanden, flags of
omgevingsconfiguratie herstart de pods automatisch (checksum-annotaties). Na een rotatie van een Secret verhoog je `backend.secretVersion`
([Secrets uit Vault via ESO](./how-to-secrets-eso.md#na-een-rotatie)).
