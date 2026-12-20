# Inlogpagina: meting tegen de Den Haag-story

Meetreferentie voor de inlogpagina (`/inloggen`, [#834](https://github.com/pinkroccade/nl-portal/issues/834), epic #833).
Het MijnServices-Figma-loginscherm is leidend (besluit 2026-12-20); de Den Haag-story
[templates-login--login](https://nl-design-system.github.io/denhaag/iframe.html?id=templates-login--login&viewMode=story) is de
uitwerking in componenten en de bron voor maten en tokens.

## Hoe gemeten

Gemeten op 2026-12-20 met `getComputedStyle` en `getBoundingClientRect` in de browser, bij een viewport van 1024 px breed. Onze pagina
draaide lokaal (Vite-dev tegen een mock van `/api/public/sessie` en `/api/public/frontend`, inlogmiddelen `digid`, `eherkenning`,
`digid-machtigen`, `gebruikersnaam`). Figma-maten zijn **niet** gemeten: het prototype is alleen visueel bekeken (zie onder).

## Tabel

| Onderdeel | Den Haag-story | NL Portal | Oordeel |
|---|---|---|---|
| Kaartgroep | grid, 3 kolommen (±285 px), tussenruimte 24 px | grid, 3 kolommen (288 px), tussenruimte 24 px | gelijk (zelfde `denhaag-card-group--responsive`) |
| Kaart | 32 px padding, rand 1 px, hoek 0, wit | idem | gelijk |
| Kaart op 375 px | n.v.t. | 1 kolom, 327 px, geen horizontale scroll | in orde |
| Logo | 80 × 80 px | 80 × 80 px (alleen DigiD) | gelijk; eHerkenning heeft nog geen logo |
| Kaartkop | 23,7 px, 700, lijnhoogte 30,8 px | 23,7 px, 700, 30,8 px | gelijk |
| Ondertitel | 18 px / 27 px | 18 px / 27 px | gelijk |
| Ondertitel → knop | 24 px | 24 px | gelijk |
| Knop → voettekst | 32 px | 32 px | gelijk |
| Knophoogte | 48 px (kolom `__cta` 80 px) | 48 px (`__cta` 80 px) | was 44 px, nu gelijk (#834) |
| Voettekst | 18 px, 16 px marge | idem (alleen DigiD) | gelijk |
| Paginatitel | 30,9 px, 700 (`nl-heading--level-2`) | 30,8 px, 700 | was 44,5 px (h1-token), nu gelijk; blijft een `h1` |
| Intro onder de kop | ontbreekt in de story, wel in Figma | aanwezig (`auth.login.intro`) | volgt Figma |
| Container | 904 px inhoud | 960 px max, 24 px padding | zelfde orde; eigen paginakader |
| Lettertype | TheSans (thema Den Haag) | Source Sans 3 via `--nlportal-font-family-text` | bewust: open licentie, per gemeente te overschrijven |
| Kleuren | thema Den Haag | tokens van het NL Portal-thema | per thema, geen afwijking |
| Tokengebruik | `--denhaag-*`, `--utrecht-*` | idem; `LoginPagina.module.css` heeft geen vaste kleur of lettertype (Stylelint) | gelijk |

## Afwijkingen die blijven

- **eHerkenning-kaart zonder logo en zonder voettekst** ("Geen eHerkenning? Vraag eHerkenning aan"): de story en Figma tonen logo's;
  wij hebben alleen het DigiD-logo, en het eHerkenning-logo heeft eigen gebruiksvoorwaarden. Open punt voor #835.
- **Geen eIDAS-kaart**: geen inlogmiddel in onze backend.
- **Ondertitel eHerkenning**: wij "Log in namens uw bedrijf.", de story "Voor bedrijf of instelling". Tekstkeuze, geen maat.
- **Footerindeling**: Figma toont vier kolommen (logo, Contact, Meer weten, Over deze site) op een gekleurde band. Die voet is de
  app-voet (`voet`), geen onderdeel van `LoginPagina`; aanpassen hoort bij de footer-ticket, niet bij deze pagina.
- **Titel**: Figma toont "Inloggen bij Gemeente Voorbeeld". Wij tonen de kop "Inloggen" en, als `auth.login.organisatie` is gezet, de
  organisatienaam erboven.

## Figma

Het prototype ([MijnServices - Templates](https://www.figma.com/proto/pB5d6RlVSa1B088Xpm1sSo/MijnServices---Templates?node-id=16239-85011&page-id=16213%3A44654))
laadt zonder login en is visueel bekeken: kop, introalinea, drie kaarten (logo, kop, tekst, knop) en een vierkoloms footer. Maten en
tokens zijn niet af te lezen zonder Dev Mode of export; er zijn daarom **geen Figma-waarden** in de tabel opgenomen.

## Herthematiseren met alleen tokens

Aangetoond op 2026-12-20: een tweede tokenset, geleverd als `theme.style` van `/api/public/frontend` met een themaklasse
(`--utrecht-button-primary-action-background-color`, `--nlportal-font-family-text`, `--denhaag-font-family-text`,
`--utrecht-heading-2-font-size`, `--denhaag-card-authentication-title-font-family`), veranderde zonder codewijziging de knopkleur
(`rgb(176, 0, 32)`), het lettertype van kop, kaartkop en ondertitel (Georgia) en de paginatitel (20 px); de kaartbreedte bleef 288 px.
Per tenant in de e2e-stack toetst `tenant-thema.spec.ts` dat stijl, logo en themaklasse bij de eigen host horen.

## Toetsenbord

Tabvolgorde in de browser (Tab-toets): logo in de kop, "Log in plaats hiervan in als gemachtigde", knop DigiD, "Vraag DigiD aan", knop
eHerkenning, "Inloggen met gebruikersnaam en wachtwoord". Dat is de visuele volgorde. Op elk element staat een zichtbare focusrand
(2 px gestippeld). **Niet geverifieerd:** schermlezer (NVDA, VoiceOver) en een contrastmeting van de focusrand op een gemeentethema.
