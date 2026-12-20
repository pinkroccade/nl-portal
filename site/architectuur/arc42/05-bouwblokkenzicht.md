# 5. Bouwblokkenzicht

De diagrammen staan in [`site/likec4`](../c4-model.md) (`mise run likec4:start` voor een interactieve
versie). Dit hoofdstuk is de tekstuele laag eromheen: waaróm de blokken zo liggen, niet alleen wélke
er zijn.

## 5.1 Niveau 1 — Containers (zie likec4-view `containers`)

| Container | Verantwoordelijkheid | Technologie |
|---|---|---|
| Frontend | Presentatie en interactie voor de klant | React, TypeScript, Vite |
| Backend | GraphQL-contract, orkestratie van ZGW-aanroepen, autorisatie; tevens de backend-for-frontend (BFF): enige OIDC-client, portaalsessie, tenantresolutie | Kotlin, Spring Boot |

Daarnaast zijn twee externe systemen onderdeel van het authenticatiepad: **Keycloak** (ID-broker met een realm per tenant) en **Redis** (vluchtige sessiestore per cel, [ADR 0017](../../development/adr/0017-vluchtige-state-toegestaan.md)). Ze staan in de LikeC4-view `containers`. De browser praat alleen met de frontend-nginx en de backend (same-origin, met cookies), nooit met Redis, en krijgt van Keycloak alleen een redirect naar de loginpagina van de broker.

## 5.2 Niveau 2 — Backend-componenten (zie likec4-view `backendComponents`)

De backend is Gradle-modules per verantwoordelijkheid (`backend/settings.gradle.kts`):

- **Core** — gedeelde domeinbegrippen, security-basis en feature flags (`FeatureGate` op OpenFeature, zie 8.8). Sinds de
  multi-tenant runtime ook: `core.tenancy` (tenantresolutie uit de host, tenantbestand, loader, schema en validator),
  `core.koppeling` (register van koppelingen per tenant, de `KoppelingClient` met de pager, zie 8.9), `core.modulestatus` (passieve
  modulestatus, gevuld door de koppelingen zelf; [ADR 0030](../../development/adr/0030-koppelingen-een-implementatie-per-gedrag.md)) en `core.modulegate`
  (`ModuleGate`, zie 8.8). Elke andere module hangt hierop.
- **GraphQL** — het externe contract; roept de domeinmodules aan.
- **Form** — formulierinzendingen en -definities.
- **ZGW-integraties** — één module per ZGW-bron: `zaken`, `zaken-api`, `besluiten`, `documenten-api`,
  `openklant`, `taak`, `berichten`, `verificatie`, `objectenapi`, `catalogi-api`, `openproduct`. Dit zijn de modules met de hoogste wijzigingsfrequentie (zie
  hoofdstuk 11) en het onderwerp van de sterkste bevindingen uit de architectuurreview.
