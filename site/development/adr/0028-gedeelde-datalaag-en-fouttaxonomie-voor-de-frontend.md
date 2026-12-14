# 28. Gedeelde datalaag en fouttaxonomie voor de frontend

## Status

Geaccepteerd en gebouwd in #712 (onderdeel van epic [#663](https://github.com/pinkroccade/nl-portal/issues/663)); zie
"Uitwerking bij de bouw" onderaan. Het besluit wachtte op [#665](https://github.com/pinkroccade/nl-portal/issues/665) (modulestatus en ETag in
`GET /api/public/frontend`) en [#666](https://github.com/pinkroccade/nl-portal/issues/666) (frontend gebruikt de modules,
verbergt onderdelen en toont "tijdelijk niet beschikbaar"), zodat de hook de fouttaxonomie meteen goed implementeert in
plaats van dat er later een laag overheen moet. Werkt besluit 3 van #663 ("`degraded` blijft zichtbaar") uit voor de
datalaag.

## Context

De frontend heeft geen gedeelde datalaag en geen fouttaxonomie. Gemeten op `main` (2026-12-05, zonder tests):

- **27 `useQuery`/`useLazyQuery`-aanroepen** in 17 bestanden: 12 pagina's, 2 contexten
  (`frontend/packages/user-interface/src/contexts/AppContext.tsx:85`, `UserContext.tsx:52-56`), 2 componenten
  (`components/ProductFetchList.tsx:46`, `ProductDecisionList.tsx:33`) en 1 hook (`hooks/usePaymentRegistration.tsx:31`).
  Het ticket noemt er ongeveer 28; ik kom op 27 en heb het verschil niet kunnen terugvinden.
- **Vier bijna-identieke lijstcomponenten.** `CasesList`, `TasksList`, `MessagesList` en `ProductsList` (allemaal onder
  `frontend/packages/user-interface/src/components/`) hebben hetzelfde `if (!loading) { if (error) ...; if (leeg) ... }`-blok
  (`CasesList.tsx:80-98`, `TasksList.tsx:76`, `MessagesList.tsx:57`, `ProductsList.tsx:75`), dezelfde skeletonlus en
  hetzelfde `Pagination`-blok (`CasesList.tsx:125`, `TasksList.tsx:111`, `MessagesList.tsx:104`, `ProductsList.tsx:110`).
  Alleen de itemcomponent en de vertaalsleutels verschillen.
- **Twee Skeleton-implementaties.** `CasesList.tsx:17`, `DecisionsList.tsx:20`, `DescriptionListDetail.tsx:17` en
  `StatusHistory.tsx:24` gebruiken `react-loading-skeleton` direct; de overige lijsten gebruiken de lokale
  `components/Skeleton.tsx`, die er een `aria-busy`-wrapper met label omheen zet. De directe variant mist die
  toegankelijkheidslaag.
- **Fouten verdwijnen.** In `pages/` staan 13 `console.error`-aanroepen (onder meer `CasesPage.tsx:75,91,106`,
  `MessagesPage.tsx:36,44`, `TasksPage.tsx:37,46`) en `ProductsPage.tsx:41` heeft nog een `console.log`;
  `ProductsPage.tsx:37` meldt een fout over "tasks" terwijl de pagina producten ophaalt.
- **Er is geen `errorLink`, `errorPolicy` of `defaultOptions`.** `ApolloClient` wordt in
  `frontend/packages/api/src/contexts/ApiContext.tsx:107-110` met alleen `cache` en `link` gemaakt. Een zoekopdracht in
  `frontend/packages` op die termen vindt niets.
- **De frontend kent de backendcodes niet.** Een zoekopdracht naar `MODULE_NOT_AVAILABLE`, `KOPPELING_FOUT`,
  `correlatieId`, `TENANT_ONTBREEKT` en `ENDPOINT_NIET_GEREGISTREERD` in `frontend/` vindt alleen een e2e-test
  (`packages/e2e/tests/tenants.spec.ts:294-299`), geen productiecode. Alles valt samen in één boolean `error` en één
  generieke tekst (`*.fetchError` in `packages/localization/src/i18n/messages/nl-nl.ts`, bijvoorbeeld regel 101).
- **Alleen 401 en `UNAUTHENTICATED` hebben een globale reactie**, als neveneffect in de eigen `fetch` van `ApiProvider`
  (`ApiContext.tsx:97-98` roept `markeerVerlopen` aan).

