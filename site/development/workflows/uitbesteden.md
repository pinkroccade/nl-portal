# Workflow: bouwwerk uitbesteden aan T-Systems-modellen

Het zware bouwwerk van een goed afgebakend ticket gaat naar een T-Systems-model via OpenCode
(`mise run agent:uitbesteden`). Claude houdt de regie: het werkpakket schrijven, de diff reviewen, en commit en PR.
Zo blijven Claude-tokens over voor regie en uitzoekwerk. Het doel is goed, snel en betaalbaar. Ontstaan in #909, op
basis van drie pilots en een benchmark van vier tickets met vier modelvarianten (december 2026).

## Wanneer uitbesteden

Besteed uit als alle vier deze punten gelden:

- het ticket raakt één module of één samenhangende set bestanden;
- de acceptatie is toetsbaar met een bestaande mise-taak (de gerichte test);
- er hoeft geen ontwerp-, domein- of securitybesluit genomen te worden;
- je kunt de bestanden vooraf noemen, met globs als dat nodig is.

Besteed niet uit:

- ontwerpkeuzes en ADR's;
- securitybesluiten;
- werk dat over lagen of modules heen gaat;
- tickets waarvan de inventaris zelf het werk is.

De benchmark liet zien waarom het niet werkt voor zo'n ticket: bij #213 (een ArchUnit-regel) escaleerden alle
varianten terecht, omdat de regel een besluit van de regisseur vroeg. Na een herijking met de besluiten in de
issuetekst ging hetzelfde ticket wel in één run goed: een besluit nemen is regiewerk, het uitvoeren ervan niet.

## In de keten

Of iets uitbesteed wordt, beslis je vóór de bouw, zodat het ticket meteen de juiste omschrijving krijgt:

| Stap | Wat er gebeurt |
|---|---|
| `/grill-me` | Sluit af met de vraag welke delen nog een ontwerp-, domein- of securitybesluit vragen. Die besluiten maken een deel uitbesteedbaar. |
| `/to-spec` | De spec krijgt een sectie `## Uitbesteding`: per deel *uitbesteedbaar* of *regie*, met het criterium hierboven dat beslist. |
| `/to-tickets` | Een uitbesteedbaar ticket krijgt het label `uitvoerder:opencode` en in de body een sectie `## Werkpakket` met een JSON-blok in het formaat van `mise-tasks/agent/werkpakket.voorbeeld.json`, met de besluiten al in `opdracht`. |
| `/implement`, `/implement-spec` | Heeft het ticket `uitvoerder:opencode` en zegt `mise run agent:beschikbaar` ja, dan gaat het werkpakket naar `agent:uitbesteden` en volgt de tabel "Na de run". Anders bouwt Claude het ticket zelf met `tdd`. |

`agent:beschikbaar` kijkt alleen of er een sleutel voor het externe model is (`LLM_API_KEY` en `LLM_API_BASE`). Een
ontwikkelaar zonder die sleutel merkt niets van uitbesteden: alles gebeurt dan in Claude.

## Wie doet wat

| Stap | Wie | Waarom |
|---|---|---|
| Werkpakket schrijven | Sonnet-subagent; Opus bij `security`-tickets of werk dat over lagen heen gaat | De kwaliteit van het werkpakket bepaalt de run. De voorcontrole vangt alleen de mechanische fouten. |
| Bouwen | GLM-5.4 high (standaard voor rol `bouwen`) | Minstens zo goed als medium, en toch sneller en goedkoper |
| Mechanische fouten | De autofix in de harness: Prettier, ESLint `--fix`, Spotless, copyright-kop | Geen LLM-werk; in de benchmark kwamen alle herkansingen van #900 hiervandaan |
| Kleine restfout na de gates | Haiku- of Sonnet-subagent in de worktree (rework) | Een OpenCode-herkansing kost een verse sessie plus alle gates (5–10 minuten) |
| Review van de diff | Opus | In de benchmark vond alleen de Opus-review de subtiele fouten, zoals een crash die de eigen test wegmockte |
| Commit en PR | Regisseur | Na de review |

DeepSeek-V4.1-Flash low (rol `mechanisch`) is snel en heel goedkoop, maar had op elk ticket een correctie nodig en
leverde één keer een runtime-crash. Gebruik dit model alleen voor triviaal werk, zoals een tekst- of
configuratiewijziging zonder logica.

## Een werkpakket schrijven

Een werkpakket is een JSON-bestand dat de issuetekst vervangt en de bestanden afbakent; zie
`mise-tasks/agent/werkpakket.voorbeeld.json`. De velden:

| Veld | Inhoud |
|---|---|
| `opdracht` | Wat er moet gebeuren, met de beslissingen al genomen: in welke laag, welke bestaande component of welk patroon |
| `bestanden` | Paden of globs (`*`, `**`) die gewijzigd of aangemaakt mogen worden; al het andere is buiten scope |
| `buitenScope` | Wat bewust niet mag, met de reden |
| `acceptatie` | Toetsbare criteria, bij voorkeur als test |
| `gerichteTest` | Mise-taken die vóór de volledige gates draaien. Alleen taken die zonder commit werken: OpenCode commit nooit. De voorcontrole weigert `docs:capabilities-check` (laat de agent dan `mise run docs:capabilities` draaien en zet de gegenereerde bestanden in `bestanden`), `helm:docs-touched` en `helm:upgrade-notes-check` |
| `verwijderen` | Optioneel: bestaande bestanden (geen globs) die de wrapper vóór de eerste sessie met `git rm` weghaalt; OpenCode kan zelf niets verwijderen. Bestanden waarin verwijzingen veranderen, horen in `bestanden` |

Controleer vóór de run:

