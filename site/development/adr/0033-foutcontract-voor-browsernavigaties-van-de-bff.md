# 33. Foutcontract voor browsernavigaties van de BFF

## Status

Voorgesteld (epic [#1246](https://github.com/pinkroccade/nl-portal/issues/1246)). De architect zet deze ADR op *Geaccepteerd*
na beoordeling. Sluit aan op [ADR 0022](./0022-backend-for-frontend-als-authenticatiepatroon.md) (BFF),
[ADR 0024](./0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md) (eigen inlogpagina),
[ADR 0028](./0028-gedeelde-datalaag-en-fouttaxonomie-voor-de-frontend.md) (fouttaxonomie van de frontend) en
[ADR 0031](./0031-rest-fouten-als-problem-json.md) (REST-fouten als `application/problem+json`).

## Context

Een pentester kreeg op `GET /oauth2/authorization/{oin}` de Whitelabel Error Page van Spring met HTTP 429. De limiet op
login-starts (`InlogStartLimiet`) is bedoelde functionaliteit; de weergave is het probleem:

- `InlogStartResolver` registreert een `Beveiligingsgebeurtenis` (met een `correlatieId`, in de log als `correlatie=<uuid>`) en gooit
  daarna een kale `ResponseStatusException`. De browser krijgt de standaardfoutpagina van Spring Boot; het `correlatieId` bereikt de
  inwoner niet. Dezelfde kale weg geldt voor een foute of ontbrekende `inlogmiddel` (400).
- ADR 0031 en ADR 0028 regelen REST- en GraphQL-fouten die de frontend ophaalt. Een browsernavigatie naar `/oauth2/authorization`,
  de callback onder `/login` of `/logout` is geen aanroep van de frontend: een JSON-body zou de inwoner als tekst zien.
- De ingress stuurt `/graphql`, `/api`, `/oauth2`, `/login` en `/logout` naar de backend en de rest naar de frontend
  (`helm/nl-portal/templates/ingress.yaml`). Thema, logo en vertaling leven in de frontend; de backend kent ze niet.
- De loginfout is nu `302 /?inloggen=mislukt` zonder referentie, ook al heeft het securityevent er een.
- Een deel van de afwijzingen is bewust kaal en door tests vastgelegd: onbekende host (`TenantWebFilter`), vreemde registratie-id,
  tenant-mismatch, CSRF en Origin.

## Beslissing

1. **Eén contract voor de browsernavigaties die de backend zelf afhandelt** (`/oauth2/authorization/**`, de callback onder
   `/login/**` en `/logout`), voor alle inwonerportalen. Een kale `ResponseStatusException` komt op die paden niet meer bij de browser.
2. **De echte HTTP-status blijft** (429, 400). Wat verschilt is de body, naar het soort client:
   - **Geen HTML gevraagd** (API-client, script, scanner): `RestProbleem` (ADR 0031) met `code` en `correlatieId`, en bij een 429
     `Retry-After`.
   - **Browsernavigatie** (`Sec-Fetch-Mode: navigate`, met `Accept: text/html` als terugval): dezelfde status met een kleine,
     zelfstandige HTML-pagina met een 0-seconden meta refresh naar `/?inloggen=<vaste waarde>&ref=<uuid>`. De zichtbare tekst en
     link in die pagina zijn het vangnet als de refresh niet wordt gevolgd: tweetalig (nl, en op `Accept-Language`), met het
     referentienummer en bij een 429 de werkelijke wachttijd uit `Retry-After` (het venster is de bovengrens; de resterende tijd
     lezen we niet uit Redis). Headers: `Cache-Control: no-store`, `Referrer-Policy: no-referrer` en
     `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`, zoals `InlogSuccesHandler`.
3. **Welke weigeringen een referentie krijgen:** alleen die een echte inwoner kan raken: 429 op login-start, 400 op een foute of
   ontbrekende `inlogmiddel` (generieke melding "inloggen mislukt") en 400 op een callback zonder of met foute `iss`. Daar komt bij: 503 op login-start als de IdP-sessie van de eerdere login niet te beëindigen is (`end_session`, #1281, [ADR 0034](./0034-upstream-keycloak-zonder-eigen-image.md)); dezelfde weergave, met de generieke melding "inloggen mislukt". De bewust kale
   antwoorden (onbekende host, vreemde registratie-id, tenant-mismatch, CSRF, Origin) blijven kaal: een referentie zou ze
   onderscheidbaar maken.
4. **Eén referentie:** het `correlatieId` van het `Beveiligingsgebeurtenis`. De uitzondering draagt het mee naar de afhandelaar; een
   onverwachte fout op deze paden krijgt een nieuw `correlatieId` dat met de oorzaak wordt gelogd (zoals `RestFaalbeleid.intern`).
   De reden (limiet per IP of per tenant) staat alleen in de log, nooit in de melding (ASVS 16.5.1).
5. **Frontend:** de melding staat op het inlogscherm, dat al thema, nl en en, en de inlogknoppen heeft. Er komt één vaste waarde bij
   (`inloggen=te-veel-pogingen`) en de bestaande `mislukt` krijgt ook een `ref`. De frontend leest `ref` alleen als strikte UUID, toont
   hem met `FoutMelding` en haalt hem daarna met `history.replaceState` uit de URL. De tekst noemt geen aantal minuten, omdat het
   venster instelbaar is. Er is geen `/fout`-route zolang alle backendnavigaties in de inlogflow zitten.
6. **Taxonomie:** `TE_VEEL_VERZOEKEN` wordt een vijfde uitkomst in de frontend (aanvulling op ADR 0028, besluit 3), met eigen tekst in
   nl en en. `foutcodes.snapshot` en de scanner in `FoutcodesTest` krijgen een `bff:`-sectie, zodat een BFF-code zonder mapping en
   tekst de build laat falen.
7. **`type` en `title` (voorstel, ter beoordeling):** RFC 9457 §4.2.1 zegt dat bij `about:blank` de titel de HTTP-statustekst hoort te
   zijn (SHOULD) en dat het type geen extra semantiek heeft. `RestProbleem` gebruikt eigen titels en een `code` met betekenis
   terwijl `type` de standaardwaarde heeft. Een nieuw of gemigreerd probleem krijgt daarom een eigen `type` per code,
   `urn:nl-portal:fout:<code>`; `code` en `correlatieId` blijven als extension members (RFC 9457 §3.2). Het is een uitbreiding die
   clients mogen negeren. Bestaande REST-fouten volgen in een aanvulling op ADR 0031; `ModuleGateWebFilter` (nu met de hand
   gebouwde JSON, zonder `code` en `correlatieId`) migreert daarna naar `RestProbleem`.
8. **Uitrol:** de frontend gaat eerst live, de backend daarna. Een feature flag is niet nodig: er staat nog geen productie.
9. **Bewust buiten dit besluit:** fouten van ingress en gateway (502, 504, een 429 van de ingress zelf); die komen niet uit de app en
   hebben geen regel in onze log. De back-channel-logout (server-naar-server) blijft zoals hij is.

## Overwogen alternatieven

- **Alleen een eigen HTML-pagina in de backend.** Afgewezen: ze krijgt de huisstijl en vertaling van het portaal niet zonder
  thema en teksten in de backend te dupliceren, en de CSP (`default-src 'none'`) blokkeert de stijl van de frontend.
- **Een gewone `302` naar de frontend.** Afgewezen: de 429 verdwijnt dan uit metrics, scanners en proxies, en de pentester ziet geen
  bewijs dat de limiet werkt.
- **Alleen JSON.** Afgewezen: een browsernavigatie toont de JSON als tekst.
- **Eén algemene `ErrorWebExceptionHandler` voor alle fouten als eerste stap.** Afgewezen: het raakt de bewust kale 404 van een
  onbekende host. De afhandelaar werkt daarom alleen op de genoemde paden en voor excepties; de filter-afwijzingen blijven zoals ze zijn.
- **Een eigen `/fout`-route in de frontend.** Uitgesteld tot er een navigatie buiten de inlogflow komt.
- **De reden van de weigering tonen.** Afgewezen: generieke meldingen (ASVS 16.5.1); de reden staat in het securityevent.

## Consequenties

- Een rate-limited verzoek blijft als 429 zichtbaar in metrics en voor de pentest; de inwoner ziet een melding in de huisstijl van de
  gemeente met een referentienummer dat de helpdesk in de backendlog terugvindt (`correlatie=<uuid>`).
- De `ref` is een door de backend gegenereerde UUID en geen persoonsgegeven. Hij kan in de serverlog en tijdelijk in de adresbalk
  staan; `Referrer-Policy: no-referrer` en `history.replaceState` beperken verdere verspreiding.
- Een meta refresh van 0 seconden valt niet onder een tijdslimiet (WCAG 2.2, 2.2.1); de zichtbare tekst en link blijven bruikbaar.
- De frontend krijgt een nieuwe vaste waarde voor `inloggen`, een `ref`-lezer en een vijfde uitkomst in de taxonomie.
- Elke nieuwe BFF-foutcode vraagt een regel in `foutcodes.snapshot`, een mapping en een tekst in beide talen.
- Acceptatie: een backendtest op de body voor JSON en HTML; Playwright in Chromium, Firefox en WebKit die toont dat de meta refresh
  geen terugknoplus geeft en de `ref` na lezen uit de URL verdwijnt; een test dat de onbekende-host-404 kaal blijft.

## Nog niet geverifieerd

- Dat de Whitelabel-pagina in Spring Boot 4.2.0 met een eigen `ErrorWebExceptionHandler` (of een subclass van
  `DefaultErrorWebExceptionHandler`) te vervangen is zonder de kale 404 van `TenantWebFilter` te raken. De referentiedocumentatie
  noemt de hook; uitgeprobeerd is het niet.
- Het browsergedrag van de 0-seconden meta refresh bij de terugknop. `InlogSuccesHandler` leunt er al op, maar het is niet getest.
- Het gedrag van `GET /logout` en van de 5xx-paden in de oauth2-keten van Spring Security.
- Of `Sec-Fetch-Mode` in alle ondersteunde browsers aanwezig is; de `Accept`-header is de terugval.
- Of de NLGov REST API Design Rules (regel `/core/error-handling/problem-details`, zie ADR 0031) ook gelden voor deze
  navigatiepaden. Het zijn geen API's voor afnemers, maar dat is niet vastgesteld.
