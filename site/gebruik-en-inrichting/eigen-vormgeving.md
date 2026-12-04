---
status: needs-review
---

# Eigen vormgeving

NL Portal is opgebouwd met componenten gebaseerd op het [NL design system](https://nldesignsystem.nl/). Om je eigen NL Portal vorm te geven volgens de huisstijl kun je designtokens gebruiken. Designtokens zijn kleine stukjes van het designsysteem die ontwerpbeslissingen vertegenwoordigen zoals kleuren en lettertypes.

![eigen-vormgeving](./img/eigen-vormgeving.png)_Drie verschillende klantportalen met verschillende vormgeving door middel van design tokens_

## Via het tenantbestand

De eenvoudigste manier om de huisstijl aan te passen is het onderdeel `thema` van het tenantbestand, zonder code aan te passen. Elke gemeente (tenant) heeft zijn eigen thema; de backend levert het aan de frontend via `GET /api/public/frontend` (`theme`):

* **Titel** — `thema.titel` (verplicht), als `theme.title`.
* **Logo** — `thema.logo` vervangt het standaard logo door je eigen organisatielogo, als `theme.logo`.
* **Favicon** — `thema.favicon`, als `theme.favicon`.
* **Design tokens** — `thema.stijl` bevat CSS waarin je design tokens toevoegt of overschrijft, als `theme.style`.

`titel` en `favicon` staan al in de backendrespons, maar de frontend past ze nog niet toe: de titel, het favicon en het manifest in `index.html` zijn statisch (vervolg: #835).

De oude, voor alle gemeenten gelijke property `nl-portal.frontend.theme` (`logo` en `style`, ook als omgevingsvariabele `NLPORTAL_FRONTEND_THEME_*`) is vervallen: staat die nog in de configuratie, dan weigert de backend op te starten met een verwijzing naar het tenantbestand. Zie [Tenantbestand, flag en secret store](../hosting-en-configuratie/tenantbestand-flag-en-secret-store.md) voor de opbouw van het bestand.

Een voorbeeld van een design token:

```css
--nlportal-header-bar-background-color: #03801f;
```

Hiermee wordt de kleur van de header bar ingesteld op #03801f. Zie [ADR 0016](../development/adr/0016-stateless-configuratie-en-thema-via-bestanden.md) voor de achtergrond van thema via bestanden.

## Een thema activeren met een theme class

Een NL Design System-thema wordt geactiveerd met een class op het root-element. Zet de feature-eigenschap `nl-portal.frontend.properties.theme-class` (env: `NLPORTAL_FRONTEND_PROPERTIES_THEMECLASS`) op de naam van je thema, bijvoorbeeld `denhaag-theme`. De frontend plaatst die class op het `<html>`-element, conform de [NL Design System-richtlijn](https://nldesignsystem.nl/handboek/developer/thema-maken/) dat de theme class op `<html>` (of `<body>`) hoort, zodat de token-overrides in het hele document doorwerken.

Dit staat los van `thema.stijl` hierboven: die injecteert je token-overrides rechtstreeks. Schrijf die overrides op `:root` als je geen benoemd thema gebruikt; `theme-class` is alleen nodig wanneer je CSS onder een thema-class is gescoped.

## Design tokens vinden

De makkelijkste manier om te achterhalen met welk design token je een bepaald component kunt instellen is door in de [developer toolbar](https://developer.chrome.com/docs/devtools/overview) met de inspector te kijken.

![design-token-voorbeeld](./img/design-token-voorbeeld.png)_Een voorbeeld van het designtoken nlportal-current-page-indicator-background-color_

In het voorbeeld hierboven is een knop geselecteerd. In het omcirkelde deel is zichtbaar dat de achtergrondkleur van de knop wordt ingesteld met het designtoken `nlportal-current-page-indicator-background-color`.

## Geavanceerd: eigen vormgeving via code

Als je de vormgeving wilt beheren in versiebeheer of meer controle nodig hebt, kun je de design tokens ook direct in deze repository aanpassen.

Ga naar het bestand `frontend/packages/app/src/styles/nl-portal-design-tokens.css` en voeg je eigen designtokens toe die de standaard waardes overschrijven. Bouw vervolgens je eigen images met de dev-variant: `docker compose -f compose.yaml -f compose.dev.yaml up -d --build` (vanuit `docker-compose/`).

Zie [Opzetten NL Portal](../hosting-en-configuratie/opzetten-nl-portal.md) voor meer informatie over het forken en bouwen van eigen images.
