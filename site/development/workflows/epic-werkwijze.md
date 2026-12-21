# Workflow: een epic bouwen met agents

Een **epic** is een spec die `to-tickets` in sub-tickets met blokkades heeft opgesplitst (label `epic`, zie
`docs/agents/triage-labels.md`). Dit document is de route die `implement-spec` volgt: hoe de
tickets via een integratiebranch naar `main` komen, met kwaliteit en security gecontroleerd vóór de merge naar `main`
en risico's zo vroeg mogelijk zichtbaar.

Ontstaan uit de retro van epic #499 (multi-tenant runtime en BFF). Daar kostten herhaalde reviewbevindingen, een late
CI-poort en serieel mergen de meeste tijd en tokens; de regels hieronder pakken die drie aan.

## 1. Tickets: gedeelde basis, patroonticket, risicoklasse

Bij `to-tickets` legt de grill-sessie drie dingen vast:

- **Gedeelde basis eerst.** Wat meerdere tickets in core nodig hebben (een SPI, een configuratiehaakpunt, een gedeelde
  client) is één eigen ticket dat de rest blokkeert. Daarna wijzigt geen ander ticket diezelfde core-code; een ticket
  dat core-uitbreiding nodig blijkt te hebben, meldt dat aan de orchestrator in plaats van het zelf toe te voegen.
