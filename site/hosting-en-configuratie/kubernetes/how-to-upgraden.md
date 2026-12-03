# How-to: upgraden naar een nieuwe chartversie

*Diátaxis: how-to.*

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