1. **Gegenereerde bestanden.** Raakt de wijziging iets dat een taak genereert, zoals `frontend.puml` na een nieuwe
   import tussen packages? Zet dat bestand in `bestanden` en noem de taak in de opdracht.
2. **Lagen.** Mag de nieuwe code op die plek staan, gezien de ArchUnit-regels en de pakketrichting? Een annotatie
   die ook `core` nodig heeft, hoort in `core`.
3. **Bestandsnamen.** Kijk ze na in de code. De voorcontrole weigert een pad in een map die niet bestaat, maar ziet
   geen verkeerde naam in een map die wel bestaat.
4. **Besluiten.** Neem elk besluit in de opdracht zelf. Wat de agent niet mag beslissen, laat hij escaleren met een
   regel `ESCALATIE: <reden>`.
5. **Gebruikers.** Wie leest wat de opdracht wijzigt? Zoek de gebruikers van elk symbool dat verandert
   (`codegraph_explore`). Een type dat met een bestand wordt vergeleken (zoals `EntryPoint` met
   `docs/capabilities.yaml`) blijft dan ongemoeid, of de opdracht noemt het bestand.
6. **Wat verdwijnt.** Lees een bestand dat de opdracht verwijdert of vervangt helemaal, niet alleen het commentaar
   erboven. Zet het daarna in `verwijderen`.

## Een run

```shell
mise run agent:uitbesteden -- <issue> --werkpakket <pad.json>
```

Binnen een epic (zie `epic-werkwijze.md`) bouwt een ticket voort op de tickets die al in de integratiebranch zitten. Geef
die branch dan als basis mee, anders ziet de agent dat werk niet en faalt de voorcontrole op paden die alleen daar
bestaan:

```shell
mise run agent:uitbesteden -- <issue> --werkpakket <pad.json> --basis <integratiebranch>
```

De ticket-PR gaat daarna naar de integratiebranch, niet naar `main`.

De harness (`scripts/uitbesteden.mjs`) doet dit:

1. **Voorcontrole** tegen `origin/main`, of tegen `origin/<basis>` met `--basis <branch>`:
   - elk pad bestaat, of het is een nieuw bestand in een bestaande map;
   - elke glob begint in een bestaande map;
   - een nieuwe map mag één niveau onder een bestaande map die geen topmap is (bijvoorbeeld een fixturemap); de run noemt hem in het voortgangslog. Twee nieuwe niveaus of een nieuwe topmap wijzen op een tikfout;
   - elke gerichte test is een bestaande mise-taak.

   Klopt er iets niet, dan stopt de run met alle bevindingen, voordat er een worktree is of een token is besteed.
2. Hij maakt een worktree en branch vanaf dezelfde basis en draait OpenCode headless met het werkpakket.
3. Na de sessie stopt de run bij een timeout, een `ESCALATIE` of een wijziging buiten `bestanden`.
4. Per ronde draait eerst de **autofix**:
   - `frontend:fix` als er iets onder `frontend/` gewijzigd is;
   - `backend:fix` als er iets onder `backend/` gewijzigd is;
   - altijd `copyright:fix`.
5. Daarna draaien de **gates**: de gerichte test, `mise run --continue-on-error lint` (alle lintfouten in één ronde)
   en `mise run test`.
6. Standaard volgt bij rode gates **één herkansing** in een verse sessie (`--herkansingen 0|1|2`).

OpenCode, de autofix en de gates draaien met `MISE_LOG_LEVEL=error`, zodat waarschuwingen van mise de toolresultaten en gatelogs niet vullen.

Elke fase schrijft naar een voortgangsmap onder `~/.local/state/nl-portal/runs/`. Elke run schrijft één regel in het
verbruikslog; `mise run agent:verbruik` vat dat log samen.

## Na de run

| Uitkomst | Volgende stap |
|---|---|
| `klaar-voor-review` | Laat Opus de diff reviewen (`git -C <worktree> diff`). Kleine correcties gaan naar een Haiku- of Sonnet-subagent; daarna commit en PR. |
| `geescaleerd (gates-rood)` | Lees het gatelog dat de run noemt. Een kleine restfout gaat naar rework door een Haiku- of Sonnet-subagent. Een inhoudelijke fout betekent: werkpakket aanscherpen en opnieuw draaien. |
| `geescaleerd (agent)` | De agent zag een besluit of een probleem dat buiten het werkpakket valt. Beoordeel de melding: dat is regiewerk. |
| `geescaleerd (buiten-scope)` | Ontbrak het bestand in het werkpakket, vul het dan aan en draai opnieuw. Was de wijziging overbodig, draai dan opnieuw met een scherpere opdracht. |
| `geescaleerd (timeout)` | Het ticket is te groot of de opdracht te vaag: knip het op. |

Ruim de worktree na de merge op met `mise run worktree:opruimen <map>`.

## Benchmark (december 2026)

Tijd en kosten per run, en de oordelen van de diff-review:

| Variant | #899 nginx | #450 glossary | #900 runtimeconfig | Kwaliteit |
|---|---|---|---|---|
| GLM-5.4 high | 8 min, €0,51 | 6,5 min, €0,17 | 44 min, €2,78 | geen correctie nodig |
| GLM-5.4 medium | 12 min, €0,66 | 9,5 min, €0,58 | 57 min, €3,65 | één kleine correctie |
| GLM-5.4 low | 7 min, €0,28 | 7,5 min, €0,15 | 24 min, €1,08 | steeds een kleine correctie |
| DeepSeek low | 6 min, €0,04 | 6 min, €0,05 | 21 min, €0,16 | één keer een grote correctie |

Alle runs van #900 haalden de gates pas na twee herkansingen, en elke herkansing kwam door een mechanische lintfout.
De autofix, de lint-run die alle fouten in één ronde toont en rework buiten OpenCode zijn daarop het antwoord.
