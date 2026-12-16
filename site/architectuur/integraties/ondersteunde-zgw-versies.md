# Ondersteunde ZGW-versies

Elke zaakbron (`modules.zaken.bronnen.<sleutel>`) draait op een eigen versie van de ZGW-standaard. Deze pagina zegt welke
versies NL Portal ondersteunt, wat er gebeurt bij een andere versie en hoe je een nieuwe versie toevoegt. Het besluit
staat in epic [#1086](https://github.com/pinkroccade/nl-portal/issues/1086) (besluit 4); de bouw in
[#1098](https://github.com/pinkroccade/nl-portal/issues/1098).

## Ondersteuningsmatrix

De matrix staat in code: `ZgwVersieMatrix` in de module `zaken-api`. De tabel hieronder is er een afspiegeling van; bij
verschil wint de code.

| `zgwVersie` van de bron | ZRC (Zaken API) | ZTC (Catalogi API) | DRC (Documenten API) |
|---|---|---|---|
| `1.5` | 1.5.x | 1.3.x | 1.5.x |

Wat dit betekent:

- Een versie is `major.minor`; een patchversie van een component telt niet mee. `1.5.0` in het tenantbestand is `1.5`.
- Alleen de combinatie in de tabel is bedoeld en gebouwd. De onderbouwing is beperkt: in het
  [RX-onderzoek](../../development/research/rx-zaken-api-en-baseline.md) is de ZRC 1.5.0-specificatie gelezen, de ZTC 1.3.0-specificatie
  maar deels en van DRC 1.5 alleen de release notes. Dat ZGW `1.5` bij ZTC 1.3 en DRC 1.5 hoort, is een aanname die nog
  gecontroleerd moet worden. De combinatie is niet getoetst tegen een draaiend zaaksysteem.
- Welke versie een concreet systeem (ook RX-Mission) werkelijk aanbiedt, is **niet geverifieerd**. De werkelijke
  `API-version`-waarde van een bron meet je bij de acceptatie, niet hier.

## Wat NL Portal bij een andere versie doet

| Situatie | Gedrag |
|---|---|
| `zgwVersie` staat niet in de matrix | Het laden van het tenantbestand wordt geweigerd. De melding noemt het pad (`modules.zaken.bronnen.<sleutel>.zgwVersie`) en de ondersteunde versies, nooit meer dan dat. |
| `zgwVersie` is geen versie (`geheim`) | Geweigerd met een melding zonder de waarde. |
| Het antwoord van de bron heeft een `API-version` buiten de matrix | Het antwoord wordt gewoon gelezen en er komt één waarschuwing in de log, per koppeling en versie. De log bevat de koppelingsnaam, het component en de versienummers. Geen body, geen identiteit en geen headerwaarde die geen versienummer is (die heet `onleesbaar`). |
| Een antwoord zonder `API-version` | Geen melding: een ontbrekende header is geen afwijking. |

Een bron die een nieuwere componentversie aanbiedt (het onderzoek meldt dat OneGround ZRC 1.7 en ZTC 1.4 actief heeft) geeft dus
een waarschuwing, ook als alles werkt. Of dat voor RX-Mission geldt, is niet geverifieerd.

De controle van de header is een signaal, geen validatie: een bron kan een andere patchversie of een tussenversie
aanbieden zonder dat het contract breekt. De bescherming tegen echte verschillen is de tolerante lezer (onbekende velden
worden genegeerd, een ontbrekend verplicht veld geeft `ANTWOORD_ONBRUIKBAAR` en dus een ontbrekende bron).

De waarschuwing staat één keer per koppeling en versie in de log; na 500 verschillende meldingen volgt één melding dat verdere
afwijkingen niet meer worden gelogd. De header wordt nu getoetst voor ZRC en ZTC (de koppelingen van de zaakbron). Voor DRC (documenten) volgt dat niet: de
Documenten API wordt per koppelingsnaam aangeroepen, niet per bron. De waarde van `zgwVersie` wordt voor DRC wel in de
matrix en bij het opstarten gecontroleerd.

## Adapters: alleen waar versies echt verschillen

Er is één bronclient met een tolerante lezer. Een adapter per versie is alleen nodig als twee ondersteunde versies voor
dezelfde aanroep een ander **contract** hebben: een ander pad, een andere verplichte parameter of een veld met een andere
betekenis. Een veld dat erbij komt, of een versie die alleen fouten herstelt, is geen reden.

Er is op dit moment één ondersteunde versie en dus geen adapter. Voeg er pas een toe als een OpenAPI-diff (stap 1 hieronder)
een echt verschil laat zien, en laat de adapter achter een smalle interface voor alleen dat verschil staan.

## Stappenplan: een nieuwe versie ondersteunen

1. **OpenAPI-diff.** Haal de specificaties van de nieuwe en de huidige versie van ZRC, ZTC en DRC op bij de
   [VNG-standaard](https://vng-realisatie.github.io/gemma-zaken/standaard/) en leg ze naast elkaar (bijvoorbeeld met
   `oasdiff`). Noteer per verschil of het het contract van een aanroep verandert die de portal doet.
2. **Contracttest.** Leg het antwoord van de nieuwe versie vast als fixture en laat een test in `zaken-api` het lezen
   (`MockWebServer`). De test bewijst dat de tolerante lezer de velden krijgt die de portal gebruikt.
3. **Adapter, alleen bij een echt verschil.** Volgt uit stap 1 een ander contract, bouw dan een adapter voor alleen dat
   verschil, met een eigen test. Anders: geen code.
4. **Matrix.** Voeg de regel toe aan `ZgwVersieMatrix` (de `zgwVersie` met per component de `major.minor`-versie) en aan de
   tabel op deze pagina. `ZgwVersieMatrixTest` eist minstens één versie per component.
5. **Schema.** `backend/schema/tenant.schema.json` kent geen opsomming van versies; draai toch `mise run backend:tenant-schema`
   en commit het resultaat als het verschilt. Voeg een tenantbestand-test toe waarin de nieuwe `zgwVersie` wordt geladen.
6. **Docs.** Werk deze pagina bij (matrix, afwijkingen) en de [deployment guide](../../hosting-en-configuratie/deployment-guide.md)
   als de waarde van `zgwVersie` daar wordt genoemd.
7. **Pas daarna in gebruik.** Zet `zgwVersie` in het tenantbestand van de gemeente en meet bij de acceptatie de werkelijke
   `API-version` van de bron. Een afwijking staat dan in de log.

Een versie uit de matrix halen is een breuk voor elke tenant die hem gebruikt: het opstarten wordt geweigerd. Kondig dat
aan in de upgrade-notes.
