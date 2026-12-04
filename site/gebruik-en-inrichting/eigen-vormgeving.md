---
status: needs-review
---

# Eigen vormgeving

NL Portal is opgebouwd met componenten gebaseerd op het [NL design system](https://nldesignsystem.nl/). Om je eigen NL Portal vorm te geven volgens de huisstijl kun je designtokens gebruiken. Designtokens zijn kleine stukjes van het designsysteem die ontwerpbeslissingen vertegenwoordigen zoals kleuren en lettertypes.

![eigen-vormgeving](./img/eigen-vormgeving.png)_Drie verschillende klantportalen met verschillende vormgeving door middel van design tokens_

## Via configuratie

De eenvoudigste manier om de huisstijl aan te passen is via de backend-configuratie, zonder code aan te passen:

* **Logo** — `nl-portal.frontend.theme.logo` (env: `NLPORTAL_FRONTEND_THEME_LOGO`) vervangt het standaard logo door je eigen organisatielogo.
* **Design tokens** — `nl-portal.frontend.theme.style` (env: `NLPORTAL_FRONTEND_THEME_STYLE`) bevat CSS waarin je design tokens toevoegt of overschrijft.

Een voorbeeld van een design token:

```css
--nlportal-header-bar-background-color: #03801f;
```

Hiermee wordt de kleur van de header bar ingesteld op #03801f. Zie [ADR 0016](../development/adr/0016-stateless-configuratie-en-thema-via-bestanden.md) voor de bedoelde uitwerking met logo en stijl als bestand.

## Een thema activeren met een theme class

Een NL Design System-thema wordt geactiveerd met een class op het root-element. Zet de feature-eigenschap `nl-portal.frontend.properties.theme-class` (env: `NLPORTAL_FRONTEND_PROPERTIES_THEMECLASS`) op de naam van je thema, bijvoorbeeld `denhaag-theme`. De frontend plaatst die class op het `<html>`-element, conform de [NL Design System-richtlijn](https://nldesignsystem.nl/handboek/developer/thema-maken/) dat de theme class op `<html>` (of `<body>`) hoort, zodat de token-overrides in het hele document doorwerken.

Dit staat los van de style-eigenschap hierboven: die injecteert je token-overrides rechtstreeks. Schrijf die overrides op `:root` als je geen benoemd thema gebruikt; `theme-class` is alleen nodig wanneer je CSS onder een thema-class is gescoped.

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

Het thema staat in `frontend/packages/app/src/styles/pinkroccade-theme.css`. De selector `html.pinkroccade-theme` weegt zwaarder dan `:root`. Het thema wint dus van de standaardtokens, maar ook van overrides die je via `NLPORTAL_FRONTEND_THEME_STYLE` op `:root` zet. Wil je naast het demothema iets bijsturen, schrijf je override dan ook onder `html.pinkroccade-theme`.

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

## Design tokens vinden

De makkelijkste manier om te achterhalen met welk design token je een bepaald component kunt instellen is door in de [developer toolbar](https://developer.chrome.com/docs/devtools/overview) met de inspector te kijken.

![design-token-voorbeeld](./img/design-token-voorbeeld.png)_Een voorbeeld van het designtoken nlportal-current-page-indicator-background-color_

In het voorbeeld hierboven is een knop geselecteerd. In het omcirkelde deel is zichtbaar dat de achtergrondkleur van de knop wordt ingesteld met het designtoken `nlportal-current-page-indicator-background-color`.

## Geavanceerd: eigen vormgeving via code

Als je de vormgeving wilt beheren in versiebeheer of meer controle nodig hebt, kun je de design tokens ook direct in deze repository aanpassen.

Ga naar het bestand `frontend/packages/app/src/styles/nl-portal-design-tokens.css` en voeg je eigen designtokens toe die de standaard waardes overschrijven. Bouw vervolgens je eigen images met de dev-variant: `docker compose -f compose.yaml -f compose.dev.yaml up -d --build` (vanuit `docker-compose/`).

Zie [Opzetten NL Portal](../hosting-en-configuratie/opzetten-nl-portal.md) voor meer informatie over het forken en bouwen van eigen images.