De backend levert wel een nette taxonomie. `GraphQLExceptionHandler`
(`backend/graphql/src/main/kotlin/nl/nlportal/graphql/GraphQLExceptionHandler.kt:47-70`) zet elke fout om naar
`extensions.code`; `KOPPELING_FOUT`, `MODULE_NIET_GECONFIGUREERD`, `TENANT_ONTBREEKT` en `ONBEKENDE_FOUT` dragen een
`correlatieId` (regels 54, 85-87, 94-96) dat ook in de logregel staat, met de tenant in de MDC. `MODULE_NOT_AVAILABLE`
draagt `module` (regel 51), `ENDPOINT_NIET_GEREGISTREERD` en `GEEN_TOEGANG` dragen niets extra's. De lijst staat in
`backend/architecture-test/src/test/resources/foutcodes.snapshot` en in arc42 §8.3. Voor REST antwoordt de modulegate met
503 (module onbruikbaar) en 404 (endpoint niet geregistreerd, deny by default) in
`backend/core/src/main/kotlin/nl/nlportal/core/modulegate/ModuleGateWebFilter.kt:75-80`; de BFF weigert met 403 bij een
verkeerde origin (`backend/bff-authentication/.../BffFilters.kt:147`). Een melding aan de helpdesk is dus technisch al
koppelbaar aan een logregel; alleen toont de frontend het nummer nergens.

Gevolg: een fix in de foutafhandeling moet op vier plaatsen gebeuren en wordt op drie vergeten, en de burger leest bij
elke fout dezelfde zin, ook als het onderdeel nooit bij zijn gemeente hoorde.

## Beslissing

1. **Eén `useModuleQuery`-hook boven Apollo.** Pagina's, contexten en componenten roepen niet langer `useQuery` of
   `useLazyQuery` aan voor data die bij een module hoort, maar `useModuleQuery`. De hook geeft één uitkomst terug: laden,
   data, leeg of fout (met een van de vier uitkomsten uit besluit 3), plus paginatie en een `refetch` die fouten niet
   inslikt. Een `console.error` of `console.log` is niet langer foutafhandeling; een ESLint-regel (`no-console` in
   `user-interface`) bewaakt dat. De hook zet `errorPolicy: "all"`, zodat deeldata met een fout zichtbaar blijft (zie besluit 4).
2. **Eén generieke lijstcomponent met een itemrenderer** vervangt `CasesList`, `TasksList`, `MessagesList` en
   `ProductsList`. Hij ontvangt de uitkomst van `useModuleQuery`, een `renderItem`, de vertaalsleutels voor titel, leeg en
   "alles bekijken" en toont laden, leeg, fout en paginatie op één plek. Er is één Skeleton: de lokale
   `components/Skeleton.tsx` (met `aria-busy` en label); de directe `react-loading-skeleton`-imports verdwijnen.
3. **Eén Apollo `errorLink` vertaalt backendcodes naar vier uitkomsten**, elk met een eigen bericht in
   `@nl-portal/nl-portal-localization` (nl-nl en en-gb):

   | Uitkomst | Backendcodes en -statussen | Gedrag voor de gebruiker |
   |---|---|---|
   | **Module niet beschikbaar** | `MODULE_NOT_AVAILABLE`, `ENDPOINT_NIET_GEREGISTREERD`, REST 503 en 404 van de modulegate | "Dit onderdeel hoort niet bij uw gemeente." Grotendeels onbereikbaar zodra #666 het menu filtert; blijft het vangnet. Ververst direct de modulelijst (besluit 6 van #663). |
   | **Koppelingsfout** | `KOPPELING_FOUT`, `MODULE_NIET_GECONFIGUREERD`, `TENANT_ONTBREEKT` | "Het bronsysteem is tijdelijk niet bereikbaar", met het referentienummer zichtbaar en kopieerbaar. Het is de `correlatieId` uit `extensions`, ongewijzigd. |
   | **Sessie verlopen** | HTTP 401, `UNAUTHENTICATED`, een HTTP-403 van de CSRF-/origincontrole van de BFF (alleen na controle van de sessiestatus) | Bestaand gedrag (`markeerVerlopen`), verhuist van de `fetch` naar de `errorLink`. |
   | **Onverwacht** | `ONBEKENDE_FOUT`, een netwerkfout, elke onbekende code | De huidige generieke tekst, met het referentienummer als er een `correlatieId` is. |

   `MODULE_NIET_GECONFIGUREERD` en `TENANT_ONTBREEKT` zijn interne configuratiefouten (de handler houdt de details bewust
   uit de browser, regels 35-40). Voor de burger is dat een koppeling die niet werkt; ze vallen daarom onder
   "koppelingsfout" en krijgen het referentienummer. De mapping staat op één plek (één tabel van code naar uitkomst) en
   een test dekt elke code uit `foutcodes.snapshot`: een nieuwe backendcode zonder mapping laat die test falen en valt
   anders terug op "onverwacht".