- **Voorlopers uit de bestaande module.** Breidt de epic een bestaande module uit, begin dan met een analyse en refactoring
  daarvan (stap 0 van [een volgende zaakbron aansluiten](./tweede-bron-op-bestaand-scherm.md#0-eerst-de-bestaande-module)).
  Elke bevinding is een voorloperticket onder de epic of staat met een reden als geaccepteerd in de epic-body. De voorlopers
  gaan vóór het patroonticket: dat start pas als ze gemerged zijn.
- **Patroonticket.** Bij een reeks gelijksoortige tickets (migraties, modules met dezelfde vorm) is het eerste ticket
  het patroon: volledig gebouwd, gereviewd en gemerged vóór de rest start. De regels die de review oplevert gaan naar
  een **regelbestand** van de epic (zie §5); de volgende tickets lezen dat bestand in plaats van dezelfde bevindingen
  opnieuw te krijgen.
- **Risicoklasse** per ticket, als label:
  - `risico:hoog`: authenticatie, sessies, betalingen, webhooks, core, tenant-isolatie;
  - `risico:laag`: de rest.

## 2. Branches en de CI-poort

- Eén integratiebranch `<type>/<kort>-<epic>` vanaf `main` (`feat` voor een functie-epic, `fix` voor een epic die
  bevindingen oplost).
- **Open de draft-PR naar `main` meteen na het pushen van de integratiebranch**, vóór de eerste ticket-PR. Die PR maakt
  zichtbaar aan welke epics wordt gewerkt: de titel noemt de epic, de body heeft een tabel met de stand per ticket
  die je bijwerkt na elke merge. GitHub sluit issues pas bij een merge in `main`, dus de PR sluit de tickets met
  `Closes #<ticket>`: voeg die regel toe zodra het ticket in de integratiebranch is gemerged, en `Closes #<epic>`
  pas bij het laatste ticket; het epic zelf sluit je met de hand na de merge (§7). De PR van een ticket zelf verwijst met
  `Onderdeel van #<ticket>`: een `Closes` daarin sluit niets, want zijn basis is de integratiebranch. Werk de tabel en
  de `Closes`-regels bij in dezelfde handeling als de merge in de integratiebranch.
- **Zet `Basisbranch: <integratiebranch>` bovenaan de epic-body en in elk ticket.** Wie een ticket oppakt, snijdt zijn
  branch daarvan af en niet van `main`.
- **Draft betekent: in bouw. Ready for review betekent: klaar om te reviewen en te mergen.** De orchestrator zet
  zelf om, zonder het aan de gebruiker te vragen, en meldt het:
  - een ticket-PR gaat op ready (`gh pr ready <nr>`) zodra de bouwer klaar meldt en de lokale controles groen zijn;
  - de epic-PR blijft draft tot §7 stap 1 en 2 klaar zijn.
- Per ticket een branch en worktree vanaf de integratiebranch (een childsessie: zie §5). Een uitbesteed ticket (`uitvoerder:opencode`) krijgt
  die via `mise run agent:uitbesteden -- <issue> --basis <integratiebranch>` (zie [Uitbesteden](./uitbesteden.md)).
- **Per ticket een draft-PR naar de integratiebranch**, vanaf de eerste push. De volledige CI (tests, integratietests,
  pitest, Sonar-dekking) draait daar, niet op de laptop. Zet de integratiebranch bij het aanmaken in
  `on.pull_request.branches` van `.github/workflows/ci.yml`, en haal die regel weg vóór de merge naar `main`.
- De bouwer en fixer draaien lokaal alleen de tests van hun modules plus één keer `mise run build` en `mise run lint`.
- De **merger** mergt `--no-ff` zodra review én CI van de ticket-PR groen zijn, lost conflicten op en draait
  `mise run build` en `mise run lint`. De merge-commit volgt commitlint (type van het ticket, kop ≤ 100 tekens).
- Eén merger tegelijk op de integratiebranch. Goedgekeurde tickets bundel je in één mergerun.
- Een ticketbranch merget de tip van de integratiebranch pas vlak vóór zijn eigen merge: na elke merge ontstaan bij de
  andere tickets nieuwe conflicten, dus één keer oplossen is genoeg.

## 3. Route per ticket

- **Review vóór de merge in de integratiebranch**: elke ticket-PR, ook docs en frontend, wordt gereviewd voordat hij
  gemerged wordt. Bij #1009 en #1010 gebeurde dat erna, en epic #1012 leverde daardoor ruim 10 nazorgtickets op.
- **Reviewrol (voorstel, nog niet besloten)**: Sonnet per ticket, en één keer per epic Opus voor de securityreview.
  Tot een proef met Sonnet op de epic-diff van #616 uitwijst of dat volstaat, blijft de tabel hieronder leidend. De
  onderbouwing staat in [Uitbesteden](./uitbesteden.md).

| Stap | `risico:laag` | `risico:hoog` |
|---|---|---|
| Bouwen | bouwer (Sonnet, Skill `tdd`) | bouwer (Sonnet, Skill `tdd`) |
| Ronde 1 | één gecombineerde review en security (Opus) | code-review (Sonnet) en security (Opus) parallel |
| Fixes | verse fixer (Sonnet), nooit de bouwer | verse fixer (Sonnet), nooit de bouwer |
| Ronde 2 | korte controle door de orchestrator in de diff | review (Opus als er een securitybevinding te verifiëren is, anders Sonnet) |
| Ronde 3 | escaleren naar de gebruiker | korte controle; daarna escaleren |

Bevindingen:

- **Hoog en midden** los je in het ticket zelf op.
- **Laag** gaat naar één verzamelissue "rework na livegang" van de epic, niet naar een fixer.
- **Bestaande securityfouten** (al vóór de epic in de code): vanaf 1.0.0 krijgt zo'n fout een eigen issue en een
  fix-branch vanaf `main` met eigen PR; de epic neemt de fix mee bij de volgende merge van de tip.
- **Hoog en kritiek bundelen.** Bevindingen van hoog of kritiek die als issue worden vastgelegd (bestaande
  securityfouten, scanbevindingen) bundel je logisch, per module of per oorzaak, in plaats van een los issue per
  bevinding. Zo voorkom je issuevervuiling (ADR 0036).

Documentatie (arc42, likec4, gebruikersdocs) bundel je in één docs-ticket aan het eind van de epic, uitgevoerd door
een technical writer. Een ticket werkt alleen een ADR bij als het een besluit wijzigt.

## 4. Agents

- **Taakgrootte:** een agenttaak duurt hooguit ~20 minuten. Een bouwer werkt in stappen, elk met een verse agent:
  stap 1 de kern met de eerste test, stap 2 opstartcontroles, configuratie, schema en de rest.
- **Model:** Sonnet voor uitvoeren (bouwen, fixen, mergen, code-review op criteria); Opus voor security en
  ontwerpkeuzes.
- **Briefing:** wijzers naar issue, regelbestand en eerdere commits, geen kopie van hun inhoud.
- **Voortgang:** elke agent schrijft elke ~20 minuten een regel in `t<N>/progress.md`; de orchestrator vervangt een
  agent zonder voortgang na ~45 minuten.
- **Eindrapport:** branch, laatste commit, groen ja/nee, pad naar het notitiebestand. Details staan in het bestand.

## 5. Orchestratie

- De orchestrator is een **zelfstandige sessie**, niet een kind van een andere sessie: meldingen gaan dan één keer
  naar de gebruiker.
- Meld alleen merges, blokkades en besluiten.
- Zet "address comments" uit op de draft-PR's: Sonar-reacties maken anders de orchestrator wakker zonder actie.
- Draag na elke ~3 merges over aan een verse orchestratorsessie, via een statusbestand.
- **Childsessies.** Een ticket met een eigen PR draait in een eigen sessie (`start_session`, eigen worktree, Sonnet).
  Subagents blijven voor reviews en fixes binnen de orchestrator. De gebruiker hoeft het niet te vragen.
  - **Basis:** de integratiebranch (§2), niet `main`: een worktree vanaf `main` mist de merges die al in de
    integratiebranch zitten. Geef `source_branch` mee en noem de basis in de brief.
  - **Brief:** wijzer naar het issue en het regelbestand, basisbranch, PR-doel (de integratiebranch), het criterium
    "klaar" (welke `mise run`-taken groen), de commit- en PR-afsluiting uit AGENTS.md, en: niet zelf mergen.
  - **Volgorde:** start tickets in blokkadevolgorde; alleen tickets die andere bestanden raken lopen parallel.
  - **Rondes:** de sessie meldt klaar met het PR-nummer; de orchestrator reviewt (§3), laat fixen in een verse sessie
    of subagent, zet de PR op ready en mergt bij groene CI (§2).
  - **Na afloop:** een afgeronde sessie houdt zijn worktree vast. De gebruiker archiveert hem; pas dan ruimt
    `mise run sessie:opruimen -- --ja` hem op.
- Notitiemap buiten de repo, `../nl-portal-<epic>-notes/`:

| Bestand | Inhoud |
|---|---|
| `ORCHESTRATIE.md` | opdracht, afspraken met de gebruiker, stand, genomen besluiten, open besluiten, logboek, tokens per ticket en rol |
| `PROTOCOL.md` | werkafspraken voor subagents: wijzer naar dit document plus wat specifiek is voor de epic |
| regelbestand (bijv. `migraties.md`) | regels uit de review van het patroonticket |
| `t<N>/` | `build.md`, `review-r<k>.md`, `security-r<k>.md`, `fix-r<k>.md`, `progress.md` |

## 6. Parallel werken op één machine

- Hooguit drie zware Gradle-runs tegelijk, nooit twee pitest-runs tegelijk. Lange controles via CI.
- De Gradle-home is gedeeld: `./gradlew --stop` stopt de daemons van alle worktrees. Alleen gebruiken als je eigen
  run aantoonbaar hangt; herhaal daarna een run die door een gestopte daemon faalde.
- Onder parallelle belasting zijn tests met een flagd-provider, vaste poorten of `waitForElementToBeRemoved` flaky.
  Faalt zo'n test zonder dat je ticket het gebied raakt, draai hem los opnieuw.
- Voeg je een Gradle-plugin of -configuratie toe (bijv. `java-test-fixtures`), controleer dan de dependencyverificatie
  met een verse Gradle-home (`./gradlew -g <lege map> --write-verification-metadata sha256 ...`): CI resolvet pom's die
  de lokale cache verbergt.
- Ruim containers van Testcontainers en compose op (`docker compose -p <eigen projectnaam> down -v`).

## 7. Afronden

1. Alle tickets gemerged, docs-ticket klaar, CI-regel voor de integratiebranch weg uit `ci.yml`. Bijgekomen
   vervolgtickets: besluit per ticket of het in het epic blijft of losgekoppeld wordt, zodat het epic kan sluiten.
2. `main` in de integratiebranch mergen (`chore: merge main in <branch>`), gegenereerde artefacten opnieuw maken, en
   `code-review` op de hele integratiebranch; één fixer voor de bevindingen.
3. De orchestrator zet de epic-PR op ready for review (`gh pr ready`) en meldt dat; de gebruiker merget, of vraagt
   de orchestrator `mise run pr:merge <nr>`.
4. Na de merge, in deze volgorde:
   - sluit het epic met de retro als commentaar;
   - `mise run worktree:opruimen ../nl-portal-worktrees/<map>` en verwijder de remote integratiebranch;
   - vraag de gebruiker de afgeronde childsessies te archiveren, daarna `mise run sessie:opruimen -- --ja`;
   - deel nieuwe tickets in het project in (`mise run project:indelen`).
5. Retro: wat goed ging, wat tijd kostte en wat een automatische check had kunnen zijn. Tokens en rondes per ticket
   alleen als `ORCHESTRATIE.md` ze bijhield; reconstrueer ze niet achteraf. Een voorbeeld staat in de
   [retro van epic #1086](./retro-zaakbronnen-1086.md).
