# Workflow: projectitems indelen

Het GitHub-project **NL Portal overzicht per onderdeel** (organisatie `pinkroccade`, project 5) heeft vier velden
waarmee je het werk overziet: **Thema**, **Onderdeel**, **Fase** en **Risico**. Nieuwe issues komen zonder die
velden binnen. De mise-taak `project:indelen` vult ze in voor de items die nog geen Thema hebben, op basis van de
titel, de labels en het ouder-issue.

Let op: het projectveld **Thema** is de indeling van het werk naar gebied (het deel vóór ` · ` in Onderdeel). Dat is
een ander begrip dan Thema in [GLOSSARY.md](https://github.com/pinkroccade/nl-portal/blob/main/GLOSSARY.md), het
uiterlijk van een gemeente.

## Waarom

Zonder indeling zie je niet per onderdeel wat er open staat of in welke fase een item zit. Elk nieuw issue met de
hand indelen kost tijd en wordt snel vergeten. De taak doet het mechanische deel. Wat een mens moet beoordelen,
blijft bij een mens (zie [Wat de taak bewust niet doet](#wat-de-taak-bewust-niet-doet)).

## Gebruik

Vereist: `gh` met toegang tot de organisatie `pinkroccade`.

```bash
mise run project:indelen              # dry-run: toont de indeling per item, wijzigt niets
mise run project:indelen -- --schrijf # zet de waarden in het project
```

De dry-run toont per item één regel: `#nummer titel -> Thema / Onderdeel / Fase / Risico`. Een `-` betekent dat
geen regel past; dat veld blijft leeg. Items met een Thema of een gesloten issue staan er met de reden bij. Controleer
de uitvoer voordat je `--schrijf` gebruikt.

Bestaat in het project een veld of een optie niet die de taak nodig heeft, dan stopt hij met een foutmelding, ook in
de dry-run. Voeg het veld of de optie aan het project toe, of pas de regel aan. De taak controleert alle opties vóór
hij iets schrijft, dus een fout halverwege komt niet voor.

## Regels

De regels staan in [scripts/project-indelen-regels.mjs](https://github.com/pinkroccade/nl-portal/blob/main/scripts/project-indelen-regels.mjs).
Het CLI dat ze toepast staat in [scripts/project-indelen.mjs](https://github.com/pinkroccade/nl-portal/blob/main/scripts/project-indelen.mjs);
de taakdefinitie staat in [mise.toml](https://github.com/pinkroccade/nl-portal/blob/main/mise.toml) onder `project:indelen`.
Wijzig de regels in het regelbestand. Deze pagina beschrijft alleen hoe de taak werkt.

Op hoofdlijnen: een eigen regel op titel of labels wint van de overerving van het ouder-issue. Een sub-issue erft
Onderdeel en Fase van zijn ouder als de eigen regels niets opleveren. Thema volgt uit Onderdeel.

## Wat de taak bewust niet doet

- Hij zet **Fase** niet op *Na 1.0* of *Later*. Dat is een menselijk oordeel over de planning.
- Hij overschrijft nooit een item dat al een **Thema** heeft, en op een item zonder Thema ook nooit een veld dat al
  een waarde heeft (bijvoorbeeld een handmatig gezet Risico). Handmatige keuzes blijven staan. **Thema** schrijft hij
  als laatste, zodat een afgebroken run het item niet vergrendelt.
- Een kind erft Onderdeel en Fase van wat op het ouder-item in het project staat; de regels op de ouder gelden alleen
  als dat veld daar leeg is.
- Hij slaat gesloten issues over.
- Hij draait niet in CI en niet op een schema. Je start hem zelf, lokaal, wanneer je wilt.

## Handwerk vinden

Items die na de taak nog ontbreken, zie je in het project met twee filters in een view (de filterbalk van project 5):

- `is:open no:thema`: open items zonder Thema;
- `is:open no:fase`: open items zonder Fase.

Wat na de taak nog in één van die twee views staat, is handwerk.
