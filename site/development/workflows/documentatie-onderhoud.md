# Documentatie onderhouden: bewerklink, laatst bijgewerkt en artikelstatus

Elke pagina van deze site toont onderaan een **Bewerk deze pagina op GitHub**-link en de datum waarop de
pagina voor het laatst is gewijzigd. Een pagina kan daarnaast een **artikelstatus** dragen die lezers waarschuwt
dat de inhoud achterloopt.

## Bewerken

De link onder aan de pagina opent het bronbestand op `main` in de GitHub-editor. Wijzig daar, laat GitHub een
branch en PR aanmaken en volg [CONTRIBUTING.md](https://github.com/pinkroccade/nl-portal/blob/main/CONTRIBUTING.md):
documentatie schrijf je in het Nederlands, de PR-titel is een Conventional Commit (`docs: ...`).

## Laatst bijgewerkt

De datum komt uit de laatste git-commit die de pagina raakt, niet uit de frontmatter. Lokaal en in CI moet de
volledige git-historie aanwezig zijn (`fetch-depth: 0`); in een ondiepe clone staat overal dezelfde datum.

## Artikelstatus

Zet `status` in de frontmatter bovenaan de pagina:

```yaml
---
status: needs-review
---
```

| Waarde | Badge | Wanneer |
|---|---|---|
| `needs-review` | Review nodig | De code of het gedrag is gewijzigd en niemand heeft de pagina nagelopen. |
| `outdated` | Verouderd | De pagina klopt aantoonbaar niet meer en wacht op herschrijving of verwijdering. |

Zonder `status` toont de pagina geen badge. Verwijder de regel zodra de pagina is nagelopen of bijgewerkt. Een
andere waarde laat `mise run docs:test` falen (`artikelstatus.test.ts`).

## Description

Elke pagina onder `hosting-en-configuratie/` en `gebruik-en-inrichting/` heeft een `description` in de
frontmatter. `llms.txt` en zoekresultaten tonen die tekst naast de titel, zodat een lezer of agent ziet wat er
op de pagina staat zonder hem te openen.

```yaml
---
description: Stappen om een module in een bestaande installatie aan te zetten en te controleren.
---
```

- Schrijf **één zin** (ongeveer 80 tot 160 tekens) die zegt wat de lezer er vindt: stappen, referentie, keuzehulp of uitleg.
- Herhaal de titel niet en schrijf geen werkwoordloze opsomming van trefwoorden.
- Zet de waarde tussen aanhalingstekens als er een dubbele punt of een aanhalingsteken in staat.

Een ontbrekende, lege of meerzinnige `description` laat `mise run docs:test` falen (`description.test.ts`); de
foutmelding noemt de paden.
