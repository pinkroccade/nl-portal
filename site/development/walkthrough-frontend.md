# Walkthrough frontend

Aanvulling op de [algemene walkthrough](./walkthrough.md), voor wie in `frontend/` gaat werken. Je leest hier
hoe de frontend werkt, welke randvoorwaarden gelden, welke techniek erachter zit, hoe inloggen en het NL
Design System zijn ingebouwd en hoe de workspace is opgezet.

::: info Open punten
Waar een doel of keuze nergens is vastgelegd, staat een **Open punt**; ze zijn gebundeld onderaan.
:::

## 1. Wat de frontend doet en niet doet

De frontend is een single-page app (React) die de burger zijn zaken, taken, berichten, producten en
accountgegevens toont. Ze bevat **geen bedrijfslogica en praat met één ding**: de eigen backend, via GraphQL en
enkele REST-aanroepen (`/api/...`), allemaal same-origin. Ze praat nooit zelf met ZGW-bronnen
([arc42 4.2](../architectuur/arc42/04-oplossingsstrategie.md)).

Welke functies zichtbaar zijn, komt uit de backend: bij het opstarten haalt `FrontendConfigProvider` (boven `SessionProvider`, zodat ook de inlogpagina het tenantthema heeft) de
frontend-configuratie (feature-toggles, thema, logo, favicon) op. De frontend verbergt dus wat een tenant niet mag; de
echte afdwinging blijft in de backend ([ADR 0026](./adr/0026-least-functionality-in-een-gedeelde-runtime.md)).
Die ophaling loopt via `loadAndApplyFrontendConfig` (`user-interface/src/utils/frontend-config.ts`):
één gedeelde helper met een time-out en een paar herpogingen. Mislukt het alsnog, dan toont het portaal
een foutscherm met een herhaalknop in plaats van een skelet dat blijft staan.

