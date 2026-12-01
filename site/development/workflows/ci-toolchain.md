# CI-toolchain: tools, cache en ratelimits

Hoe de CI aan zijn tools komt, en welke afspraken voorkomen dat een job struikelt over een download in
plaats van over de code.

## Het probleem dat deze opzet oplost

Tot [#703](https://github.com/pinkroccade/nl-portal/issues/703) stonden alle tools in de globale
`[tools]` van `mise.toml`. Elke job die `mise run` of `mise exec` draaide, resolvete daardoor de hele
set — ook de tools die die job niet gebruikt. De downloads gingen bovendien ongeauthenticeerd naar
github.com, want het token van `mise-action` gold alleen binnen die ene stap. Op gedeelde runner-IP's
leverde dat ratelimits op, en een foutpagina in plaats van een tarball leest mise als een checksum- of
handtekeningfout. Gevolg: een job die alleen node nodig had, viel om op `helm-docs`.

## De afspraken

**1. Een tool hoort bij een taak, niet bij de repo.** In `mise.toml` staan onder `[tools]` alleen `pnpm`
en `java`: wat vrijwel elke taak nodig heeft. De rest declareert de taak die hem gebruikt:

```toml
[vars]
gitleaks = "8.30.1"

[tasks."security:secrets-scan"]
tools = { gitleaks = "{{vars.gitleaks}}" }
run = "gitleaks detect ..."
```

Een bestandstaak onder `mise-tasks/` doet hetzelfde in zijn kop:

```bash
#MISE tools={ helm = "{{vars.helm}}", kubeconform = "{{vars.kubeconform}}" }
```

De versie staat één keer in `[vars]`, zodat hij niet uiteenloopt tussen taken die dezelfde tool
gebruiken. Voeg je een tool toe, zet hem dan in `[vars]` en op de taak — niet in `[tools]`.

De prijs is bewust betaald: een tool toevoegen of verplaatsen raakt nu `[vars]` én elke taak die hem
gebruikt (`tools = { k6 = … }` staat zeven keer, `grype` vier keer). Dat is meer plaatsen dan één
globale lijst, maar het is wat de blast radius van een kapotte upstream-release tot één domein beperkt.

**2. Een CI-stap roept een taak aan, geen binary.** `run: gitleaks detect ...` werkt alleen als die tool
globaal geïnstalleerd staat, en dwingt dus precies af wat we kwijt wilden. Elke stap draait
`mise run <taak>`; bestaat er geen taak, maak er een.

**3. Elke workflow zet mise op via `.github/actions/setup-mise`.** Die composite-action wikkelt
`jdx/mise-action` met de instellingen die ertoe doen:

| Instelling | Waarom |
|---|---|
| `persist_github_token: true` | Zonder dit geldt het token alleen in de mise-stap zelf, en halen latere `mise run`-stappen hun tools anoniem op. Dit is de ratelimit-oorzaak. |
| `cache_save_post: true` | Taken installeren hun eigen tools, dus pas na afloop van de job staat vast wat nodig was. Zonder dit bewaart de cache alleen wat `install_args` installeerde. |
| `cache_*_retry_budget: 60s` | GitHub beantwoordt cachverkeer onder druk met een 429; wachten is goedkoper dan opnieuw downloaden. |

Geef `install: false` mee als de job alleen taken draait en vooraf geen tool nodig heeft, en
`install_args: "java"` of `"pnpm"` als hij die wel direct gebruikt (Gradle, pnpm). `cache: false` hoort
bij workflows die publiceren of ondertekenen.

**4. `mise.lock` legt `[tools]` vast.** `lockfile = true` in `mise.toml` pint download-URL en checksum
van `pnpm` en `java` per platform, zodat een opnieuw geüploade upstream-release een bewuste bump wordt.
Werk hem bij met:

```shell
mise lock -p linux-x64,windows-x64,macos-arm64
```

Let op: `mise lock` dekt alleen `[tools]`. De taakgebonden tools staan op een exacte versie in `[vars]`,
maar niet op checksum. Dat is bewust: hun blast radius is één taak.

**5. Netwerkfouten worden opnieuw geprobeerd, niet rood.** `backend/gradle.properties` zet de
retry- en timeout-instellingen van Gradle's dependency-resolutie; `frontend/.npmrc` doet hetzelfde voor
pnpm. De pnpm-store wordt gecachet via `.github/actions/cache-pnpm-store`, direct na de mise-stap en
vóór `pnpm install`.

## Als een job toch op een download valt

1. Lees de log: staat er een checksum- of cosign-fout, dan is de download beschadigd (meestal een
   foutpagina). Controleer of de stap via `setup-mise` draait en of een latere stap het token heeft.
2. Staat er `no checksum entry found` of een stabiele mismatch, dan is de upstream-release vervangen.
   Dat is geen ratelimit: bump de versie in `[vars]`.
3. Raakt het alleen één domein (helm, security, perf), dan doet de scoping zijn werk — de rest van CI
   blijft groen en je kunt de bump rustig doen.