4. **`degraded` past erin als toestand vóór het verzoek, niet als fout erna.** Een module met `status: degraded` (besluit 3
   van #663, geleverd door #665) blijft zichtbaar. `useModuleQuery` leest de status uit de modulecontext van #666 en toont
   boven de data "tijdelijk niet beschikbaar" of "gegevens kunnen onvolledig zijn": de gebruiker mag nooit denken dat een
   pagina compleet is. Dezelfde melding en hetzelfde onderdeel gelden voor een koppelingsfout tijdens het verzoek, met dat
   verschil dat de koppelingsfout een referentienummer heeft. Een lijst waarvan één bron faalt (het faalbeleid uit
   [ADR 0003](./0003-openproduct-failure-policy.md) slaat de bron over en markeert dat) toont de deeldata met dezelfde melding,
   omdat de hook `errorPolicy: "all"` gebruikt. Een koppelingsfout ververst de modulelijst direct (besluit 6 van #663), zodat de
   status snel bijkomt. Wat `degraded` betekent en wanneer het gezet wordt, blijft in #665 en ADR 0026.

## Overwogen alternatieven

- **Alleen een hook, lijsten laten staan.** Lost de 27 aanroepen op maar laat vier kopieën van de weergave staan; de
  fout blijft dan op vier plaatsen te herstellen.
- **Een tweede datalaag naast Apollo (bijvoorbeeld TanStack Query).** Verwerpen we: Apollo levert cache, codegen-documenten
  (`GetZakenDocument` enzovoort) en normalisatie die de pagina's al gebruiken; de hook is een dunne laag erboven.
- **Alleen een `errorLink`, zonder hook.** Elke pagina zou de uitkomst zelf nog moeten tonen; de herhaling blijft.
- **Foutafhandeling in elke component.** Is de huidige situatie en de aanleiding van dit ADR.

## Consequenties

- Het `correlatieId` bereikt de burger. Een melding aan de helpdesk is zo koppelbaar aan een backendlogregel, zonder
  nieuwe backendcode. Dit is de goedkoopste observability-winst (zie ook #670 en
  [ADR 0018](./0018-performancetesten-met-k6-en-otel-agent-in-overlay.md)). Het nummer is een UUID en geen gegeven over een
  persoon.
- Elke nieuwe backendfoutcode vraagt om een regel in de mapping en een tekst in beide talen; de snapshottest van de
  backend (`FoutcodesTest`) en de mappingtest in de frontend houden die twee bij elkaar.
- Er komen vier berichten bij in `@nl-portal/nl-portal-localization` (plus de teksten van `degraded`).
- De `fetch` in `ApiProvider` verliest de 401-afhandeling aan de `errorLink`. Het gedrag blijft gelijk; de REST-aanroepen
  (`FormIoUploader`, `useDownload`, met een eigen `fetch`; `useDownload.tsx:27`) lopen niet door Apollo en krijgen dezelfde vertaling via een kleine gedeelde functie.
- Pagina's verliezen eigen laad- en foutcode. Een bijzondere pagina (bijvoorbeeld `ThemeMutatePage`) mag de hook niet
  omzeilen; wie dat wil, schrijft eerst een ADR-aanvulling.
- **Bouwvolgorde:** #665, daarna #666, daarna de bouw (nog aan te maken sub-issue van #712). Tot die tijd blijft de huidige
  code staan; niets in dit ADR is al gebouwd.

## Nog niet geverifieerd

- De exacte Apollo Client 4.3.8-API voor de `errorLink` (versie in `frontend/packages/*/package.json`) en voor
  `errorPolicy: "all"` met gedeeltelijke data; te toetsen bij de bouw.
- Of REST-fouten een gedeeld JSON-patroon met `code` hebben (arc42 §8.3 noemt dit ook als niet geverifieerd); de mapping voor
  REST-statussen gaat hier uit van de HTTP-status, niet van een body.
- ~~Welk gedrag `GEEN_TOEGANG` (GraphQL en REST 403) moet krijgen~~: beslist in #1172, zie Uitwerking bij de bouw.

## Uitwerking bij de bouw (#712)

- **Mapping:** `FOUTCODE_UITKOMST` en `vertaalFout` in `frontend/packages/api/src/contexts/fout-taxonomie.ts`. De test leest
  `foutcodes.snapshot` en faalt bij een code zonder mapping. REST-codes die alleen bij uploaden voorkomen hebben sinds #1190 elk een eigen uitkomst met een eigen
  inwonertekst (`fout.<uitkomst>`, nl-NL en en-GB, zonder virusnaam of technische details):

  | Backendcode (HTTP-status) | Uitkomst |
  |---|---|
  | `VIRUS_GEVONDEN` (400) | `bestand-verdacht` |
  | `BESTAND_TE_GROOT` (413) | `bestand-te-groot` |
  | `MIME_TYPE_NIET_TOEGESTAAN` (400) | `bestandstype-niet-toegestaan` |
  | `VIRUSSCAN_NIET_BESCHIKBAAR` (503) | `bestand-niet-controleerbaar` |
  | `GEEN_TOEGANG` (403) | `geen-toegang` |

  `vertaalRestAntwoord(response)` leest de `code` uit de `problem+json`-body (ADR 0031) en valt bij een onbekende code of een
  antwoord zonder JSON-body terug op `vertaalRestStatus`. `FormIoUploader` gebruikt die functie en heeft geen eigen statuscodelogica
  meer; een onbekende fout toont de generieke uploadtekst (`formio.fileUpload.error`). De `Alert` van het design system blijft
  ongewijzigd.
- **`GEEN_TOEGANG`** is sinds #1172 een eigen uitkomst `geen-toegang` (vijfde naast de vier uit besluit 3, tekst "U heeft geen toegang tot deze gegevens of dit document"). Een REST-403 van de eigen backend (`GeenToegangException`, problem+json met `code: GEEN_TOEGANG`, ADR 0031) is geen verlopen sessie: `vertaalRestStatus(403)` geeft `geen-toegang` en `useSessieFetch` meldt de sessie dan niet. Alleen 401 is een verlopen sessie voor REST. Een 403 zonder die body (de origin-/CSRF-controle van de BFF) laat `useSessieFetch` de sessiestatus controleren; de sessie is pas verlopen als die anoniem is. Een HTTP-403 op GraphQL komt alleen van de BFF en blijft `sessie-verlopen`; een GraphQL-fout `GEEN_TOEGANG` komt met status 200 en is nu ook `geen-toegang`. Een bron-401 of -403 is 502 `KOPPELING_FOUT` (ADR 0030, besluit 5).
- **Foutlink:** de bestaande `maakModuleFoutLink` (uit #666) vertaalt nu elke fout en meldt een verlopen sessie
  (`onSessieVerlopen`, voorheen in de `fetch` van `ApiProvider`) en een koppelingsfout (`onKoppelingsfout`, ververst de
  modulestatus direct).
- **`degraded`:** `<ModuleGate>` (#666) toont de melding "tijdelijk niet beschikbaar" al voor elke route en sectie die van een
  module afhangt. `useModuleQuery` geeft `degraded` terug maar toont geen tweede melding; een fout met deeldata toont
  `<ModuleList>` met "de gegevens kunnen onvolledig zijn".
- **Paginatie:** de hook levert een `refetch` die nooit gooit (`true` bij succes); de pagina-index blijft in de pagina, omdat niet
  elke query een huidig paginanummer teruggeeft.
- **REST:** `useDownload` geeft de uitkomst terug via `vertaalRestStatus`; `Document` toont hem met `<FoutMelding>`.
- **Lazy queries en contexten:** `useModuleLazyQuery` (`{ laad, data, loading, fout }`; `laad` gooit nooit) dekt de lazy queries van
  `CaseDetailsPage`, `TaskDetailsPage` en `UserContext`. `AppContext` gebruikt `useModuleQuery` voor thema's en het aantal
  ongeopende berichten en geeft `themesFout` en `berichtenFout` door; `UserContext` geeft `persoonFout`, `bedrijfFout` en
  `contactFout` door. Beide hooks lezen de configuratie uit `FrontendConfigContext` en niet uit `AppContext`, omdat deze contexten
  daarboven staan of de bron ervan zijn.
- **Zonder modulepoort:** persoon (BRP Haalcentraal) en bedrijf (KvK) hebben nog geen eigen module in de frontendconfiguratie en
  gebruiken de hook met `module: undefined` (nooit overgeslagen, wel dezelfde fouttaxonomie). De digitale adressen volgen
  `openklant`; ze verhuizen naar een module voor communicatievoorkeuren zodra die bestaat.
- **Bewust nog op `useLazyQuery`:** `ProductDecisionList` (prefill, stuurt door op de data van het antwoord; toont zijn fout al met
  `<FoutMelding>`) en `usePaymentRegistration` (vertaalt het antwoord naar een betaalstatus, een fout is `FAILURE`). `laad`
  geeft alleen een boolean terug.

## Aanvulling: de backendcode voor een pagina (#933, 2026-12-08)

**Aanleiding.** De module afval weigert met vaste codes (`AFVAL_GEEN_ADRES`, `AFVAL_PERIODE_ONGELDIG` en vier andere; de
backend levert ze sinds #931 als `extensions.code` via `BekendeFoutException`). Het schermontwerp van Mijn afval (#926) geeft elke
code een eigen tekst, soms met een contactlink, en laat bij twee codes de jaarkiezer staan. Met alleen de vier uitkomsten van
besluit 3 kan de pagina die codes niet uit elkaar houden.

**Besluit (product owner).** `PortaalFout` krijgt een optioneel veld `code`: de `extensions.code` van de fout die `vertaalFout`
kiest (bij meerdere fouten de zwaarste), ongewijzigd. Daarmee:

- blijven de vier uitkomsten de enige taxonomie voor de algemene weergave (`<FoutMelding>`, `<ModuleList>`); er komt geen vijfde
  uitkomst per module;
- herkent een pagina een code die zij kent en toont zij haar eigen tekst; een code die zij niet kent, toont zij via de uitkomst,
  zoals elke andere pagina;
- houdt elke code een regel in `FOUTCODE_UITKOMST`, zodat de mappingtest op `foutcodes.snapshot` blijft gelden. De zes
  `AFVAL_*`-codes staan op "onverwacht": de terugval als een andere plek dan Mijn afval ze toch krijgt.

**Overwogen.** Een vijfde uitkomst "bekende weigering", waarbij de algemene weergave de vaste melding van de backend toont: verworpen,
omdat de schermteksten (B1, nl en en, met contactlink) in `localization` horen en niet in de backend. Een eigen `errorLink` per
module: verworpen, één vertaling blijft het uitgangspunt van dit ADR.

**Gevolg.** Een pagina die op `code` stuurt, test elke code die zij kent en de terugval. De code is een vaste waarde zonder
persoonsgegevens; de backend garandeert dat voor `BekendeFout`.

## Aanvulling: onvolledig als uitkomst (#1116, 2026-12-15)

**Aanleiding.** Een lijst kan data hebben terwijl een deel ontbreekt: een zaakbron die niet antwoordde (`ZaakPage.ontbrekendeBronnen`, epic
[#1086](https://github.com/pinkroccade/nl-portal/issues/1086), besluit 7: een bronfout is data, geen GraphQL-fout) of een lijst die de pager
afkapte (`Afgekapt`, [ADR 0030](./0030-koppelingen-een-implementatie-per-gedrag.md), principe P-17). De vier uitkomsten van besluit 3
kennen alleen "fout", en met `errorPolicy: "all"` is een fout met deeldata al zichtbaar als `<FoutMelding onvolledig>`. Een ontbrekende bron
is geen fout van het verzoek; hij komt in de data. Zonder eigen uitkomst zou een lege lijst met een ontbrekende bron als "geen zaken"
verschijnen, en dat is precies wat CODING_STANDARDS ("Volledige gegevens") een bug noemt.

**Besluit.**

1. **`onvolledig` is een eersteklas uitkomst** van `useModuleQuery`, naast `data`, `loading` en `fout`: er is data, maar een deel ontbreekt.
   Alle bronnen weg is geen `onvolledig` maar de bestaande fout (`KOPPELING_FOUT`, uitkomst "koppelingsfout"); dan is er geen data.
2. **Eén vorm voor beide oorzaken**, zodat een module hem één keer aansluit (`utils/onvolledig.ts`, exports `Onvolledig`,
   `OnvolledigeGegevens`, `OntbrekendeBron`):

   ```ts
   interface OnvolledigeGegevens {
     ontbrekendeBronnen?: { bronlabel: string; correlatieId?: string | null; reden?: string | null }[] | null;
     afgekapt?: boolean | null;
   }
   ```

   `ontbrekendeBronnen` is de vorm van `ZaakPage.ontbrekendeBronnen` (alleen label, referentienummer en een reden uit een gesloten opsomming;
   ZB-F2 in het [threat model](../../architectuur/integraties/zaakbronnen-threat-model.md)). `afgekapt` is de uitkomst van de pager. De hook
   levert `onvolledig` pas als er echt iets ontbreekt (een lijst met `ontbrekendeBronnen: []` en `afgekapt: false` is volledig en krijgt geen melding).
3. **Generiek, de module levert een selector.** `useModuleQuery(module, query, { onvolledig: (data) => OnvolledigeGegevens })`. De hook kent geen
   veldnamen van zaken; die staan in de selector van de aanroeper. Een latere backend-`Afgekapt` (T6, #1142) voegt in de selector van de lijst
   `afgekapt: data.<lijst>.afgekapt` toe en verandert verder niets in hook, `ModuleList` of melding. Zonder de optie is `onvolledig` altijd leeg.
4. **`<ModuleList onvolledig={...} onOpnieuw={...}>`** toont de bestaande lijst met de melding erboven. Bij een lege lijst met `onvolledig` toont hij
   nooit `emptyMessage` (ook niet met `showEmpty={false}`): leeg is dan niet bewezen. Heeft de pagina ook een `fout`, dan wint de fout (haar melding zegt al
   dat gegevens onvolledig kunnen zijn). Tijdens laden staat het skelet en nog geen melding.
5. **Eén herbruikbare melding, `<OnvolledigMelding>`** (`components/OnvolledigMelding.tsx`), voor alle modules. Standaardteksten `onvolledig.*` (nl-NL en
   en-GB); een module met eigen schermteksten geeft de sleutels door (`onvolledigBerichten`), bijvoorbeeld `zaken.onvolledig.*` volgens het
   [schermontwerp](../../architectuur/integraties/zaakbronnen-schermontwerp.md). Meer ontbrekende bronnen staan in één melding; de bronnamen worden met
   `Intl.ListFormat` gevoegd, zodat de losse "en"-sleutel uit het ontwerp niet nodig is. De `reden` wordt niet getoond.

**Rol en focus (WCAG 2.2, 4.1.3 Statusberichten).**

- **`role="status"`, niet `role="alert"`.** De melding is een waarschuwing bij data die er wel is; de inwoner hoeft niet direct te reageren en
  de lijst eronder is bruikbaar. `role="alert"` blijft voor het geval waarin de gebruiker niets kan doen zonder te reageren (de bestaande
  `<FoutMelding>`, alle bronnen weg). De melding wordt na het laden in de DOM gezet, zoals de `degraded`-melding van `<ModuleGate>` (`role="status"`).
- **De melding neemt nooit zelf de focus.** Een statusbericht mag de focus niet verplaatsen (4.1.3). Hij staat in DOM-volgorde vóór de lijst, zodat de knop
  "Opnieuw proberen" bij Tab als eerste bereikbaar is.
- **Focusherstel na opnieuw proberen.** Lukt het opnieuw en verdwijnt de melding, dan verdwijnt de knop met de focus. `<ModuleList>` zet de focus dan op de
  lijst (`tabIndex={-1}`), maar alleen als de focus op de `body` terugviel; zo gaat Tab door op de plek waar de gebruiker was (2.4.3). Mislukt het opnieuw,
  dan blijven melding en knop staan en houdt de knop de focus. `onOpnieuw` is de `refetch` van `useModuleQuery`, die `false` geeft bij mislukken.

**Overwogen.** Een vijfde uitkomst naast de fouten in `PortaalFout`: verworpen, want het is geen fout en `vertaalFout` blijft ongemoeid. Per pagina een eigen
melding: verworpen om dezelfde reden als besluit 2 (de herhaling die dit ADR oplost). Een veldnaam als optie (`{ veld: "ontbrekendeBronnen" }`) in plaats
van een selector: verworpen, want ook de pager-uitkomst `afgekapt` is een ander veld op een andere plek in de data.

**Nog niet geverifieerd.** Hoe schermlezers de melding voorlezen is niet met een echte schermlezer getest (alleen axe en de rol); het veld
`ZaakPage.ontbrekendeBronnen` bestaat in dit ticket nog niet in het GraphQL-schema, de selector wordt in #1102 gekoppeld. De tekst voor een afgekapte lijst
(`onvolledig.text.afgekapt`) staat niet in het goedgekeurde schermontwerp en wacht op akkoord van de eigenaar.