- **Zaakbronnen** (in `zaken-api` en `zaken`) — de `ZaakBron`-seam, sinds epic [#1086](https://github.com/pinkroccade/nl-portal/issues/1086). Een tenant heeft een of meer zaakbronnen (`modules.zaken.bronnen`), elk met eigen koppelingen. `ZaakBronnen` lost een bronsleutel op binnen de tenant uit de context; `ZaakToegang` beslist per bron of een zaak zichtbaar is (bereik, rol, uitgesloten zaaktypen, bronorganisatie); `ZakenLijst` voegt de zaken van alle bronnen samen; `ZgwZaakBron` is de ZGW-implementatie van één bron; `CatalogusCache` bewaart catalogusobjecten per tenant en bron. `ZaakQuery` en `ZaakDocumentResource` in `zaken` zijn het GraphQL- en REST-contract en gebruiken alleen de seam. Zie [8.10](./08-dwarsdoorsnede-concepten.md#zaakbronnen-samenvoegen-en-foutgedrag) en [Zaak](../integraties/zaak.md#zaakbronnen).
- **Haal Centraal-integraties** — `haalcentraal-brp` (BRP), `kvk` (handelsregister).
- **Afval** — `afval`: het afvalverbruik van het eigen woonadres van de burger. De `AfvalService` haalt het woonadres uit `haalcentraal-brp` (`getWoonadres`) en vraagt ledigingen en stortingen op bij Diftar via de `DiftarClient` en de koppeling `afval`. De module is bruikbaar met `permission.afval.enabled` en vereist de BRP-module. Zie [Afval (Diftar)](../integraties/afval.md); in het model: `afvalModule -> haalcentraalBrp` en `afvalModule -> diftar` (view `backendComponents`).
- **Payment** — `payment-direct`, betaalprovider-integratie.
- **Portal authentication** (`portal-authentication`) — alleen het identiteitsmodel: `Gebruiker` (wie logt in),
  `Vertegenwoordigde` (namens wie; burger of bedrijf) en `PortalAuthentication`, dat alle modules uit de sessie lezen
  ([ADR 0022](../../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md) besluit 11). Alleen de
  authenticatiemodule bouwt een identiteit (ArchUnit, `IdentityRules`).
- **BFF-authenticatie** (`bff-authentication`) — de login zelf ([ADR 0022](../../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md), zie 5.2.1). Alleen `app` neemt de module op; geen andere module gebruikt BFF-klassen.
- **Machtigingsbereik** (`machtigingsbereik`) — afbakening van de zaak-, product- en taaktypes die een gemachtigde namens een bedrijf mag zien. Het bereik staat per tenant in `modules.machtigingsbereik` van het tenantbestand en is deny-by-default: een bedrijf zonder bereik ziet niets, een ongeldige configuratie weigert het laden van het tenantbestand en een burger die voor zichzelf handelt is onbeperkt. `zaken-api`, `taak` en `openproduct` vragen het via `Machtigingsbereik.voor(authenticatie)` en toetsen of filteren met het `Bereik`. NL Portal kent de machtiging zelf niet.

De `case`- en `product`-modules bestaan niet meer ([ADR 0010](../../development/adr/0010-verwijderen-case-module.md); productinformatie loopt via `openproduct`).

### 5.2.1 De BFF in `bff-authentication`

De BFF zit in het pakket `nl.nlportal.bff` (Spring WebFlux, Spring Security `oauth2Login` per tenant). De belangrijkste bouwstenen:

| Bouwsteen | Verantwoordelijkheid |
|---|---|
| `TenantClientRegistraties` | Per tenant de OIDC-client `nl-portal-backend` (`private_key_jwt`, PS256) met de private sleutel uit de sleutelmap; weigert het opstarten bij een ontbrekende of onbruikbare sleutel |
| `InlogStartResolver`, `PreAutorisatieRepository` | Start van de login (PKCE, `state`, `nonce`, `prompt=login`); de lopende login staat eenmalig in Redis, verwezen door het flowcookie |
| `SessieBeeindiger` | Beëindigt vóór elke login de Keycloak-sessie van de eerdere login (OIDC `end_session` met `id_token_hint`, server-naar-server; ADR 0034) |
| `Inlogbeslisser` | Toets na de callback: issuer, inlogmiddel, niveau (`acr`), BSN, vertegenwoordiging; een weigering is een securityevent |
| `Sessie`, `SessieSerializer`, `BffRedisConfiguration` | Portaalsessie in Redis (Spring Session) met allowlist-serializer; geen access- of refreshtoken |
| `SessieBewakingFilter`, `OriginRegelFilter`, `TenantOriginFilter` | Tenantcontrole van de sessie, Origin-regel en CSRF (8.1) |
| `SessieController` | `GET /api/public/sessie`: ingelogd of niet, zonder token of BSN |
| `BackchannelLogout`, `OidcSessieRegister`, `JwkSetBron` | Back-channel logout: validatie van het logout-token, sessieregister per `sid`, JWKS-cache |
| `Limiet`, `HerkomstIp`, `RedisGeheugenMeting` | Limieten op login-start en logout, herkomst-IP achter de ingress, geheugengauge van Redis |

Een ArchUnit-regelset (`AuthenticatiePadRules`) borgt dat dit het enige authenticatiepad is (8.1).

**Observatie uit de architectuurreview** (zie het meegeleverde HTML-rapport): de ZGW-
integratiemodules delen een vrijwel identieke vorm (eigen HTTP-client, eigen auth-token-injectie,
eigen statuscode-mapping, eigen paginatiewrapper) zonder een gedeelde onderliggende adapter. Dat is
op dit moment een expliciete keuze geweest (zie hoofdstuk 4.3) maar is tegelijk de grootste
gesignaleerde verdiepingskans — zie hoofdstuk 11 en het architectuurreview-rapport, kandidaten 1 en 2.

## 5.3 Niveau 2 — Frontend-componenten (zie likec4-view `frontendComponents`)

pnpm-workspacepakketten (`frontend/pnpm-workspace.yaml`):

- **`@nl-portal/nl-portal-user-interface`** — gedeelde React-componenten en pagina's; verreweg het
  grootste en meest gewijzigde pakket.
- **`@nl-portal/nl-portal-api`** — gegenereerde GraphQL-client + queries/fragments/hooks.
- **`@nl-portal/nl-portal-authentication`** — sessiebeheer aan SPA-zijde: `SessionProvider` (vraagt `GET /api/public/sessie`), de inlogpagina met een kaart per inlogmiddel, de inactiviteitstimer en uitloggen. Geen OIDC-bibliotheek en geen tokens in de browser.
- **`@nl-portal/nl-portal-localization`** — vertalingen/locale-afhandeling.

De frontend-app (`app`) importeert deze
vier pakketten als `workspace:*`-dependency; zij bevatten zelf geen gedeelde logica.

**Observatie uit de architectuurreview**: binnen `user-interface` ontbreekt een data-fetching-module
tussen pagina's en Apollo's generieke `useQuery` — pagina's praten rechtstreeks met Apollo en
herhalen hun eigen loading/error-afhandeling. Zie het rapport, kandidaten 3-6, voor concrete
bestanden en een voorgestelde interface.

## 5.4 Waarom dit geen los arc42-detail is

Bouwblokken die "vrijwel identiek" zijn maar geen gedeelde abstractie hebben, zijn precies waar
nieuwe functionaliteit het duurst wordt om toe te voegen: een nieuwe ZGW-bron of een nieuw
resource-overzicht betekent vandaag een 20e of 9e kopie van hetzelfde patroon. Dat is de reden om dit
hier te benoemen in plaats van alleen in een los review-document: het raakt direct de kosten van het
werk waarvoor dit arc42-document is geschreven (nieuwe functionaliteit toevoegen).

<!-- BEGIN GENERATED: capabilities -->
_Gegenereerd uit [`docs/capabilities.yaml`](https://github.com/pinkroccade/nl-portal/blob/main/docs/capabilities.yaml) via `mise run docs:capabilities`. Wijzig de YAML, niet dit blok; CI faalt als dit blok niet actueel is._

## 5.5 Capabilities per module (inventaris 2026-11-04)

Functioneel overzicht van de backend: wat het portaal doet, in welke Gradle-modules dat leeft en via welke
ingangen (GraphQL-operaties, REST-endpoints, event-listeners) het bereikbaar is. Statussen:
`in-ontwikkeling`, `actief`, `twijfel`, `kandidaat-verwijderen`, `deprecated` (met ADR), `verwijderd`.

| Capability | Status | Modules | Ingangen |
|---|---|---|---|
| [Portaalconfiguratie en health](#capability-portaal-configuratie) | `actief` | `backend/core` | 2 |
| [Inloggen en portaalsessie](#capability-inloggen-sessie) | `actief` | `backend/bff-authentication` | 2 |
| [Zaken inzien](#capability-zaken-inzien) | `actief` | `backend/zgw/zaken`, `backend/zgw/zaken-api`, `backend/zgw/catalogi-api` | 4 |
| [Besluiten inzien](#capability-besluiten-inzien) | `twijfel` | `backend/zgw/besluiten` | 0 |
| [Berichten ontvangen](#capability-berichten-ontvangen) | `actief` | `backend/zgw/berichten`, `backend/zgw/documenten-api`, `backend/zgw/objectenapi` | 4 |
| [Taken afhandelen](#capability-taken-afhandelen) | `actief` | `backend/zgw/taak`, `backend/zgw/documenten-api`, `backend/zgw/objectenapi`, `backend/form` | 5 |
| [Eigen zaken (case-definities)](#capability-eigen-zaken-case) | `verwijderd` | `backend/case` | 0 |
| [Betalen (Ogone direct)](#capability-betalen-ogone-direct) | `in-ontwikkeling` | `backend/payment-direct` | 3 |
| [Persoonsgegevens (BRP)](#capability-persoonsgegevens-brp) | `actief` | `backend/haalcentraal-brp` | 1 |
| [Bedrijfsgegevens (Handelsregister)](#capability-bedrijfsgegevens-hr) | `actief` | `backend/kvk` | 1 |
| [Afval](#capability-afval) | `in-ontwikkeling` | `backend/afval` | 3 |
| [Contactgegevens beheren](#capability-contactgegevens-beheren) | `actief` | `backend/zgw/openklant`, `backend/zgw/verificatie` | 4 |
| [Klantcontacten inzien](#capability-klantcontacten-inzien) | `actief` | `backend/zgw/openklant` | 1 |
| [Producten inzien](#capability-producten-inzien) | `in-ontwikkeling` | `backend/zgw/openproduct` | 5 |
| [Productthema's](#capability-product-themas) | `in-ontwikkeling` | `backend/zgw/openproduct` | 8 |
| [Productacties en -beslissingen](#capability-productacties) | `in-ontwikkeling` | `backend/zgw/openproduct` | 5 |
| [Productreferentiegegevens](#capability-product-referentiedata) | `twijfel` | `backend/zgw/openproduct` | 12 |

<a id="capability-portaal-configuratie"></a>
### Portaalconfiguratie en health (`portaal-configuratie`)

Levert feature-flags/configuratie aan de frontend en een optionele ping voor monitoring.

- **Status:** `actief`
- **Bewijs:** Frontend haalt /api/public/frontend op bij opstart; ping alleen achter flag nl-portal.support.ping-endpoint.enabled.
- **Modules:** `backend/core`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| rest | `GET /api/public/frontend` | ja | `actief` |  |
| rest | `GET /api/public/ping` | nee | `actief` |  |

<a id="capability-inloggen-sessie"></a>
### Inloggen en portaalsessie (`inloggen-sessie`)

De backend is de OIDC-client (BFF); de browser krijgt alleen een sessiecookie. Het sessie-endpoint zegt of er is ingelogd, zonder tokens of BSN.

- **Status:** `actief`
- **Bewijs:** SessionProvider in de frontend vraagt GET /api/public/sessie bij opstart; login, callback en uitloggen zijn Spring-Security-routes (/oauth2, /login, /logout).
- **Modules:** `backend/bff-authentication`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| rest | `GET /api/public/sessie` | ja | `actief` |  |
| rest | `POST /api/public/backchannel-logout` | nee | `actief` |  |

<a id="capability-zaken-inzien"></a>
### Zaken inzien (`zaken-inzien`)

Burger/ondernemer ziet zijn lopende en afgeronde zaken met status, documenten en besluiten.

- **Status:** `actief`
- **Bewijs:** getZaken/getZaak (met optionele bronsleutel) en de zaakdocument-download (zonder en met bronsleutel) gebruikt in de zakenlijst en CaseDetailsPage; recente commits.
- **Modules:** `backend/zgw/zaken`, `backend/zgw/zaken-api`, `backend/zgw/catalogi-api`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getZaken` | ja | `actief` |  |
| graphql-query | `getZaak` | ja | `actief` |  |
| rest | `GET /api/zakenapi/zaakdocument/{zaakDocumentId}/content` | ja | `actief` |  |
| rest | `GET /api/zakenapi/zaakdocument/{bron}/{zaakDocumentId}/content` | ja | `actief` |  |

<a id="capability-besluiten-inzien"></a>
### Besluiten inzien (`besluiten-inzien`)

Toont besluiten bij een zaak (via veld Zaak.besluiten).

- **Status:** `twijfel`
- **Bewijs:** Alleen veldresolvers; geen eigen ingangen meer (REST-download van besluitdocumenten verwijderd, #105), wel actief onderhouden (17 commits).
- **Modules:** `backend/zgw/besluiten`

<a id="capability-berichten-ontvangen"></a>
### Berichten ontvangen (`berichten-ontvangen`)

Berichtenbox met ongelezen-teller, berichtdetail en downloaden van bijlagen.

- **Status:** `actief`
- **Bewijs:** Alle ingangen gebruikt (MessageDetailsPage, teller in UI).
- **Modules:** `backend/zgw/berichten`, `backend/zgw/documenten-api`, `backend/zgw/objectenapi`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getBerichten` | ja | `actief` |  |
| graphql-query | `getBericht` | ja | `actief` |  |
| graphql-query | `getUnopenedBerichtenCount` | ja | `actief` |  |
| rest | `GET /api/berichten/{berichtId}/document/{documentId}/content` | ja | `actief` |  |

<a id="capability-taken-afhandelen"></a>
### Taken afhandelen (`taken-afhandelen`)

Burger ziet openstaande taken, vult het bijbehorende formulier in (incl. uploads) en dient het in.

- **Status:** `actief`
- **Bewijs:** V2-operaties en upload gebruikt in UI; geen V1-varianten meer aanwezig.
- **Modules:** `backend/zgw/taak`, `backend/zgw/documenten-api`, `backend/zgw/objectenapi`, `backend/form`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getTakenV2` | ja | `actief` |  |
| graphql-query | `getTaakByIdV2` | ja | `actief` |  |
| graphql-query | `getFormDefinitionByTaskId` | ja | `actief` |  |
| graphql-mutation | `submitTaakV2` | ja | `actief` |  |
| rest | `POST /api/taak/{taakId}/document/content` | ja | `actief` |  |

<a id="capability-eigen-zaken-case"></a>
### Eigen zaken (case-definities) (`eigen-zaken-case`)

Portaal-interne zaakafhandeling - case-definities, case-instanties en indienen van formulieren als case.

- **Status:** `verwijderd`
- **Bewijs:** Geen enkele operatie in frontend gebruikt; overlapt met ZGW-zaken; alleen onderhoudscommits (5).
- **Besluit:** site/development/adr/0010-verwijderen-case-module.md (2026-11-04); module verwijderd, zie issue 103 (log-check op externe clients door maintainer).
- **Modules:** `backend/case`

<a id="capability-betalen-ogone-direct"></a>
### Betalen (Ogone direct) (`betalen-ogone-direct`)

Burger betaalt direct via Ogone/Worldline; de PSP meldt de uitkomst via een postsale-webhook. Niet voor productie: betalen gaat voorlopig niet mee naar productie; de frontend verbergt de betaalknop zolang de module payment-direct voor de tenant uit staat.

- **Status:** `in-ontwikkeling`
- **Bewijs:** doDirectPayment/getDirectPaymentStatus gebruikt in UI; webhook wordt door PSP aangeroepen (niet door frontend, verwacht).
- **Modules:** `backend/payment-direct`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-mutation | `doDirectPayment` | ja | `in-ontwikkeling` |  |
| graphql-query | `getDirectPaymentStatus` | ja | `in-ontwikkeling` |  |
| rest | `POST /api/public/payment/direct/postsale` | nee | `in-ontwikkeling` |  |

<a id="capability-persoonsgegevens-brp"></a>
### Persoonsgegevens (BRP) (`persoonsgegevens-brp`)

Toont de persoonsgegevens van de ingelogde burger uit Haal Centraal BRP.

- **Status:** `actief`
- **Bewijs:** getPersoonV2 gebruikt (bewonersAantal als veld), 24 commits.
- **Modules:** `backend/haalcentraal-brp`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getPersoonV2` | ja | `actief` |  |

<a id="capability-bedrijfsgegevens-hr"></a>
### Bedrijfsgegevens (Handelsregister) (`bedrijfsgegevens-hr`)

Toont KvK-gegevens van de ingelogde ondernemer.

- **Status:** `actief`
- **Bewijs:** getBedrijf gebruikt; module achter flag kvk.enabled.
- **Modules:** `backend/kvk`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getBedrijf` | ja | `actief` |  |

<a id="capability-afval"></a>
### Afval (`afval`)

Toont het afvalverbruik (ledigingen en stortingen) bij het woonadres van de ingelogde burger.

- **Status:** `in-ontwikkeling`
- **Bewijs:** afvalVerbruik en afvalBelastingjaren achter flag permission.afval.enabled (#931); frontend volgt in #933.
- **Modules:** `backend/afval`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `afvalVerbruik` | nee | `in-ontwikkeling` |  |
| graphql-query | `afvalBelastingjaren` | nee | `in-ontwikkeling` |  |
| graphql-query | `afvalContactUrl` | nee | `in-ontwikkeling` |  |

<a id="capability-contactgegevens-beheren"></a>
### Contactgegevens beheren (`contactgegevens-beheren`)

Burger beheert e-mail/telefoon (digitale adressen) in OpenKlant 2, met verificatiecode.

- **Status:** `actief`
- **Bewijs:** Volledige CRUD gebruikt in EditContactInfoPage; zeer actief (43 commits openklant).
- **Modules:** `backend/zgw/openklant`, `backend/zgw/verificatie`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getUserDigitaleAdressen` | ja | `actief` |  |
| graphql-mutation | `createUserDigitaleAdres` | ja | `actief` |  |
| graphql-mutation | `updateUserDigitaleAdres` | ja | `actief` |  |
| graphql-mutation | `deleteUserDigitaleAdres` | ja | `actief` |  |

<a id="capability-klantcontacten-inzien"></a>
### Klantcontacten inzien (`klantcontacten-inzien`)

Toont eerdere contactmomenten van de burger met de gemeente.

- **Status:** `actief`
- **Bewijs:** getUserKlantContacten gebruikt.
- **Modules:** `backend/zgw/openklant`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getUserKlantContacten` | ja | `actief` |  |

<a id="capability-producten-inzien"></a>
### Producten inzien (`producten-inzien`)

Burger ziet zijn afgenomen producten (OpenProduct) met gekoppelde zaken, taken en documenten.

- **Status:** `in-ontwikkeling`
- **Bewijs:** getOpenProducten/getOpenProduct gebruikt; 48 commits in 12m.
- **Modules:** `backend/zgw/openproduct`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getOpenProducten` | ja | `in-ontwikkeling` |  |
| graphql-query | `getOpenProduct` | ja | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductenByThema` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductTypes` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductType` | nee | `in-ontwikkeling` |  |

<a id="capability-product-themas"></a>
### Productthema's (`product-themas`)

Navigatie over producten per (hoofd)thema met gekoppelde zaken en taken.

- **Status:** `in-ontwikkeling`
- **Bewijs:** 3 van 8 operaties gebruikt (ThemeOverviewPage/AppContext); actieve ontwikkeling.
- **Modules:** `backend/zgw/openproduct`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getOpenProductThemas` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductHoofdThemas` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductHoofdThemasByProducten` | ja | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductThemasHierarchy` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductThemaHierarchy` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductThema` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductThemaZaken` | ja | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductThemaTaken` | ja | `in-ontwikkeling` |  |

<a id="capability-productacties"></a>
### Productacties en -beslissingen (`productacties`)

Acties op een product (bijv. verlengen) met DMN-beslissing en prefill van formulieren.

- **Status:** `in-ontwikkeling`
- **Bewijs:** Alleen getOpenProductActiePrefill gebruikt (ProductDecisionList); overige acties nog niet aangesloten.
- **Modules:** `backend/zgw/openproduct`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getOpenProductActies` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductActie` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductActieDecision` | nee | `in-ontwikkeling` |  |
| graphql-query | `getOpenProductActiePrefill` | ja | `in-ontwikkeling` |  |
| graphql-mutation | `updateProduct` | nee | `in-ontwikkeling` |  |

<a id="capability-product-referentiedata"></a>
### Productreferentiegegevens (`product-referentiedata`)

Opvragen van bestanden, contacten, links, locaties, organisaties en prijzen uit OpenProduct.

- **Status:** `twijfel`
- **Bewijs:** 12 lijst/detail-operaties, geen enkele in frontend gebruikt; lijkt 1-op-1 API-doorgifte zonder consument.
- **Actie:** Herbeoordelen zodra de OpenProduct-frontend (producten-inzien, product-themas, productacties) af is.
- **Modules:** `backend/zgw/openproduct`

| Type | Ingang | Frontend gebruikt | Status | Voorwaarde |
|---|---|---|---|---|
| graphql-query | `getOpenProductBestanden` | nee | `twijfel` |  |
| graphql-query | `getOpenProductBestand` | nee | `twijfel` |  |
| graphql-query | `getOpenProductContacten` | nee | `twijfel` |  |
| graphql-query | `getOpenProductContact` | nee | `twijfel` |  |
| graphql-query | `getOpenProductLinks` | nee | `twijfel` |  |
| graphql-query | `getOpenProductLink` | nee | `twijfel` |  |
| graphql-query | `getOpenProductLocaties` | nee | `twijfel` |  |
| graphql-query | `getOpenProductLocatie` | nee | `twijfel` |  |
| graphql-query | `getOpenProductOrganisaties` | nee | `twijfel` |  |
| graphql-query | `getOpenProductOrganisatie` | nee | `twijfel` |  |
| graphql-query | `getOpenProductPrijzen` | nee | `twijfel` |  |
| graphql-query | `getOpenProductPrijs` | nee | `twijfel` |  |

### Modules zonder eigen ingang

| Module | Rol |
|---|---|
| `backend/graphql` | library (GraphQL-config, scalars, exceptionhandler) |
| `backend/portal-authentication` | infra (authenticatie-basis) |
| `backend/bff-authentication-test` | test-library |
| `backend/portal-authentication-test` | test-library |
| `backend/machtigingsbereik` | library (afbakening van zaak-, product- en taaktypes per machtigingsbereik) |
| `backend/zgw/objectenapi` | library (client Objecten API) |
| `backend/zgw/catalogi-api` | library (client Catalogi API) |
| `backend/zgw/zaken-api` | library (client Zaken API) |
| `backend/zgw/documenten-api` | library (client Documenten API + ClamAV; deprecated virusscan-API) |
| `backend/app` | assembly (runnable) |
| `backend/architecture-test` | test (ArchUnit) |
| `backend/gradle/license-report` | build-tooling |
| `backend/product` | verwijderd 2026-10-22; alleen lokale build/-map over (mag weg) |
<!-- END GENERATED: capabilities -->

## 5.6 Common Ground en Platform Generieke Dienstverlening

NL Portal is ontwikkeld op basis van de [Common Ground](https://commonground.nl/)-principes, een initiatief van de
Nederlandse gemeentes. De informatiearchitectuurprincipes zijn:

- **Component-gebaseerd**: NL Portal is een onafhankelijk functionerend component. Het fungeert als "Mijn Omgeving"
  voor burgers en ondernemers, en communiceert met andere componenten via gestandaardiseerde interfaces.
- **Open**: NL Portal is open source en wordt open ontwikkeld.
- **Vertrouwd**: informatiebeveiliging staat centraal in de ontwikkeling.
- **Eenmalige vastlegging**: data-opslag in NL Portal is geminimaliseerd; data wordt opgehaald bij de bron, primair
  de Common Ground-datalaag en secundair andere gegevensbronnen.
- **Regie op gegevens**: burgers kunnen gegevens inzien, waar mogelijk aanpassen, verzoeken indienen, taken uitvoeren
  en berichten ontvangen. Dit is de essentie van NL Portal: inzicht in gegevens en eenvoudige communicatie met de
  overheid.
- **Standaarden**: er wordt primair gebruik gemaakt van open standaarden.

NL Portal wordt ingezet als onderdeel van het Platform Generieke Dienstverlening, een Common Ground-initiatief dat
invulling geeft aan de gedachte van Common Ground. Dit platform bestaat uit een referentiearchitectuur en
referentiecomponenten, die samen een dienstverleningsplatform vormen. Het omvat onder andere componenten voor het
bouwen van formulieren, zaakafhandeling, logging, archivering en een portaal.

Twee belangrijke uitgangspunten binnen deze architectuur zijn:

- **Componenten in plaats van monolieten**: hierdoor kunnen in de toekomst componenten worden vervangen zonder het
  gehele platform te vervangen.
- **Data gescheiden van business logica**: data zit niet in componenten, maar wordt in een gestandaardiseerd formaat
  op een gescheiden locatie opgeslagen, wat het eenvoudiger maakt om componenten te vervangen.

Deze architectuur is niet specifiek voor de Nederlandse gemeentes, maar gebaseerd op universele
architectuurprincipes, waarbij de microservices-architectuur een basis vormt.

## 5.7 Bouwstenen in TOGAF-termen

Dit hoofdstuk legt de bouwstenen van NL Portal vast in TOGAF-terminologie; arc42 blijft de documentstructuur. De
indeling volgt [principe P-12](../principes.md#p-12-herkenbaar-in-common-ground-en-gemma) en het besluit in
[ADR 0023](../../development/adr/0023-architectuurprincipes-en-toetsing.md) (geaccepteerd):

- **Architecture building block (ABB):** een herbruikbare, oplossingsonafhankelijke bouwsteen. De ABB's volgen de lagen
  van het [Common Ground-5-lagenmodel](./04-oplossingsstrategie.md) en de rollen die GEMMA onderscheidt. Elk ABB verwijst
  naar de principes uit het [register](../principes.md) die hem sturen.
- **Solution building block (SBB):** de concrete realisatie: een Gradle-module, een frontendpakket, het Keycloak-realmtemplate
  of de Helm-chart. Elk SBB realiseert minstens één ABB.
- **Information building block (IBB):** een domeinobject uit [`GLOSSARY.md`](https://github.com/pinkroccade/nl-portal/blob/main/GLOSSARY.md),
  gekoppeld aan het informatiemodel van de bron.
- **Architecture pattern:** de [patronencatalogus](./08-dwarsdoorsnede-concepten.md#811-patronencatalogus) in hoofdstuk 8;
  elk patroon verwijst naar zijn ADR.

`BouwstenenFitnessTest` (`backend/architecture-test`) toetst de tabellen hieronder aan de code. Hij faalt op een
SBB zonder ABB, een ABB zonder principe uit het register, een ABB zonder SBB, een informatiebouwsteen waarvan de term niet
in het glossarium staat, en op een Gradle-module of frontendpakket dat niet als SBB is vermeld. Een nieuwe module
krijgt dus in dezelfde PR een regel in de SBB-tabel, in het LikeC4-model (de tag `sbb`) en in `ModuleLayers`.

De lagen volgen de nummering van [hoofdstuk 4](./04-oplossingsstrategie.md): laag 5 interactie, laag 4 business logica,
laag 3 communicatie, laag 1/2 data. NL Portal vult zelf laag 5 en een deel van laag 3 in. De ABB's op laag 4 en laag 3 (zaken, klantinteracties, basisregistraties) worden door externe
componenten geleverd (zie 5.6); de `backend/zgw/*`-, `kvk`- en `haalcentraal-brp`-modules zijn de clients en de orkestratie van NL Portal
richting die componenten. "Realiseert" betekent bij die modules: ontsluit aan de frontend, niet: levert de functie zelf.
De koppeling van een ABB aan een principe is een voorstel voor de architect; de test controleert dat het principe bestaat, niet of het inhoudelijk past.

<!-- BEGIN bouwstenen -->
### 5.7.1 Architecture building blocks

| ID | Architecture building block | Laag | Principes |
|---|---|---|---|
| ABB-01 | Presentatie en interactie voor de inwoner en het bedrijf | 5 | P-11, P-12, P-17 |
| ABB-02 | Authenticatie en portaalsessie (BFF en ID-broker) | 5 | P-01, P-02, P-18 |
| ABB-03 | Identiteit en machtigingsbereik | 4 | P-01, P-05 |
| ABB-04 | Gegevensontsluiting aan de frontend (GraphQL-contract) | 3 | P-10, P-12, P-17 |
| ABB-05 | Zaakgericht werken (zaken, besluiten, documenten, catalogi) | 4 | P-06, P-09, P-12 |
| ABB-06 | Klantinteracties | 4 | P-05, P-06, P-09 |
| ABB-07 | Taken, berichten en objecten | 4 | P-06, P-09 |
| ABB-08 | Producten en diensten | 4 | P-06, P-09 |
| ABB-09 | Basisregistraties en gemeentelijke bronnen (BRP, handelsregister, afval) | 3 | P-05, P-06, P-12 |
| ABB-10 | Betalen | 4 | P-01, P-02, P-05 |
| ABB-11 | Formulieren | 4 | P-05, P-12 |
| ABB-12 | Tenantconfiguratie, modulegate en feature flags (de kern) | 3 | P-07, P-08 |
| ABB-13 | Koppeling met bronsystemen (KoppelingClient) | 3 | P-07, P-16, P-17 |
| ABB-14 | Uitrol en hosting (Helm, configuratie, secrets) | 3 | P-03, P-04, P-07 |
| ABB-15 | Kwaliteitsborging (fitness tests, licenties, end-to-end-tests) | 3 | P-13, P-15 |

### 5.7.2 Solution building blocks

| SBB | Realiseert | Soort |
|---|---|---|
| `backend/app` | ABB-12, ABB-04 | module (assemblage) |
| `backend/core` | ABB-12, ABB-13 | module |
| `backend/graphql` | ABB-04 | module |
| `backend/portal-authentication` | ABB-03 | module |
| `backend/machtigingsbereik` | ABB-03 | module |
| `backend/bff-authentication` | ABB-02 | module |
| `backend/bff-authentication-test` | ABB-15 | testbibliotheek |
| `backend/portal-authentication-test` | ABB-15 | testbibliotheek |
| `backend/form` | ABB-11 | module |
| `backend/kvk` | ABB-09 | module |
| `backend/haalcentraal-brp` | ABB-09 | module |
| `backend/afval` | ABB-09 | module |
| `backend/payment-direct` | ABB-10 | module |
| `backend/zgw/objectenapi` | ABB-07 | clientmodule |
| `backend/zgw/catalogi-api` | ABB-05 | clientmodule |
| `backend/zgw/openklant` | ABB-06 | module |
| `backend/zgw/taak` | ABB-07 | module |
| `backend/zgw/documenten-api` | ABB-05, ABB-07 | clientmodule |
| `backend/zgw/berichten` | ABB-07 | module |
| `backend/zgw/besluiten` | ABB-05 | module |
| `backend/zgw/zaken-api` | ABB-05 | clientmodule |
| `backend/zgw/zaken` | ABB-05 | module |
| `backend/zgw/openproduct` | ABB-08 | module |
| `backend/zgw/verificatie` | ABB-06, ABB-03 | module |
| `backend/gradle/license-report` | ABB-15 | buildgereedschap |
| `backend/configuratie-referentie` | ABB-12 | buildgereedschap |
| `backend/architecture-test` | ABB-15 | testmodule |
| `frontend/packages/app` | ABB-01 | pakket |
| `frontend/packages/user-interface` | ABB-01 | pakket |
| `frontend/packages/localization` | ABB-01 | pakket |
| `frontend/packages/api` | ABB-01, ABB-04 | pakket |
| `frontend/packages/authentication` | ABB-01, ABB-02 | pakket |
| `frontend/packages/e2e` | ABB-15 | pakket (testen) |
| `keycloak/realm-template` | ABB-02 | configuratie (upstream Keycloak, [ADR 0034](../../development/adr/0034-upstream-keycloak-zonder-eigen-image.md)) |
| `helm/nl-portal` | ABB-14 | Helm-chart |

### 5.7.3 Information building blocks

| ID | Term in GLOSSARY.md | Informatiemodel |
|---|---|---|
| IBB-01 | Zaak | ZGW Zaken API (VNG) |
| IBB-02 | Besluit | ZGW Besluiten API (VNG) |
| IBB-03 | Externe taak | Objecten API met het objecttype voor taken |
| IBB-04 | Verzoek | Objecten API; verzoeken worden getoond, niet ingediend |
| IBB-05 | BRP | Haal Centraal BRP Bevragen (VNG) |
| IBB-06 | Burger | Haal Centraal BRP Bevragen: de ingeschreven persoon |
| IBB-07 | Bedrijf | KvK Handelsregister: basisprofiel |
| IBB-08 | Machtiging | Machtigingsregister van het afsprakenstelsel; NL Portal kent de machtiging zelf niet |
| IBB-09 | Zaakbron | Eigen model: `modules.zaken.bronnen` in het tenantbestand |
| IBB-10 | Tenant | Eigen model: het tenantbestand (ADR 0021) |
| IBB-11 | Afvalverbruik | Diftar-API (leveranciersspecifiek, geen standaard) |
<!-- END bouwstenen -->

De GEMMA-verwijzingen zijn gegeven als rol, niet als GEMMA-componentnaam: de bron staat in de
[normatieve bronnen](../../compliance/normatieve-bronnen.md) als niet zelf gelezen (`N-GEMMA-2`). Het koppelen van elk
ABB aan een GEMMA-referentiecomponent is een vervolgstap voor de architect. In het LikeC4-model dragen de componenten de tag
`sbb`; de tag `abb` is gereserveerd. Een toets die de tag `sbb` met de SBB-tabel vergelijkt, ontbreekt nog.
