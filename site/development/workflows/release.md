# How-to: een release maken

*Diátaxis: how-to.* Promoveer een geteste build tot release: tags `x.y.z`, `x.y`, `x` en `latest`, handtekening, SBOM-attestatie en GitHub Release.
Hoe het in elkaar zit staat in de [uitleg](./release-uitleg.md); alle namen, invoer en tags in de [referentie](./release-referentie.md).

Dit gaat over het uitbrengen van een versie; een versie uitrollen staat in [de deployment guide](../../hosting-en-configuratie/deployment-guide.md).

Je bouwt niets: elke merge op `main` heeft al een geteste build opgeleverd. Een release kiest een van die builds.

## Voor je begint

- Je mag `promote.yml` starten en de `release`-environment goedkeuren (of een andere goedkeurder is bereikbaar).
- `gh` is ingelogd op de repository `pinkroccade/nl-portal`.

## Stappen

1. **Controleer de build die je wilt promoveren.** De nieuwste groene build op `main`:

   ```shell
   gh run list --workflow build-once.yml --branch main --event push --status success --limit 5
   ```

   De bovenste regel is de standaardkeuze. Open die run: de job summary toont de build-tag en de digest per image. Staat er geen
   groene run voor de commit die je zoekt, dan is die commit niet te promoveren.
2. **Kies de versie.** De versie volgt uit de tags: de build-tag `<versie>-<sha>` bevat al de volgende versie uit de Conventional Commits
   sinds de laatste `x.y.z`-tag (vanaf 1.0: `feat` minor; `fix`, `refactor` en `perf` patch; breaking major). Zolang de laatste tag nog onder 1.0 zit (major 0), geldt een
   verschoven regel: breaking minor; `feat`, `fix`, `refactor` en `perf` patch. Zo komt 1.0.0 nooit vanzelf: die versie kies je bewust met
   `-f version=1.0.0`; daarna geldt zuivere SemVer. De changelog toont een breaking change ook onder 1.0 als breaking. Zonder tag telt de
   afleiding vanaf `0.0.0`. Wil je een andere versie, geef die dan mee met `-f version=x.y.z`. Wat de afleiding oplevert, zie je met:

   ```shell
   node scripts/versie-uit-tags.mjs volgende
   ```
3. **Start de promotie** vanaf `main`:

   ```shell
   gh workflow run promote.yml --ref main
   ```

   Een bepaalde build in plaats van de nieuwste: voeg `-f build=<commit-sha of build-tag>` toe. De GitHub Release krijgt de changelog-sectie
   van die versie; een bot-PR (`chore(release): changelog x.y.z`) zet dezelfde sectie in `CHANGELOG.md` op `main` en merget zichzelf zodra
   `ci-required` groen is.
4. **Keur de `release`-environment goed.** Open de run (`gh run list --workflow promote.yml --limit 1`), kies Review deployments en keur goed.
   Pas daarna retagt, ondertekent en publiceert de workflow.
5. **Controleer het resultaat.** Wacht tot de run groen is (`gh run watch`) en controleer beide images: `nl-portal-backend` en
   `nl-portal-frontend`. Dit is alleen een controle; er hoeft niets ingesteld te worden, de workflow heeft de tags en de handtekening al gezet.

   Controleer eerst de GitHub Release (dit commando hoef je maar een keer te draaien):

   ```shell
   gh release view 0.1.0
   ```

   Controleer het backend-image:

   ```shell
   docker buildx imagetools inspect ghcr.io/pinkroccade/nl-portal-backend:0.1.0 --format '{{.Manifest.Digest}}'
   cosign verify ghcr.io/pinkroccade/nl-portal-backend:0.1.0 \
     --certificate-identity https://github.com/pinkroccade/nl-portal/.github/workflows/promote.yml@refs/heads/main \
     --certificate-oidc-issuer https://token.actions.githubusercontent.com
   ```

   Controleer het frontend-image, met dezelfde `--certificate-identity` en `--certificate-oidc-issuer`:

   ```shell
   docker buildx imagetools inspect ghcr.io/pinkroccade/nl-portal-frontend:0.1.0 --format '{{.Manifest.Digest}}'
   cosign verify ghcr.io/pinkroccade/nl-portal-frontend:0.1.0 \
     --certificate-identity https://github.com/pinkroccade/nl-portal/.github/workflows/promote.yml@refs/heads/main \
     --certificate-oidc-issuer https://token.actions.githubusercontent.com
   ```

   De digest van elk image moet gelijk zijn aan die van het betreffende image in de job summary van de build: de backend-digest aan
   die van `nl-portal-backend`, de frontend-digest aan die van `nl-portal-frontend`.

## Een oudere build promoveren

Gebruik stap 3 met `-f build=<commit-sha of build-tag>` en de versie die de release moet krijgen. `x.y`, `x` en `latest` schuiven alleen
vooruit: promoveer je een oudere patch, dan blijven die tags staan en krijgt alleen `x.y.z` (en eventueel `x.y`) de nieuwe digest.
De GitHub Release krijgt dan ook niet de vlag Latest.

## Een bugfix of security-patch uitbrengen

Er is geen apart hotfix-pad en geen onderhoudsbranch. Een fix volgt hetzelfde pad als elke andere wijziging:

1. Merge de fix via een pull request naar `main`. Dezelfde poorten gelden (tests, smoke-test, image-scan).
2. Wacht tot `Build once` op de merge groen is.
3. Promoveer die build zoals onder [Stappen](#stappen). Een `fix` geeft een patchversie.

Verwijs bij een security-fix in de commit naar de kwetsbaarheid (zie [CONTRIBUTING.md](https://github.com/pinkroccade/nl-portal/blob/main/CONTRIBUTING.md)).

## Als het misgaat

- **De run faalt vóór het retaggen** (geen groene build gevonden, handtekening klopt niet): er is niets veranderd. Los de oorzaak op en start opnieuw.
- **De run faalt halverwege:** start dezelfde promotie opnieuw. Dat is veilig: dezelfde digest krijgt dezelfde tags, en een bestaande Release wordt overgeslagen.
- **"x.y.z is onveranderlijk":** die versie staat al op een andere digest. Kies een nieuwe versie; een gepubliceerde `x.y.z` is niet te verplaatsen.
- **Een slechte release terugdraaien** is geen pijplijnstap: zet de uitrol (ArgoCD) terug naar de vorige `x.y.z`. `latest` schuift nooit terug.

## Helm-chart

De Helm-chart heeft een eigen versie (`version` in `helm/nl-portal/Chart.yaml`) en een eigen release, los van de app-release. Die loopt via de
workflow `publish-helm-chart.yml`: een versiebump van de chart op `main` publiceert de chart, net als een tag `chart-nl-portal-<versie>`. Een
chartversie die al in het register staat, wordt niet opnieuw gepubliceerd. De GitHub Release heet `NL Portal Pink edition Helm chart <versie>`
en bevat de notes van die chartversie. De wijzigingen per chartversie staan in de
[changelog van de chart](https://github.com/pinkroccade/nl-portal/blob/main/helm/nl-portal/CHANGELOG.md).
