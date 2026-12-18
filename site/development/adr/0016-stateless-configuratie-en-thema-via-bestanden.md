# 16. Stateless configuratie en thema via bestanden, zonder configuration panel

## Status

Geaccepteerd op 2026-11-21, samen met [ADR 0021](./0021-gedeelde-multi-tenant-runtime-met-cellen.md), met deze
wijzigingen:

- **Punt 2 is vervangen door ADR 0021.** Eén deployment bedient meerdere gemeenten (tenants); de tenant wordt
  per request uit het hostdomein afgeleid. Het alternatief "Tenant-resolutie per request" is daarmee gekozen.
- **Punt 6 is aangepast.** "Geen hot reload" blijft staan. "Geen Reloader" vervalt: een checksum-annotatie
  dekt alleen wat Helm rendert, en voor secrets die de External Secrets Operator roteert is Stakater Reloader
  of een gelijkwaardig mechanisme nodig dat een rolling restart afdwingt (ADR 0021 besluit 5). De keuze
  volgt bij de Helm-chart (#191). "Module aan/uit blijft een opstart-keuze" geldt niet meer: de module is
  beschikbaar per tenant via een permission-flag (ADR 0021 besluit 4.3, ADR 0020).
- **De frontend-`app-dev` is vervallen (#871).** Punten 9 en 10 gelden voor `app`; waar de context en punt
  12 `app-dev` noemen, beschrijven ze de stand van toen.
- **Punt 3 is voor de stijl aangepast (2026-12-08, #902).** De stijl is geen apart asset achter een `<link>`,
  maar CSS-tekst in het tenantbestand (`thema.stijl`). `/public/frontend` levert die tekst mee en de frontend
  zet hem in één inline `<style>` met de CSP-nonce van de pagina (`applyFrontendTheme`). Redenen: het
  tenantbestand is al de ene bron per tenant (ADR 0021); een asset-endpoint per tenant met versie of hash
  vraagt backendcode die een kleine stylesheet niet terugverdient; en de pagina heeft de nonce al voor de
  scripts. Gevolgen: de CSP houdt `style-src 'self' 'nonce-…'`, zonder `'unsafe-inline'`. Externe bronnen
  via `@import` of `url()` blokkeert de CSP (`default-src 'self'`, `img-src 'self' data:`), ook zolang de CSS-controle
  uit punt 8 er nog niet is. Voor de stijl is het alternatief "Logo en CSS inline houden als property"
  daarmee toch gekozen. Het logo valt buiten deze wijziging.
- **Punt 8 is aangepast: eerst een pagina, dan pas een validator (2026-12-18, #1325).** Het contrast van het
  actieve thema wordt eerst zichtbaar gemaakt op de publieke pagina `/toegankelijkheid`. Die meet in de browser de
  berekende stijlen van een vaste lijst kleurparen (tekst, link, knop, footer, focus), dus ook wat via `var()`-ketens
  en `thema.stijl` binnenkomt, en toont ratio, vereiste ratio en resultaat (WCAG 2.2 AA, met de AAA-waarde ernaast).
  De pagina rapporteert alleen en blokkeert niets: de gemeente besluit en verantwoordt zelf. Een validator die het
  opstarten of de build laat falen op contrast blijft een open vervolgvraag; tot die er is, bewaakt alleen de pagina
  (en voor het demothema `pinkroccade-theme.test.ts`) het contrast.

De overige punten (config-files, thema als bestand, fail-fast, validatie, preview, reikwijdte look & feel)
gelden ongewijzigd, maar per tenant: de waarden staan in het tenantbestand.

## Context

NL Portal (Pink Edition) is stateless (ADR 0013). Upstream kent een Ritense *configuration panel*: een
aparte service met database die via Spring Cloud Config modules, frontend-toggles, thema (logo en CSS)
en koppelingen aanlevert, en na een wijziging een refresh of restart aanroept. Pink richt dat panel
niet in. Elke omgeving moet wel qua logo en look & feel aanpasbaar zijn voor de herkenbaarheid van de
gemeente. Wijzigingen mogen via een rolling restart lopen; hot reload is niet nodig.

Bij onderzoek bleek dat het thema in de backend en de frontend al grotendeels bestaat:
`nl-portal.frontend.theme.style` en `.logo`, `properties.themeClass`, en `GET /public/frontend`. De
frontend gebruikt `theme.logo` al in `CustomLayout` (`app`, `app-dev`) en `UnexpectedErrorPage`, met het
statische NL Portal-logo als fallback. Wat ontbreekt is een bruikbare invulling: grote logo's en CSS als
property-string, alt-tekst, favicon, validatie en een manier om vooraf te zien hoe het eruitziet.

## Beslissing

1. **Eén bron per omgeving: config-files.** Thema, frontend-teksten en -URL's en module-instellingen
   komen uit Spring-properties in bestanden die per deployment worden geladen (`spring.config.import`,
   bijvoorbeeld uit een ConfigMap). Er is geen runtime-bron: geen database, config-server of panel.
   Compatibiliteit met de panel-sleutels is geen doel.
2. **Eén deployment is één gemeente.** De tenant blijft `default`; er komt geen tenant-resolutie per
   request. Meerdere gemeenten betekent meerdere deployments met elk een eigen set bestanden.
3. **Logo en stijl als bestand.** De backend leest `theme.logo-file` en `theme.style-file` bij opstart en
   serveert ze als eigen assets met cache-headers en een versie of hash. `/public/frontend` bevat alleen
   de URL's. Een `<link>` naar de stijl maakt de CSP-nonce voor thema-CSS overbodig.
4. **Fail-fast bij opstart.** Een geconfigureerd maar ontbrekend of ongeldig logo- of stijlbestand, of een
   ontbrekende verplichte koppeling-URL, laat de pod niet starten. Terugvallen op het standaardthema
   gebeurt alleen als het bestand niet is geconfigureerd.
5. **Secrets gescheiden.** Secrets komen uit een Kubernetes Secret of Vault, in aparte bestanden met
   eigen rechten, nooit in de ConfigMap met thema en teksten en nooit in een flag-systeem (ADR 0014).
6. **Geen hot reload.** De Helm-chart zet een checksum-annotatie van de config op de Deployment, zodat
   een wijziging een rolling restart afdwingt. Geen Reloader en geen `/actuator/refresh`. Module aan/uit
   blijft een opstart-keuze; #157 is hiervoor niet nodig.
7. **Onderhoudsmelding via flagd.** Ook deze wijziging landt via een rolling update (ADR 0014, besluit 7).
   Hij wordt een string- of JSON-flag in flagd; `FeatureFlag` wordt daarvoor uitgebreid voorbij
   boolean-only. De properties `overviewMaintenanceAlert*` vervallen (ADR 0012).
8. **Validatie in één component, op twee plekken.** Dezelfde validator draait bij opstart en in CI.
   Hij controleert verplichte sleutels, CSS (geen `@import` of externe `url()` vanwege de CSP) en
   logo-type en -grootte, en het WCAG-contrast (AA: 4,5:1 voor tekst, 3:1 voor UI-elementen en focus)
   van een vaste lijst kleurparen uit de design tokens. Een contrastfout faalt de build.
9. **Gerenderd contrast in CI.** Een axe-core-run (`color-contrast`) tegen `app` met de config van de
   omgeving, op een vaste set kernpagina's. Faalt de build zodra de set stabiel is. Bestaat de
   axe-infrastructuur nog niet, dan is dit een eigen ticket en geldt in de tussentijd laag 8 plus de
   preview.
10. **Preview vóór deploy.** Een thema bekijk je lokaal of in een preview-omgeving door de backend en
    `app` te starten met de config-file van die gemeente. Geen Storybook per thema.
11. **Reikwijdte look & feel.** Logo (met configureerbare alt-tekst en `aria-label`), `themeClass`,
    design tokens in CSS, favicon en paginatitel. Taal-overrides per gemeente vallen buiten deze ADR.
12. **Logo komt uit de context.** `Layout.tsx` leest het thema-logo zelf uit `AppContext`; de
    `headerLogo`-prop blijft als expliciete override. De dubbele fallback in `CustomLayout` (`app`,
    `app-dev`) en `UnexpectedErrorPage` verdwijnt, zodat ook eigen apps op de library het thema krijgen.

## Overwogen alternatieven

- **Een eigen configuratieservice met database (panel of nieuw):** geeft een UI en live wijzigen, maar
  breekt ADR 0013, voegt een kritieke afhankelijkheid toe en bewaart secrets en wijzigingshistorie
  buiten Git.
- **Thema in flagd:** flagd is voor gedrag, niet voor grote assets, en een thema hoort bij de omgeving,
  niet bij een gebruikerscontext.
- **Logo en CSS inline houden als property:** werkt, maar blaast `/public/frontend` op bij elke
  paginalading en maakt de config-file slecht leesbaar.
- **Reloader of hot reload:** meer bewegende delen; rolling restarts volstaan en zijn expliciet en
  controleerbaar.
- **Tenant-resolutie per request:** pas nodig bij één deployment voor meerdere gemeenten; dat is nu geen eis.

## Gevolgen

- Een kleine backend-uitbreiding: `theme.*-file`, asset-endpoints, validator en fail-fast.
- Wijzigingen aan thema of koppelingen lopen via een PR op de config-repository (Git is de audit-log) en
  een rolling restart. Er is geen UI om te wijzigen; het vervangt de panel-UI door CI-validatie en preview.
- Gemeenten leveren hun thema aan als bestanden (SVG of PNG, CSS met design tokens); dat vraagt een
  korte handleiding onder Gebruik & inrichting.
- Alle instellingen, de onderhoudsmelding inbegrepen, kosten een rolling update. Dat is bewust.
- De CSP wordt strenger voor thema-CSS: alleen eigen assets, geen externe bronnen.
- Open uitwerking voor de spec: formaat en locatie van de lijst contrastparen, welke kernpagina's axe
  afdekt, en of het asset-endpoint onder `/public` of een eigen pad komt.
