---
description: Hoe je de huisstijl instelt via het thema in het tenantbestand of via design tokens in de code, met logo, footerlinks, een demothema en een contrastcontrole.
---

# Eigen vormgeving

NL Portal is opgebouwd met componenten gebaseerd op het [NL design system](https://nldesignsystem.nl/). Om je eigen NL Portal vorm te geven volgens de huisstijl kun je designtokens gebruiken. Designtokens zijn kleine stukjes van het designsysteem die ontwerpbeslissingen vertegenwoordigen zoals kleuren en lettertypes.

![eigen-vormgeving](./img/eigen-vormgeving.png)_Drie verschillende klantportalen met verschillende vormgeving door middel van design tokens_

## Via het tenantbestand

De eenvoudigste manier om de huisstijl aan te passen is het onderdeel `thema` van het tenantbestand, zonder code aan te passen. Elke gemeente (tenant) heeft zijn eigen thema; de backend levert het aan de frontend via `GET /api/public/frontend` (`theme`):

* **Titel** — `thema.titel` (verplicht), als `theme.title`.
* **Logo** — `thema.logo` vervangt het standaard logo door je eigen organisatielogo, als `theme.logo`. Het logo is een bestand uit de assetmap (zie [Logo en favicon uit de assetmap](#logo-en-favicon-uit-de-assetmap)) of een `data:`-URI, waarbij de afbeelding inline in het tenantbestand staat.
* **Favicon** — `thema.favicon`, als `theme.favicon`, op dezelfde manier als het logo. De frontend zet hem op het tabblad; een tenant zonder favicon houdt de standaardfavicon.
* **Design tokens** — `thema.stijl` bevat CSS waarin je design tokens toevoegt of overschrijft, als `theme.style`.
* **Footerlinks** — `thema.footer` met vaste sleutels voor de links onderaan de portal, als `theme.footer`. Zie [Footerlinks](#footerlinks).

`titel` staat al in de backendrespons, maar de frontend past hem nog niet toe: de titel en het manifest in `index.html` zijn statisch (vervolg: #835). De favicon past de frontend wel toe, als `<link rel="icon">` (het type volgt uit de `data:`-URI of de bestandsextensie).

Het thema staat per tenant in het tenantbestand (`thema`: titel, logo, favicon, stijl en footer). Zie [Tenantbestand, flag en secret store](../hosting-en-configuratie/tenantbestand-flag-en-secret-store.md) voor de opbouw van het bestand.

### Logo en favicon uit de assetmap

Het logo of de favicon kan een bestand zijn dat de beheerder in de assetmap van de omgeving zet, bijvoorbeeld een ConfigMap. In het tenantbestand verwijs je naar de bestandsnaam:

```yaml
thema:
    logo: /api/public/tenant-assets/logo.svg
    favicon: /api/public/tenant-assets/favicon.png
```

Het bestand staat dan in de map van de gemeente: `<assetmap>/<oin>/logo.svg`. Voor de inrichting op Kubernetes zie [Logo uit een ConfigMap](../hosting-en-configuratie/kubernetes/how-to-tenantthema-argocd.md#logo-uit-een-configmap).

Eisen aan het bestand:

* Het formaat is PNG, JPEG (`.jpg` of `.jpeg`), WebP of SVG.
* Het bestand is hoogstens 256 KiB.
* De naam bestaat uit letters, cijfers, `.`, `_` en `-`, begint met een letter of cijfer, en bevat geen `..` en geen schuine strepen.
* De inhoud moet bij de extensie passen; de extensie alleen telt niet.
* Een SVG bevat geen scripts, geen DOCTYPE en geen verwijzingen naar andere bestanden of websites. Een verwijzing binnen het bestand zelf (`#id`) mag.

Begrenzing:

* Een ontbrekend, ongeldig of te groot bestand weigert het opstarten van de backend. De melding noemt de OIN, niet het pad. Controleer het vooraf met de validator: `--assetmap=<map>`.
* Een nieuwe inhoud onder dezelfde bestandsnaam is na de synchronisatie van de ConfigMap direct zichtbaar. Een andere bestandsnaam in het tenantbestand vraagt een rolling restart.
* Een bestand wordt niet door een virusscanner gehaald. De controle is alleen het formaat, de grootte en, bij een SVG, de inhoud.

### Footerlinks

`thema.footer` is een optioneel blok met vaste sleutels. Elke sleutel is alleen een URL; het label van de link komt uit de vertalingen van de frontend, niet uit het tenantbestand.

**Niet ingesteld betekent niet getoond.** Een sleutel die je weglaat, verschijnt nergens in de portal. Staat er geen enkele link in, dan ontbreekt het blok `theme.footer` in de respons en toont de portal geen footerlinks.

| Sleutel | Label in de portal | Waarde |
|---|---|---|
| `privacy` | Privacy | URL van de privacyverklaring |
| `voorwaarden` | Voorwaarden | URL van de voorwaarden |
| `proclaimer` | Proclaimer | URL van de proclaimer |
| `toegankelijkheid` | Toegankelijkheid | URL van de **eigen toegankelijkheidsverklaring van de gemeente**; verwijs niet naar die van een andere organisatie |
| `cookies` | Cookies | URL van de cookieverklaring |
| `vacatures` | Vacatures | URL van de vacaturepagina |
| `pers` | Pers | URL van de perspagina |
| `telefoon` | Bel ons | `tel:`-link met het telefoonnummer |
| `contactformulier` | Stel een vraag | URL van het contactformulier |

Het contactblok toont `telefoon` en `contactformulier` en verschijnt alleen als een van beide is ingesteld. De contactknop wijst naar `contactformulier`.

```yaml
thema:
    titel: Gemeente Voorbeeld
    footer:
        privacy: https://gemeente.example/privacy
        voorwaarden: https://gemeente.example/voorwaarden
        toegankelijkheid: https://gemeente.example/toegankelijkheid
        cookies: https://gemeente.example/cookies
        telefoon: "tel:+31701234567"
        contactformulier: https://gemeente.example/contact
```

Regels, die het opstarten afdwingt:

* Een juridische link (alle sleutels behalve `telefoon`) is een `https://`-URL zonder spaties.
* `telefoon` is een `tel:`-link zonder spaties.
* Een andere waarde weigert het laden van het tenantbestand met code `ONGELDIGE_WAARDE` op het pad `thema.footer.<sleutel>`. De backend start dan niet. Het JSON-schema (`backend/schema/tenant.schema.json`) legt dezelfde patronen vast, zodat je het ook in CI ziet.

De backend levert de ingestelde links mee in `GET /api/public/frontend` als `theme.footer`: een object van sleutel naar URL, met alleen de ingestelde sleutels.
Een voorbeeld van een design token:

```css
--nlportal-header-bar-background-color: #03801f;
```

Hiermee wordt de kleur van de header bar ingesteld op #03801f. Zie [ADR 0016](../development/adr/0016-stateless-configuratie-en-thema-via-bestanden.md) voor de achtergrond van thema via bestanden.

## Een thema activeren met een theme class

Een NL Design System-thema wordt geactiveerd met een class op het root-element. Zet de feature-eigenschap `nl-portal.frontend.properties.theme-class` (env: `NLPORTAL_FRONTEND_PROPERTIES_THEMECLASS`) op de naam van je thema, bijvoorbeeld `gemeente-theme`. De frontend plaatst die class op het `<html>`-element, conform de [NL Design System-richtlijn](https://nldesignsystem.nl/handboek/developer/thema-maken/) dat de theme class op `<html>` (of `<body>`) hoort, zodat de token-overrides in het hele document doorwerken.

Dit staat los van `thema.stijl` hierboven: die injecteert je token-overrides rechtstreeks. Schrijf die overrides op `:root` als je geen benoemd thema gebruikt; `theme-class` is alleen nodig wanneer je CSS onder een thema-class is gescoped.

## Demothema

Voor demo's heeft NL Portal een thema met het merkpalet van PinkRoccade. Het zit in het frontend-image, maar staat standaard uit: zonder activering blijft de vormgeving Rijkshuisstijl.

### Activeren

Het demothema heeft de theme class `pinkroccade-theme`. Zet die met de eigenschap uit de vorige sectie:

```properties
NLPORTAL_FRONTEND_PROPERTIES_THEMECLASS=pinkroccade-theme
```

* **Docker Compose** — de demo-overlay zet hem al aan. Start de demo vanuit `docker-compose/` met `docker compose -f compose.yaml -f compose.demo.yaml up -d` en het portaal toont het demothema. Met alleen `compose.yaml` zie je Rijkshuisstijl.
* **Helm** — zet `themeClass: pinkroccade-theme` onder `backend.frontendProperties`.
* **Uitzetten** — laat de eigenschap leeg of haal hem weg, herstart de backend en ververs de pagina.

Zo controleer je dat het werkt: in de developer toolbar staat `class="pinkroccade-theme"` op het `<html>`-element, de hoofdtitel is roze en onder de header loopt een blauw-roze kleurverloop.

Het thema staat in `frontend/packages/app/src/styles/pinkroccade-theme.css`. De selector `html.pinkroccade-theme` weegt zwaarder dan `:root`. Het thema wint dus van de standaardtokens, maar ook van overrides die je via `thema.stijl` in het tenantbestand op `:root` zet. Wil je naast het demothema iets bijsturen, schrijf je override dan ook onder `html.pinkroccade-theme`.

### Kleurgebruik

| Kleur | Waarde | Gebruik |
|---|---|---|
| Pink | `#E2007A` | Hoofdtitel (h1), huidige pagina in navigatie en paginering, tabindicator |
| Donkerblauw | `#004A91` | Tussenkoppen, links, knoppen, tabelkoppen, footer |
| Grijs | `#A4A6A7` | Scheidingslijnen (beschrijvingslijsten), nooit tekst |
| Lichtgrijs | `#EEEEEE` | Rustige vlakken: tellerbadge, pagina-index |
| Lichtroze, lichtblauw | `#EC6DD4`, `#53B7ED` | Alleen in de gradiënt |
| Gradiënt | `#53B7ED` → `#A092E1` → `#EC6DD4` | Smalle strook onder de header (in plaats van de gewone onderlijn), nooit achter tekst |

### Contrast

Het thema voldoet aan WCAG 2.2 niveau AA: tekst haalt minstens 4,5:1, onderdelen van de interface minstens 3:1. Daarvoor zijn twee keuzes gemaakt:

* **Grijs `#A4A6A7`** haalt op wit maar 2,4:1 en is daarom geen tekstkleur. Metadata en ondersteunende tekst, zoals de labels in beschrijvingslijsten en de toelichting bij formuliervelden, gebruiken de afgeleide tint `#5F6162` (6,2:1; de test eist hier minstens 5:1). Scheidingslijnen zijn decoratief en vallen niet onder de 3:1-eis, daar mag het merkgrijs wel.
* **Pink** haalt op wit 4,7:1. Dat is genoeg voor koppen en accenten, maar pink is niet bedoeld voor lopende tekst.

Donkerblauw haalt op wit 8,8:1, dus witte tekst op knoppen en in de footer is ruim leesbaar. De test `pinkroccade-theme.test.ts` rekent deze contrasten na en faalt zodra een wijziging in het palet onder de grens komt.

## Contrast controleren

De portal heeft de publieke pagina `/toegankelijkheid`, zonder inloggen bereikbaar. Ze meet in de browser het kleurcontrast van het actieve thema, dus ook wat via `thema.stijl` of eigen CSS is ingesteld. Ze meet vijf kleurparen: tekst, link, knop, footer en focusrand. De focusrand meet ze op een voorbeeldlink met de focusklasse van het design system (dezelfde omtrek als bij toetsenbordfocus, dus de `--denhaag-link-focus-outline-*`-tokens van het thema). Heeft het thema daar geen zichtbare omtrek voor, dan staat het paar als "niet te meten" en krijgt het een neutrale placeholder zonder kleuren. De focus van andere componenten, zoals knoppen, meet ze niet apart. Per paar toont ze een voorbeeld in de gemeten voor- en achtergrondkleur, die kleuren als hexcode in tekst, de gemeten ratio, de vereiste ratio (4,5:1 voor gewone tekst, 3:1 voor onderdelen van de interface), het resultaat en de AAA-waarde (7:1 voor tekst, 4,5:1 voor onderdelen). Bovenaan staan het thema en de datum van meting; de pagina is geschikt om te printen of als PDF op te slaan.

De pagina rapporteert alleen en blokkeert niets. Een falend paar betekent dat de kleuren onder de WCAG-norm blijven. De gemeente beslist zelf of en hoe ze dat oplost, en verantwoordt die keuze.

Wat de pagina niet dekt: achtergrondafbeeldingen en verlopen, hover- en actieve staten, andere pagina's en alle andere WCAG-eisen, zoals toetsenbordbediening, labels en structuur. De pagina is geen toegankelijkheidsverklaring. Overheidsinstanties publiceren volgens het Besluit digitale toegankelijkheid overheid een eigen toegankelijkheidsverklaring; verwijs daarvoor naar de footerlink `toegankelijkheid` (`thema.footer.toegankelijkheid`).

Kleuren komen uit de design tokens van het [NL Design System](https://nldesignsystem.nl/). Pas je tokens aan en controleer daarna op `/toegankelijkheid` of de gekozen kleuren nog voldoen.

## Design tokens vinden

De makkelijkste manier om te achterhalen met welk design token je een bepaald component kunt instellen is door in de [developer toolbar](https://developer.chrome.com/docs/devtools/overview) met de inspector te kijken.

![design-token-voorbeeld](./img/design-token-voorbeeld.png)_Een voorbeeld van het designtoken nlportal-current-page-indicator-background-color_

In het voorbeeld hierboven is een knop geselecteerd. In het omcirkelde deel is zichtbaar dat de achtergrondkleur van de knop wordt ingesteld met het designtoken `nlportal-current-page-indicator-background-color`.

## Geavanceerd: eigen vormgeving via code

Als je de vormgeving wilt beheren in versiebeheer of meer controle nodig hebt, kun je de design tokens ook direct in deze repository aanpassen.

Ga naar het bestand `frontend/packages/app/src/styles/nl-portal-design-tokens.css` en voeg je eigen designtokens toe die de standaard waardes overschrijven. Bouw vervolgens je eigen images met de dev-variant: `docker compose -f compose.yaml -f compose.dev.yaml up -d --build` (vanuit `docker-compose/`).

Zie [Opzetten NL Portal](../hosting-en-configuratie/opzetten-nl-portal.md) voor meer informatie over het forken en bouwen van eigen images.
