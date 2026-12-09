# Workflow: ASVS-rapport bijwerken

Het ASVS-rapport ([Verificatierapport: gedeelde runtime met BFF](../../compliance/asvs-5-verificatierapport-bff.md))
wordt gegenereerd. De bron is het databestand `docs/asvs-bff.json`: per eis het id, het hoofdstuk, het niveau, de
status, het bewijs of de vastgelegde afwijking, de toetsdatum, het toetscommit en het issue van een bevinding. De
mise-taak `compliance:asvs-bijwerken` rendert daaruit de pagina en het aantallenbestand
`docs/asvs-bff-aantallen.json`. Wijzig het databestand, niet de pagina: een wijziging in de pagina verdwijnt bij de
volgende generatie.

## Wanneer

Draai de taak bij elke release, nadat de toetsing is gedaan en de eisen in het databestand staan, en verder wanneer
een issue uit het databestand slaat of heropent: de status van een issue verandert het rapport ook zonder dat het
databestand wijzigt. De CI-controle dat de pagina en het aantallenbestand gelijk zijn aan het databestand is een
apart ticket; tot die tijd is de mens die de taak draait de controle.

## Gebruik

Vereist: `gh` met toegang tot de organisatie `pinkroccade` (de taak leest per issue of het open of gesloten is).

```bash
mise run compliance:asvs-bijwerken                       # dry-run: meldt wat zou wijzigen, schrijft niets
mise run compliance:asvs-bijwerken -- --bord <nummer>     # dry-run, met de open draft-items van het privébord
mise run compliance:asvs-bijwerken -- --schrijf           # schrijft de pagina en het aantallenbestand
mise run compliance:asvs-bijwerken -- --schrijf --bord <nummer>
```

Zonder `--schrijf` is het altijd een dry-run. De uitvoer meldt per bestand of het nieuw is, ongewijzigd blijft of zou
wijzigen, en toont het aantallenbestand dat hij zou schrijven. Controleer die uitvoer voordat je `--schrijf` gebruikt.

Let op bij `--schrijf`: de taak vervangt de hele pagina. Tekst die alleen in de pagina staat, niet in het databestand,
is na `--schrijf` weg. Staat er nog handgeschreven toelichting op de pagina, neem die dan eerst op in het databestand
of op een andere pagina.

Het privébord (een GitHub-project van `pinkroccade`, zie [ADR 0008](../adr/0008-security-transparantie-en-registry-strategie.md))
wordt alleen gelezen met `--bord <nummer>`. Zonder dat argument meldt de pagina dat het bord niet is meegenomen en
zijn de aantallen open punten in de pagina en het aantallenbestand `onbekend` (in het bestand `null`), niet nul.

## Regels

- **Gesloten issue → te herbeoordelen, nooit automatisch voldoet.** Sluit het issue van een eis die *voldoet niet*,
  *gedeeltelijk* of *niet geverifieerd* was, dan krijgt de eis de status *te herbeoordelen*. Pas wanneer iemand de eis
  opnieuw toetst en het databestand bijwerkt, wordt de status *voldoet*. Een eis die te herbeoordelen is, telt niet als
  open punt en niet als opgelost.
- **Een eis met een open issue is een open punt**, ongeacht de status in het databestand.
- **Opgelost** is een eis die bij de laatste toets voldoet en waarvan het issue gesloten is. Deze eisen staan met
  toetsdatum en issue-link onder "Opgeloste punten" op de pagina.
- **Niet geverifieerd is geen voldoet.** Het bewijs ontbreekt of lag buiten de toets.
- **De pagina toont per eis alleen wat publiek mag zijn.** Van een eis die voldoet of niet van toepassing is, staat het
  bewijs of de vastgelegde afwijking erbij. Van een eis die niet voldoet, gedeeltelijk voldoet, niet is geverifieerd of
  te herbeoordelen is, staan alleen het eis-id, het niveau en de status; de bevinding zelf staat in het issue.
- **Open punten staan alleen als aantal**, per ernst (kritiek, hoog, midden, laag) en per hoofdstuk (V2, V3, ...).

## Grens publiek/privé

Het privébord is niet openbaar; de repo en de site wel. Van het bord komen daarom alleen aantallen de repo in:

- De taak telt per draft-item alleen de ernst en het hoofdstuk. De titel, beschrijving en locatie van een draft-item
  komen niet in de pagina, het aantallenbestand of de meldingen van de taak voor.
- Items op het bord die een issue zijn, tellen op het bord niet mee: het punt telt via het databestand, of het hoort
  niet bij het rapport. Zo telt een bevinding nooit dubbel.
- Het aantallenbestand bevat uitsluitend de stand (datum, commit) en aantallen, net als ADR 0008 voorschrijft.

Velden op het bord met een andere naam of optie dan de taak verwacht (`Ernst` en `Hoofdstuk`), tellen als *onbekend*
en meldt de taak dat. Onbekend telt nooit als nul.

## Databestand wijzigen

Elke eis in `docs/asvs-bff.json` heeft deze vorm:

| Veld | Inhoud |
|---|---|
| `id` | het eis-nummer uit ASVS 5.0, bijvoorbeeld `3.3.1` |
| `hoofdstuk` | het hoofdstuk, in de vorm `V3` |
| `niveau` | `1`, `2` of `3` |
| `status` | `voldoet`, `gedeeltelijk`, `voldoet-niet`, `niet-van-toepassing`, `niet-geverifieerd` of `te-herbeoordelen` |
| `bewijs` | waar het bewijs te vinden is; alleen nodig bij `voldoet` |
| `afwijking` | de vastgelegde afwijking, bijvoorbeeld een ADR-besluit; alleen nodig bij `niet-van-toepassing` |
| `toetsdatum` | de datum van de toets, in de vorm `JJJJ-MM-DD` |
| `toetscommit` | de commit die is getoetst |
| `issue` | het issuenummer van de bevinding |
| `ernst` | `kritiek`, `hoog`, `midden` of `laag`; verplicht bij een eis met een `issue` |

Boven de eisen staat de `stand`: de `tag`, de `commit` en de `datum` van de toets die het rapport beschrijft. De taak
controleert het databestand vóór hij iets rendert en stopt met een melding bij een onbekende status of ernst, een
verkeerd gevormd hoofdstuk, datum of issuenummer, of een eis met een issue zonder ernst. Een waarde die niet uit de
voorraad komt, is een bewuste uitbreiding van de taak (de lijsten `STATUSSEN` en `ERNSTEN` en de veldkoppeling
`VELDEN` in `scripts/asvs-rapport.mjs`), geen wijziging in het databestand.