Per backendmodule meldt de configuratie `modules.<naam>` met `enabled` en `status` (`up`, `degraded`, `unknown`). Onderdelen
die van een module afhangen gebruiken `useModule("<naam>")` of `<ModuleGate module="<naam>">`: bij `enabled: false` verdwijnt het
onderdeel, bij `degraded` blijft het staan met de melding "tijdelijk niet beschikbaar" (`role="status"`), en een module die ontbreekt
geldt als uit. Data van een module haal je op met `useModuleQuery("<naam>", Document, opties)` (of `useModuleLazyQuery` voor een query die je zelf start): die slaat de query over zolang
de module uit staat, gebruikt `errorPolicy: "all"` en geeft elke fout terug als een van vier uitkomsten (module niet beschikbaar,
koppelingsfout, sessie verlopen, onverwacht; `vertaalFout` in `api/src/contexts/fout-taxonomie.ts`). `<ModuleList>` toont laden,
leeg, fout en paginatie op één plek, `<FoutMelding>` een fout buiten een lijst, met het `correlatieId` als referentienummer
([ADR 0028](./adr/0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md)). Ontbreekt een deel van de data (een bron die niet antwoordde, een afgekapte lijst), dan geef je `useModuleQuery` een `onvolledig`-selector mee en toont `<ModuleList>` de lijst met een statusmelding erboven, nooit de lege staat. Een `<SectieFoutgrens>` houdt een fout in één sectie
binnen die sectie. De configuratie ververst zonder timer: bij terugkeer naar het tabblad (hooguit eens per minuut) en direct na een
`MODULE_NOT_AVAILABLE`-fout, een koppelingsfout of een netwerkfout, met `If-None-Match` (een 304 laat de state staan). De foutlink
zit in `ApiProvider` en meldt daar ook een verlopen sessie (401, 403 van de BFF, `UNAUTHENTICATED`);
`FrontendApiProvider` koppelt hem aan `FrontendConfigProvider`. Het contract staat in de
[flagreferentie](../hosting-en-configuratie/feature-flags.md#het-antwoord-van-de-frontend-configuratie).

## 2. Randvoorwaarden en constraints

| Constraint                                        | Gevolg voor jou                                                                                                                                                                  | Bron                                                                                                                                        |
| ------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| De browser krijgt nooit een token                 | Geen token in `localStorage`, geen `Authorization`-header; alleen het sessiecookie. ESLint keurt `localStorage` en `sessionStorage` in `packages/**` af                          | P-02, [ADR 0022](./adr/0022-backend-for-frontend-als-authenticatiepatroon.md)                                                               |
| Muterende aanroepen vragen een CSRF-token         | Gebruik de bestaande `ApiProvider` (die zet de header); een eigen `fetch` zonder `csrfHeaders` krijgt een 403. ESLint keurt kale `fetch` en `XMLHttpRequest` in `packages/**` af | [arc42 8.1](../architectuur/arc42/08-dwarsdoorsnede-concepten.md)                                                                           |
| Alles is same-origin                              | Geen CORS-oplossingen; de nginx van de frontend proxiet naar de backend                                                                                                          | [arc42 7](../architectuur/arc42/07-verdelingszicht.md)                                                                                      |
| Strenge CSP via nginx                             | Geen inline scripts, geen externe scripts of stijlen zonder aanpassing van de nginx-config                                                                                       | arc42 8.1                                                                                                                                   |
| Eén image voor alle tenants                       | Configuratie en thema zijn runtime (`config.js`, backend-config), geen build per klant                                                                                           | [ADR 0016](./adr/0016-stateless-configuratie-en-thema-via-bestanden.md), [ADR 0021](./adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) |
| Toegankelijk volgens WCAG 2.2 AA                  | Semantische HTML, toetsenbordbediening; `eslint-plugin-jsx-a11y` (strict) en axe in de componenttests bewaken een deel, de rest is reviewpunt                                    | [P-11](../architectuur/principes.md)                                                                                                        |
| Teksten via translation-ID's                      | Nooit hardcoded klanttekst; zie "Teksten"                                                                                                                                        | [arc42 8.4](../architectuur/arc42/08-dwarsdoorsnede-concepten.md)                                                                           |
| Sessie verloopt na inactiviteit (maximaal 15 min) | De idle-timer waarschuwt en meldt activiteit (`useActiviteitMelding`); de backend is leidend                                                                                     | `ProtectedApp`                                                                                                                              |

## 3. Techniek

| Gebied        | Keuze                                                                                  |
| ------------- | -------------------------------------------------------------------------------------- |
| UI            | React 19, TypeScript, Vite, Sass-modules (`*.module.scss`)                             |
| Routing       | React Router; routes en menu komen als props binnen via `RouterProvider`               |
| Data          | Apollo Client met gegenereerde typed documenten en hooks (GraphQL Code Generator)      |
| Design system | NL Design System: `@gemeente-denhaag/*` en `@utrecht/*` componenten, design tokens     |
| Teksten       | `react-intl`                                                                           |
| Tests         | Vitest, React Testing Library, `vitest-axe`, mocks onder `src/tests/mock`              |
| Kwaliteit     | ESLint (incl. a11y strict), Stylelint, Prettier, `tsc`; Husky + lint-staged bij commit |
| Pakketbeheer  | pnpm-workspace, Node 24, pnpm 11                                                       |

Versies staan in de `package.json`-bestanden; ze zijn hier bewust niet overgenomen.

## 4. Opzet van de workspace

```
frontend/packages/
  api/             GraphQL-client, queries, gegenereerde hooks, ApiProvider
  authentication/  sessie tegen de backend: sessie-ophalen, CSRF, in- en uitloggen, idle-timer
  localization/    vertalingen en i18n-provider
  user-interface/  pagina's, componenten, contexten, routing-provider (het grootste pakket)
  app/             de te leveren app: samenstelling, routes, menu, thema-tokens, config
```

Afhankelijkheid: `app` importeert de vier bibliotheken als `workspace:*`; die bevatten zelf geen
gedeelde logica. `user-interface` leunt op `api`; `api` leunt op `authentication` voor de CSRF-header.
ESLint bewaakt die richting (`app` → `user-interface` → `api` → `authentication`; `localization` is een blad;
een library importeert `app` nooit) en verbiedt cycli tussen bronbestanden (`import/no-cycle`, ook voor TypeScript; een cyclus tussen packages vangt de
richtingsregel, want kale package-imports lossen op naar `dist` en niet naar de bron). De toegestane lijst staat in
`frontend/eslint-rules/package-direction.mjs`; een nieuwe afhankelijkheid vraagt een wijziging daar, met een test in
`package-boundaries.test.ts`, en alleen als de architectuur zelf verandert.

### De opstartketen

`app/src/Index.tsx` verifieert de runtime-config (`window.GRAPHQL_URI`, `window.REST_URI`, gezet door
`public/config.js`, in de container gegenereerd uit `config.template.js`) en rendert `RouterProvider` met
routes en menu. `App.tsx` nest de providers, van buiten naar binnen:

`LocalizationProvider` → `FrontendConfigProvider` → `SessionProvider` → `FrontendApiProvider` (de `ApiProvider`) → `NotificationProvider` → `UserProvider` →
`AppProvider` → `CustomLayout`

Wie een pagina, route of menu-item toevoegt, doet dat in `app/src/constants/` (`routes`, `menu-items`) en
schrijft de pagina in `user-interface/src/pages/`.

Uitzondering: de publieke route `/toegankelijkheid` (`paths.toegankelijkheid`) staat in `App.tsx` buiten
`SessionProvider` en de ingelogde layout, zodat ze zonder inloggen bereikbaar is. Die tak houdt alleen
`LocalizationProvider` en `FrontendConfigProvider` over, voor thema en vertalingen. De pagina
(`ToegankelijkheidPage.tsx`) meet het kleurcontrast met de module `user-interface/src/utils/contrast.ts` (de
WCAG-berekening, bibliotheek `culori`) en `contrast-meting.ts` (het lezen van de berekende browserstijlen). De pagina staat in dezelfde gecentreerde container van het design system (`ResponsiveContent`, `denhaag-page-content`) als de ingelogde pagina's.

## 5. Authenticatie in de frontend

De backend is de enige OIDC-client; de frontend houdt zich alleen bezig met de sessie
(`packages/authentication/src/session/sessie.ts`):

1. `SessionProvider` vraagt `GET /api/public/sessie`. Het antwoord zegt of je bent ingelogd, via welk
   inlogmiddel, hoe lang de sessie nog loopt en, als je niet bent ingelogd, het `loginPad` en de beschikbare
   inlogmiddelen. Er staan geen tokens of BSN in.
2. Niet ingelogd: `SessionProvider` brengt de bezoeker naar de publieke route `/inloggen`, met de oorspronkelijke
   deeplink als `returnTo` (alleen een relatief pad binnen het portaal; `veiligReturnPad`, dezelfde regel als de
   backend). Ook met één inlogmiddel gebeurt dat niet automatisch, zodat uitloggen (de backend eindigt op `/`)
   op `/inloggen` uitkomt. De pagina (`LoginPagina.tsx`) volgt het Den Haag-loginsjabloon: de organisatienaam (bericht `auth.login.organisatie`
   in `CUSTOM_MESSAGES`), de kop "Inloggen", als `digid-machtigen` actief is de link "Log in plaats hiervan in als gemachtigde",
   een melding en een kaart per actief `inlogmiddel` (logo, kop "Inloggen met ...", ondertitel, knop "Inloggen" met pijl). Een
   inactief middel staat niet in de DOM. Gebruikersnaam en wachtwoord is geen kaart maar een platte link onder de kaarten, alleen
   als `gebruikersnaam` in de actieve inlogmiddelen staat (in productie weigert de tenantconfig-validatie het middel; de BFF
   weigert het bij start en callback). Er is geen feature flag en geen pad dat het middel direct start. De DigiD-kaart heeft de voettekst "Geen DigiD? Vraag DigiD aan" met een link naar
   digid.nl, zonder nieuw tabblad en zonder extern-pictogram. Een klik navigeert in hetzelfde venster naar de backend (`loginUrl`), die de OIDC-flow met Keycloak doet.
   `?error=access_denied` geeft de annuleringsmelding, elke andere fout of `?inloggen=mislukt` de vaste foutmelding. Een
   bezoeker met een sessie die op `/inloggen` komt, gaat meteen door naar het `returnTo`-doel.
3. Ingelogd: `ProtectedApp` toont de app met een inactiviteitstimer.
4. Elke GraphQL-aanroep gaat met `credentials: "same-origin"` en `X-XSRF-TOKEN` (uit het cookie
   `__Host-XSRF-TOKEN`, alleen naar dezelfde origin). Een `401` of `UNAUTHENTICATED` in het GraphQL-antwoord
   (HTTP 200!) markeert de sessie als verlopen.
5. Uitloggen is een formulier-`POST /logout` met CSRF, geen `fetch`: het antwoord is een redirect naar
   Keycloak.

Details van de backendkant staan in [arc42 8.1](../architectuur/arc42/08-dwarsdoorsnede-concepten.md) en
[ADR 0024](./adr/0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md).

## 6. NL Design System en vormgeving

- Componenten komen uit `@gemeente-denhaag/*` (Den Haag) en `@utrecht/*`, op basis van het
  [NL Design System](https://nldesignsystem.nl/). Gebruik eerst een bestaand component voordat je een eigen
  bouwt.
- Vormgeving loopt via **design tokens** (CSS custom properties): de basis uit `@gemeente-denhaag/design-tokens`,
  daarbovenop `app/src/styles/nl-portal-design-tokens.css` met NL Portal-tokens (`--nlportal-...`).
- Een gemeente past de stijl runtime aan zonder code: logo en token-CSS via backend-configuratie, en een
  thema-class op `<html>`. Zie [Eigen vormgeving](../gebruik-en-inrichting/eigen-vormgeving.md).
- Nieuwe stijl hoort dus in tokens, niet als harde kleur of maat in een component, anders is hij niet per
  tenant aan te passen. Stylelint dwingt dat af voor `*.module.css` en `*.module.scss`: geen hexkleur
  (`color-no-hex`), geen vast lettertype (alleen `var(...)` of `inherit`) en geen harde lengte, lettergewicht of kleurfunctie voor spacing, lettergrootte,
  hoekafronding en kleur. Gebruik een token (bijvoorbeeld `var(--denhaag-size-200)`, `var(--nlportal-font-family-text)` of
  `var(--denhaag-font-weight-bold)`). Een test op `LoginPagina` bewaakt dat de inlogpagina de `denhaag-card-*`-klassen rendert; de gemeten maten staan in [Inlogpagina: meting tegen de Den Haag-story](./inlogpagina-meting.md).

## 7. Teksten en meertaligheid

`LocalizationProvider` laadt standaardberichten uit `packages/localization` en voegt de `customMessages`
van de app toe (`app/src/i18n/custom-messages`). Componenten gebruiken `intl.formatMessage({ id })` of
`<FormattedMessage>`; paginatitels gebruiken `pageTitles.<sleutel>`. Een gemeente kan teksten overschrijven
via de custom messages.

Twee controles bewaken dit. Lint (`nl-portal/geen-letterlijke-tekst`, `eslint-rules/gebruikerstekst.mjs`) weigert letterlijke tekst in JSX buiten tests; een bewust letterlijke waarde schrijf je als expressie (`{"NL Portal"}`). De test `packages/localization/src/tests/i18n/sleutelpariteit.test.ts` faalt als `nl-nl` en `en-gb` niet dezelfde sleutels hebben of een vertaling leeg is. Letterlijke tekst in een prop (`placeholder`, `aria-label`) vangt lint niet: dat blijft reviewpunt.

## 8. Voorbeeld: een pagina volgen

Het zaken-overzicht (`user-interface/src/pages/CasesPage.tsx`) als referentie. De pagina is alleen rendering; de toestand zit in de hook:

1. De hook `useZakenLijst` (`user-interface/src/hooks/useZakenLijst.ts`) roept twee keer `useModuleQuery("zaken", GetZakenDocument, { variables })` aan, één voor lopende en één voor afgeronde zaken. Het document komt uit `@nl-portal/nl-portal-api`. De query vraagt ook `ontbrekendeBronnen` op en de hook geeft die als `onvolledig` door (selector `onvolledig` van `useModuleQuery`); `CasesPage` geeft `onvolledig` en `onOpnieuw` aan `ModuleList`, dat de melding boven de lijst toont. Een lege lijst met een ontbrekende bron toont nooit "geen zaken"; het overzicht (`OverviewPage`) deelt selector en teksten via `utils/zaken-onvolledig.ts`. `useModuleQuery` zet geen `fetchPolicy`, dus geldt Apollo's `cache-first`: de lijst is binnen de sessie gecachet en "Opnieuw proberen" haalt hem van het netwerk. De hook houdt ook het tabblad, de zoekterm en de paginaindex bij, en kiest de zoekparameter op basis van de feature-toggle `casesPartialSearchEnabled` uit `AppContext`.
2. De query staat in `api/src/queries/get-zaken.ts` en haalt de velden op via het fragment `ZaakLijstItem`; de getypeerde resultaten zijn `ZaakLijstItemFragment` uit de codegen. `mise run frontend:codegen` genereert de types en documenten. De gegenereerde uitvoer is gecommit; codegen leest de schemabestanden van de backend, een draaiende backend is niet nodig.
3. `CasesPage` geeft de hook weer met de generieke `components/ModuleList` en een `renderItem` die per zaak een `Case` toont. `Case` gebruikt het type `CaseItem` (het fragment, met een optionele `status`); stijl staat in `*.module.scss`.
4. Het zaakdetail staat op `/zaken/<bronsleutel>/<uuid>` (`/zaken/zaak/<uuid>` blijft de hoofdbron). `zaakPad` en `zaakDocumentPad` (`api/src/zaak-identiteit`) bouwen de paden; `CaseDetailsPage` geeft de bron uit de route door aan `getZaak(id, bron)` en toont `Zaak.bron.label` als veld. `paths.case(id, bron?)` heeft daarvoor een optionele tweede parameter. `zaakCacheSleutel` (Apollo-`keyFields`) en `zaakLijstSleutel` (React-`key`) nemen de bron mee: dezelfde uuid in twee bronnen zijn twee verschillende zaken.
5. Mocks en tests staan onder `user-interface/src/tests`; de hook heeft een eigen test in `tests/hooks/useZakenLijst.test.tsx`.

Het vervolg van deze flow aan backendkant staat in de
[algemene walkthrough, voorbeeldslice](./walkthrough.md#voorbeeldslice-het-zaken-overzicht).

## 9. Lokaal draaien en testen

```shell
mise run frontend:test    # vitest, workspace-breed
mise run frontend:lint    # ESLint en Stylelint
mise run frontend:check   # CI-poort: bouwen, lint, typecheck, test, Prettier, bundelbudget
```

Toegankelijkheid in tests: `itIsAccessible(() => <MijnComponent />)` uit `src/tests/axe.tsx` registreert één test die de gerenderde UI door axe haalt en faalt bij elke overtreding (WCAG-regels en best practices). Contrast (`color-contrast`) en kopvolgorde (`heading-order`) staan uit: jsdom kent geen kleuren, en de Alert van het ontwerpsysteem rendert een vaste h4. Contrast en kopniveaus blijven reviewpunt (P-11). Geef een nieuw component of pagina één zo'n regel in zijn testbestand.

Bundelbudget: `mise run frontend:bundelbudget` (onderdeel van `frontend:check`) toetst de gzip-grootte per package aan `frontend/bundelbudget.json` en toont de huidige maat. Bij een overschrijding noemt de melding het package en de toename; een nieuwe runtime-dependency is meestal de oorzaak (een library meet alleen eigen code: haar dependencies zijn geëxternaliseerd en tellen mee in `app`). Een leeg buildresultaat of een package in `frontend/packages` zonder budgetregel laat de check falen; een package zonder bundel (zoals `e2e`) krijgt een `uitgezonderd`-regel met reden. Verhogen van een budget doe je in dezelfde PR, met reden.

In `frontend/`: `pnpm install`, dan `pnpm dev` (de app op poort 3000; bibliotheken in watch-modus). Er moet een backend en Keycloak draaien (`mise run dev:diensten`). Zie
[frontend/README.md](https://github.com/pinkroccade/nl-portal/blob/main/frontend/README.md).

## Open punten

1. **Persoon en bedrijf zonder module:** de BRP- en KvK-queries in `UserContext` lopen via `useModuleLazyQuery` zonder modulenaam, omdat
   `brp` en `kvk` (nog) geen modules in de frontendconfiguratie zijn; ze zijn dus niet per gemeente te verbergen. De digitale
   adressen volgen `openklant` en horen op termijn bij communicatievoorkeuren. `ProductDecisionList` en `usePaymentRegistration`
   houden bewust `useLazyQuery` (zie [ADR 0028](./adr/0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md)).
2. **Uitbreidbaarheid voor gemeenten:** wat een gemeente mag aanpassen (tokens, teksten, logo) is beschreven;
   wat ze aan pagina's en routes mogen toevoegen zonder fork is dat niet.
3. **WCAG-niveau:** P-11 noemt AA als eis en AAA als streven; het is niet vastgelegd welke pagina's AAA
   moeten halen.
4. **Productiestatus van de eigen inlogpagina:** de inlogpagina met een kaart per inlogmiddel is net gebouwd
   (#491); de browsertoets van de sessiecookie staat open (zie arc42 8.1, #524).
