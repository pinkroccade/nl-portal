# Schermontwerp zaakbronnen

Schermontwerp en teksten voor het zakenscherm met meerdere zaakbronnen, voor ticket
[#1094](https://github.com/pinkroccade/nl-portal/issues/1094), onderdeel van epic
[#1086](https://github.com/pinkroccade/nl-portal/issues/1086). De eigenaar heeft de mockup goedgekeurd. De frontend
(#1116, #1102, gemerged in #1264) is naar dit ontwerp gebouwd; de termen zaakbron, hoofdbron, bronlabel en ontbrekende
bron volgen het [glossarium](../../development/glossarium.md).

**Stand op 2026-12-17.** De toestanden staan in de code: de lijst met de melding (`ZAKEN_ONVOLLEDIG`, in
`frontend/packages/user-interface/src/utils/zaken-onvolledig.ts`), de detailpagina met het veld Bron, en de knop
"Opnieuw proberen" (`ModuleList`, `onOpnieuw`). Twee afwijkingen van de tabel hieronder, die de opdrachtgever moet
beslissen (niet door #1104 aangepast):

- De detailpagina gebruikt de bestaande sleutel `caseDetails.bron`, met de tekst "Afkomstig uit" (nl-nl), niet
  `zaken.detail.bron` met "Bron".
- De sleutels `zaken.kolom.*`, `zaken.detail.*`, `zaken.fout.title`, `zaken.fout.text`, `zaken.fout.contact` en
  `zaken.empty` uit de tabel zijn in de frontend niet gevonden. De melding "alle bronnen weg" gebruikt het bestaande
  foutpad; of de link naar de gemeente en de tekst "Neem contact op met de gemeente" erin staan, is niet nagelopen.

De mockup is een wegwerpprototype dat niet in `main` komt: het staat als artifact
(<https://claude.ai/artifact/7jFAEVQ5gBPfPTXgXNcuAG>, alleen voor de organisatie) en als bron op de branch
`prototype/zaakbronnen-schermen-1094`. Dit document legt vast wat de mockup beslist.

## De vier toestanden

| Toestand | Wat de inwoner ziet | Gegevens |
|---|---|---|
| Alles werkt | Dezelfde lijst als nu. De lijst toont geen bron. Geen extra melding. | `ontbrekendeBronnen` is leeg |
| Eén bron ontbreekt | Een waarschuwing boven de lijst (`role="status"`, geen fout). De zaken van de andere bronnen blijven staan. Met een knop "Opnieuw proberen" en het referentienummer. | `ontbrekendeBronnen` bevat het bronlabel, het `correlatieId` en de reden |
| Alle bronnen weg | Een foutmelding (`role="alert"`) in plaats van de lijst, met link naar de gemeente, de knop "Opnieuw proberen" en het referentienummer. Nooit "Er zijn geen zaken". | Het bestaande `KOPPELING_FOUT`-pad |
| Detail met bron | Het veld "Bron" met het bronlabel in de beschrijvingslijst. Nooit de systeemnaam. | Bronlabel uit de configuratie, in de taal van de inwoner |

Uitgangspunt voor de teksten: wat de inwoner ziet is betrouwbaar. Een melding over een ontbrekende bron zegt dus dat het
getoonde klopt maar mogelijk niet compleet is, en suggereert nooit dat andere zaken onbetrouwbaar zijn.

## Besluiten

- **Aanspreekvorm**: "u", zoals de bestaande zakenschermen. De mockup toont ook "je" ter vergelijking; die is niet gekozen.
- **Taal**: `nl-nl` en `en-gb` elk volledig in één taal. Engels kent geen u/je-onderscheid.
- **Term voor de bron naar de inwoner**: veldnaam "Bron" ("Source"), waarde is het bronlabel per gemeente, bijvoorbeeld
  "Vergunningsysteem". De systeemnaam (RX-Mission, Open Zaak) komt niet in het scherm.
- **Ontbrekende bron**: een waarschuwing boven de lijst, geen fout. Meerdere ontbrekende bronnen staan in één melding.
- **Opnieuw proberen**: een knop in beide meldingen.
- **Contactlink**: "Neem contact op met de gemeente" in de foutmelding; de URL is per gemeente in te stellen.

## Teksten

Sleutels beginnen met `zaken.`. Invulvelden staan tussen accolades. De kolom "Nederlands (u)" is de gekozen vorm; de
"je"-kolom is alleen ter vergelijking. De bestaande sleutels `casesList.*` en `caseDetails.*` blijven gelden voor de
overige onderdelen van het scherm; de frontendtickets bepalen welke sleutels ze vervangen.

| Sleutel | Nederlands (u) | Nederlands (je, niet gekozen) | English |
|---|---|---|---|
| `zaken.title` | Mijn zaken | Mijn zaken | My cases |
| `zaken.aantal` | `{aantal}` zaken | `{aantal}` zaken | `{aantal}` cases |
| `zaken.kolom.omschrijving` | Omschrijving | Omschrijving | Description |
| `zaken.kolom.nummer` | Zaaknummer | Zaaknummer | Case number |
| `zaken.kolom.startdatum` | Startdatum | Startdatum | Start date |
| `zaken.kolom.status` | Status | Status | Status |
| `zaken.empty` | Er zijn geen zaken. | Er zijn geen zaken. | There are no cases. |
| `zaken.laden` | Uw zaken worden geladen | Je zaken worden geladen | Loading your cases |
| `zaken.onvolledig.title` | Uw overzicht is mogelijk niet volledig | Je overzicht is mogelijk niet volledig | Your overview may be incomplete |
| `zaken.onvolledig.text.een` | Wat u hieronder ziet klopt, maar het is mogelijk niet compleet. We konden de zaken uit het `{bron}` nu niet ophalen. Probeer het later opnieuw. | Wat je hieronder ziet klopt, maar het is mogelijk niet compleet. We konden de zaken uit het `{bron}` nu niet ophalen. Probeer het later opnieuw. | What you see below is correct, but it may not be complete. We could not retrieve the cases from the `{bron}` right now. Please try again later. |
| `zaken.onvolledig.text.meer` | Wat u hieronder ziet klopt, maar het is mogelijk niet compleet. We konden de zaken uit `{bronnen}` nu niet ophalen. Probeer het later opnieuw. | Wat je hieronder ziet klopt, maar het is mogelijk niet compleet. We konden de zaken uit `{bronnen}` nu niet ophalen. Probeer het later opnieuw. | What you see below is correct, but it may not be complete. We could not retrieve the cases from `{bronnen}` right now. Please try again later. |
| `zaken.onvolledig.en` |  en  |  en  |  and  |
| `zaken.fout.title` | We kunnen uw zaken nu niet laten zien | We kunnen je zaken nu niet laten zien | We cannot show your cases right now |
| `zaken.fout.text` | Er ging iets mis bij het ophalen. Dit betekent niet dat u geen zaken heeft. Probeer het later opnieuw. | Er ging iets mis bij het ophalen. Dit betekent niet dat je geen zaken hebt. Probeer het later opnieuw. | Something went wrong while retrieving them. This does not mean you have no cases. Please try again later. |
| `zaken.fout.referentienummer` | Referentienummer: `{referentienummer}` | Referentienummer: `{referentienummer}` | Reference number: `{referentienummer}` |
| `zaken.fout.contact` | Neem contact op met de gemeente | Neem contact op met de gemeente | Contact the municipality |
| `zaken.fout.contact.suffix` |  en geef het referentienummer door. |  en geef het referentienummer door. |  and give them the reference number. |
| `zaken.opnieuw` | Opnieuw proberen | Opnieuw proberen | Try again |
| `zaken.detail.terug` | Terug naar mijn zaken | Terug naar mijn zaken | Back to my cases |
| `zaken.detail.nummer` | Zaaknummer | Zaaknummer | Case number |
| `zaken.detail.bron` | Bron | Bron | Source |
| `zaken.detail.startdatum` | Startdatum | Startdatum | Start date |
| `zaken.detail.status` | Status | Status | Status |
| `zaken.detail.omschrijving` | Omschrijving | Omschrijving | Description |

Het detail toont ook de bestaande velden van `caseDetails.*`; de mockup toont alleen het nieuwe veld "Bron" erbij.
