# 22. Backend-for-frontend als authenticatiepatroon

## Status

Geaccepteerd op 2026-11-21, in de grilling-sessie van fase 0 voor de multitenancy-epic (zie het
[besluitenlog fase 0](../research/fase0-besluiten-multitenancy-bff.md), vragen Q14 en Q18 tot en met Q23).
Gebouwd in T7 (#506), met de correcties onder "Correctie na de bouw". NL Portal is daarmee niet langer volledig stateless: de BFF-sessies staan in Redis, dus Redis is een vereiste voor elke cel (zie ADR 0017; de backend blijft zonder database en zonder persistente state). Hoort bij [ADR 0021](./0021-gedeelde-multi-tenant-runtime-met-cellen.md), dat de
tenantbinding via de issuer hierop laat steunen. Steunt op [ADR 0017](./0017-vluchtige-state-toegestaan.md)
voor de sessieopslag. Raakt de ASVS-toetsing van de token exchange
([`asvs-5-l3-toetsing-token-exchange.md`](../research/asvs-5-l3-toetsing-token-exchange.md)) en de issues
#165, #166 en #167. De onderbouwing met bronnen staat in
[`auth-bff-nlgov-oauth.md`](../research/auth-bff-nlgov-oauth.md).

## Context

Tot nu toe is de frontend (een React-SPA) een publieke OIDC-client (`nl-portal`, code-flow met PKCE via
`oidc-client-ts`). Het access-token staat in de browser en gaat als `Bearer` naar de backend. De backend is
een resource server en wisselt het token met de vertrouwelijke client `nl-portal-m2m` om (RFC 8693) voor een
token met de BSN-claims.

Dat patroon past niet bij waar NL Portal heen gaat: een productiewaardige portal met BSN-gegevens die een
externe pentest moet doorstaan, in een gedeelde runtime voor meerdere gemeenten.

- **RFC 10017** (BCP 212, augustus 2026, OAuth 2.0 for Browser-Based Applications) rangschikt drie patronen
  naar veiligheid: backend-for-frontend (BFF), token-mediating backend, en browser-based client. Het raadt
  het laatste, ons huidige patroon, af voor zakelijke toepassingen en voor toepassingen met persoonsgegevens
  (§6.3.4.3), en beveelt een BFF daarvoor met nadruk aan (§6.1.4.3).
- **ASVS 5.0** eist op L2 dat tokens alleen bereikbaar zijn voor componenten die ze nodig hebben, in een
  BFF-opzet alleen de backend (10.1.1). Daar voldoen we nu niet aan. Op L3 moeten clients vertrouwelijk zijn
  met `private_key_jwt` of mTLS (10.4.16); een publieke SPA-client kan daar nooit aan voldoen.
- **De NL GOV-profielen** voor OAuth 2.0 (v1.1.0) en OpenID Connect (1.0.1) zijn pas-toe-of-leg-uit en staan
  voor vertrouwelijke clients geen `client_secret` toe, alleen `private_key_jwt` of mTLS. De huidige
  `nl-portal-m2m` gebruikt een `client_secret`.
- **Tokentype.** Keycloak 26.3 geeft access- en ID-tokens standaard allebei `typ: JWT`, en Spring accepteert
  dat. Een ID-token komt nu dus als `Bearer` door de backend.
- De oorspronkelijke productowner noemde het BFF-patroon al als doel; ADR 0017 maakte de sessieopslag ervoor
  mogelijk, maar het patroon zelf was nooit besloten.

Het modulaire karakter van de backend (modules die per tenant aan staan en via GraphQL functionaliteit in de
frontend activeren) staat los van deze keuze en blijft ongewijzigd. Deze ADR gaat over waar de tokens staan
en wie de OAuth-client is.

## Overwogen opties

| Optie | Tokens in de browser | ASVS 10.1.1 (L2) / 10.4.16 (L3) | Prijs |
|---|---|---|---|
| **Browser-based client** (huidig) | Ja, access-token en mogelijk refresh-token | Niet / niet haalbaar | Geen extra component, maar DPoP in de browser nodig om tokendiefstal te dempen; RFC 10017 raadt het af |
| **Token-mediating backend** | Access-token wel, refresh-token niet | Niet / haalbaar | Halve stap: het access-token blijft te stelen, en een aanvaller kan via de backend nieuwe tokens laten ophalen (RFC 10017 §5.1.4) |
| **BFF in de bestaande backend** (gekozen) | Nee, alleen een sessiecookie | Wel / haalbaar | Sessieopslag (Redis), CSRF-bescherming, sessiebeheer (ASVS V7), ombouw van de frontend-authenticatie |
| BFF als aparte gateway (Spring Cloud Gateway met `TokenRelay`) | Nee | Wel / haalbaar | Een extra component per cel, en een resource-server-pad dat blijft bestaan |

## Besluit

1. **De backend is de backend-for-frontend.** De bestaande Spring Boot-backend is per tenant-realm de enige
   vertrouwelijke OIDC-client, met de naam **`nl-portal-backend`**. Hij doet de login met de
   authorization code flow en PKCE. De client-registratie per tenant komt uit het tenantbestand en wordt
   gekozen op de host-tenant (ADR 0021 besluit 2). De publieke client `nl-portal` vervalt; de SPA doet geen
   OIDC meer.
2. **Tokens blijven op de server.** De browser krijgt alleen een sessiecookie met het prefix `__Host-`,
   `Secure`, `HttpOnly`, `Path=/` en zonder `Domain`. Doel is `SameSite=Strict`; of de login-callback (een
   cross-site redirect van Keycloak) daarvoor een `Lax`-cookie of een tussenstap nodig heeft, wordt in de spec
   met een test vastgesteld (RFC 10017 §6.1.3.2, ASVS 3.3.1 tot 3.3.4).
3. **Sessies in Redis**, als vluchtige state volgens ADR 0017, met de tenant als gecontroleerd sessieattribuut
   (`nlp.tenant`, door de backend gezet bij het opslaan; zie "Correctie na de bouw"). Een sessie van tenant A is
   op het domein van tenant B nooit geldig.
4. **CSRF-bescherming is verplicht** (RFC 10017 §6.1.3.3, ASVS 3.5). Het mechanisme (anti-forgery-token of
   een verplichte eigen header met strikte CORS) wordt in de spec gekozen. Muterende functies gaan nooit via
   `GET`.
5. **Sessietijden** (ASVS 7.2 en 7.3): een nieuwe sessie-ID bij elke (her)authenticatie, een
   inactiviteitstimeout van 15 minuten en een absoluut maximum van 8 uur. Een tenant mag dit binnen grenzen
   strenger instellen. Dit volgt de DigiD-eis van maximaal 15 minuten inactiviteit voor de lokale sessie
   (Koppelvlakspecificatie DigiD SAML Authenticatie 3.7, "Lokale sessie"; checklist T15); DigiD stelt geen
   absoluut maximum voor de lokale sessie, de 8 uur is een eigen keuze. Uitloggen moet de lopende sessie
   beëindigen (checklist T14).
6. **Uitloggen beëindigt alle sessies** (ASVS 7.4.1, 7.6.1): de backend maakt zijn sessie ongeldig en doet
   RP-initiated logout bij Keycloak. Back-channel logout van Keycloak naar de backend maakt de sessie ook
   ongeldig als de Keycloak-sessie eindigt.
7. **Geen token exchange meer.** Met een vertrouwelijke client krijgt de backend de BSN-claims rechtstreeks
   via mappers in de tokens voor `nl-portal-backend`. De client `nl-portal-m2m` en de exchange-stap vervallen,
   en daarmee het terugvalpad op het originele token (#166). Downscoping per downstream-API met een token
   exchange op zichzelf kan later, als een bron-API tokens met een eigen `aud` eist.
8. **Geen `Bearer`-pad van buiten.** De backend accepteert geen access-tokens van de browser of van derden.
   De enige andere ingangen zijn de postsale-webhook, die authenticeert met zijn `keyId`, en het
   back-channel-logout-endpoint (`/api/public/backchannel-logout`): dat accepteert geen Bearer-token maar een
   logout-token van de IdP van de tenant, dat volledig wordt gevalideerd (zie "Back-channel logout" onder
   Correctie na de bouw) en geen identiteit geeft, alleen een sessie beëindigt. In het realm-template staat
   `at+jwt` (RFC 9068) voor access-tokens toch aan, als verdediging in de diepte en voor toekomstige API's.
   Waar de backend een token ontvangt, valideert hij `iss` en `aud` tegen de client-registratie van de
   host-tenant.
9. **Clientauthenticatie met `private_key_jwt`, vóór livegang** (NL GOV, ASVS 10.4.16). Elke tenant heeft een
   eigen sleutelpaar. De private sleutel komt uit de secret store (ESO, ADR 0021 besluit 4.5), de publieke
   sleutel staat in het realm-template. Er is een gedocumenteerd rotatieproces. Het algoritme van de
   clientassertion is **PS256**, dat van het ID-token en het logout-token (de realmsleutel van Keycloak) is
   **RS256**. De NL GOV-profielen eisen dat de autorisatieserver RS256 ondersteunt (MUST) en bevelen PS256 aan
   (OpenID.NLGov 1.0.1 §7.2.1: PS256 is RECOMMENDED over RS256; OAuth-profiel §3.2.1). Voor de clientsleutel is
   PS256 een gebaand pad in Keycloak en Spring. Voor de realmsleutel blijft het bij RS256, een bewuste keuze: de
   eis is RS256 en een PS256-realmsleutel is een apart, niet beproefd werkstuk (onderzoek
   `site/development/research/kcc-keycloak-26-8-private-key-jwt.md`). De backend pint dat algoritme
   (`BffNamen.ID_TOKEN_ALGORITME`) en een test koppelt het aan het realm-template en aan de gegenereerde
   realms, zodat een afwijking in client of realm in CI faalt in plaats van bij de eerste login.
10. **DPoP is voor de browser niet nodig**, omdat er geen token naar de browser gaat. Sender-constrained
    tokens tussen backend en Keycloak zijn geen eis voor de livegang.
11. **Identiteit.** Het identiteitsmodel kent een **gebruiker** (wie inlogt) en een **vertegenwoordigde**
    (namens wie, en wiens gegevens het portaal toont); zie de glossary. Bij de livegang zijn die altijd
    dezelfde burger.
    - De sleutel voor datatoegang is (tenant, BSN van de vertegenwoordigde). Het BSN van de vertegenwoordigde
      is `LegalSubjectID` als die er is, anders `ActingSubjectID` (Stelsel Toegang SAML 1.0.0).
    - Logs en securityevents gebruiken (`iss`, `sub`) als actor, nooit het BSN.
    - Een token met `LegalSubjectID` wordt geweigerd zolang machtigen voor de tenant uit staat; een token met
      een KvK-nummer wordt geweigerd zolang het inlogmiddel eHerkenning voor de tenant uit staat.
    - In de code wordt de term `aanvrager` vervangen door `vertegenwoordigde`.
12. **Minimum betrouwbaarheidsniveau per tenant.** Het tenantbestand legt het minimum vast (standaard
    DigiD Substantieel). De backend weigert een login met een lager niveau. Dat DigiD Substantieel niet
    voldoet aan de L3-eis van hardwaregebonden, phishingbestendige authenticatie (ASVS 6.3.3), is een
    vastgelegde afwijking. DigiD geeft het niveau terug als `AuthnContextClassRef` (Basis
    `PasswordProtectedTransport`, Midden `MobileTwoFactorContract`, Substantieel `Smartcard`, Hoog
    `SmartcardPKI`) en eist dat een inlogpoging met een te laag niveau wordt afgebroken. Of de
    DigiD-koppeling in Keycloak dit niveau als claim doorgeeft, toetst een prototype.
13. **Keycloak: laatste stabiele release** (nu 26.8; minimaal 26.4 vanwege `at+jwt` sinds 26.2 en
    DPoP-ondersteuning sinds 26.4). Docker-compose en de documentatie volgen de laatste stabiele release; een
    upgrade gaat eerst via dev, en keycloak-config-cli moet die versie ondersteunen (zie ADR 0021 besluit 6).
    Beveiligingspatches gaan vóór de tool: zit een patch alleen in een release die keycloak-config-cli niet
    ondersteunt, dan wint de patch en worden realm-wijzigingen bevroren of handmatig onder change-procedure
    doorgevoerd tot de tool volgt, of wordt de tool vervangen (Crossplane, ADR 0021 besluit 6).

14. **Eén authenticatiepad, architectonisch geborgd.** De BFF-login is het enige authenticatiepad. Dit staat
    in arc42 §8 en wordt met architectuurregels (ArchUnit) afgedwongen: geen resource-server- of
    `Bearer`-configuratie, geen `JwtDecoder` en geen token exchange in de code; de identiteit wordt alleen
    via de sessie gelezen, via één leesroute in de authenticatiemodule; geen module bouwt zelf een
    `Authentication`. Enige uitzondering op "geen `JwtDecoder`" is de validatie van het logout-token van de IdP
    bij back-channel logout: een **exacte, volledig gekwalificeerde set klassen**
    (`AuthenticatiePadRules.LOGOUT_VALIDATIE`: `LogoutTokenDecoders`, `JwksLogoutTokenDecoders` en
    `LogoutTokenValidator`, met hun geneste klassen). Geen naamafspraak: een andere klasse in hetzelfde pakket,
    ook met `LogoutToken` in de naam, valt er niet onder, en ook de Nimbus-processor en -verifier zijn buiten die
    set verboden. De validatie is zelf gebouwd en niet de `OidcBackChannelServerLogoutHandler` van Spring
    Security (7.1.2; onderzoek `site/development/research/auth-bff-nlgov-oauth.md`): het endpoint moet per
    tenant de sleutels van de realm van de host-tenant gebruiken, een herhaald `jti` over replica's weigeren,
    een tombstone per `sid` zetten tegen de race met een nog lopende login, en elke weigering als securityevent
    met vaste reden vastleggen. Een nieuwe uitzondering is een bewuste wijziging van die set, met een
    ADR-toelichting.

## Correctie na de bouw

- **Tenant als sessieattribuut, niet in de Redis-sleutel.** De sleutel is de sessie-ID zelf (256 bit, door Spring Session
  onder één vaste naamruimte). Spring Session beheert die sleutel; een eigen sleutelopbouw met de tenant erin zou tegen
  dat beheer ingaan (opschonen, verlopen, indexen) en dwingt de Redis-ACL per tenant af, terwijl de sessie-ID uit een cookie
  komt dat al aan het domein van de tenant gebonden is. De sleutel was en blijft niet geheim; de bescherming zit in de
  entropie van de sessie-ID en in de tenantcontrole. In plaats daarvan
  slaat de backend bij het opslaan de tenant (OIN) op als attribuut, en vergelijkt `SessieBewakingFilter` dat bij elk
  request met de tenant van de host. Een afwijking maakt de sessie ongeldig (401) en wordt als securityevent gelogd. De
  tenant is dus een gecontroleerd attribuut van de sessie, geen onderdeel van haar adres.
- **`SameSite=Strict` met een tussenpagina.** De sessiecookie (`__Host-Http-NLP`) is `Strict`. De callback zet hem op een
  cross-site redirect; daarom antwoordt de callback met een tussenpagina met `meta refresh` naar het terugkeerpad, zodat de
  eerste navigatie al first-party is. **Niet in een browser getoetst:** dit gedrag is alleen op protocolniveau getoetst (de
  rooktest volgt de `meta refresh` zonder browser); de toets in Chromium, Firefox en WebKit (Playwright) hoort bij T25
  ([#524](https://github.com/pinkroccade/nl-portal/issues/524)). De flowcookie (`__Host-nlp-flow`) is `Lax`, wordt bij de callback eenmalig gelezen
  (`GETDEL`) en bevat alleen een verwijzing.
- **Niveau per inlogmiddel.** De callback zet de `acr` van het ID-token om via een vaste tabel (arc42 8.1) en weigert een
  onbekende of lege waarde; het minimum per tenant komt uit het tenantbestand.
- **BSN alleen via userinfo.** Het BSN (`acting_subject_id`) en het BSN van een vertegenwoordigde (`legal_subject_id`) zitten niet in het ID-token en niet in het access-token; de backend
  haalt ze bij de callback uit het userinfo-antwoord van Keycloak en weigert een ID-token met een van beide claims. Het ID-token dat in de sessie blijft voor
  `id_token_hint` bevat daardoor geen BSN en geen identificerende claims (`preferred_username`, `name`, `email`); `sub` is het
  Keycloak-gebruikers-ID. De rooktest `keycloak:bff-login-test` toetst dat.
- **Restrisico: BSN in de Redis-sessie (afgedekt in #796).** De afgeleide identiteit, met het BSN van de ingelogde burger, staat in de sessie in Redis,
  omdat modulecalls het BSN nodig hebben. Besluit (21-11): dit is een restrisico. Mitigaties: Redis-ACL (één gebruiker per cel; geen ACL per tenant, zie [ADR 0037](./0037-assume-breach-binnen-een-cel.md)), TLS naar Redis buiten
  ontwikkeling, geen persistentie, TTL op elke sleutel en een allowlist-serializer. De versleuteling op applicatieniveau die dit besluit als
  voorwaarde voor de eerste productie-uitrol noemde (AES-GCM, de sessie-ID als AAD; criterium in T26,
  [#525](https://github.com/pinkroccade/nl-portal/issues/525)) is gebouwd in [#796](https://github.com/pinkroccade/nl-portal/issues/796):
  de identiteit staat als AES-256-GCM-ciphertext in de sessie, met een nonce per versleuteling en als AAD het sessie-ID en de OIN van de tenant. Een gekopieerde of
  gemanipuleerde waarde is dus onbruikbaar en een sessie van een andere tenant of onder een ander ID geldt als geen sessie. De sleutel geldt per cel, komt uit de secret store en
  heeft een versienummer in een sleutelring, zodat hij roteert zonder dat sessies vervallen. Bestaande leesbare sessies vervielen bij de uitrol
  (eenmalig opnieuw inloggen). Wat overblijft: wie zowel Redis als de sessiesleutel van de cel heeft, kan de identiteit lezen; het BSN staat in het geheugen van de backend.
  Zie [de hosting-handleiding](../../hosting-en-configuratie/deployment-guide.md#sessiesleutel-van-de-cel).
- **NameQualifier-controle van het BSN** zit in de broker-mapper `nlportal-saml-attribute-note-mapper` (instelling
  `nameid.qualifier`, bij DigiD en Toegang `urn:nl-eid-gdi:1.0:id:legacy-BSN`), niet in de backend. Reden: alleen de broker ziet de
  SAML-assertie na de handtekeningcontrole; de userinfo die de backend leest, bevat alleen de waarde en geen kwalificatie, dus de
  backend kan een pseudoniem of sectoraal nummer dat aan het formaat voldoet niet van een BSN onderscheiden. De mapper eist een
  `NameID` met precies die `NameQualifier` (hoofdlettergevoelig); een andere of ontbrekende kwalificatie, of een gewone
  tekstwaarde, laat de login falen en zet geen notitie. De weigering is een beveiligingsevent in de Keycloak-log (OIN van de gemeente, realm, koppeling en
  uitgever van de assertie als actor; nooit de waarde of de NameID, want die bevat het BSN). De backend houdt zijn eigen vangnet
  (sectorprefix `s00000000:`, negen cijfers, elfproef) en logt een weigering van de login met OIN en actor, nooit met BSN. Het
  realm-template zet de toets buiten ontwikkeling nooit uit; in ontwikkeling staat hij uit (`nameid.qualifier.toets=uit`) omdat de DigiD-simulator (Keycloak) gewone
  tekstattributen stuurt. De toets is fail-closed: zonder instelling, of met een lege, geldt `urn:nl-eid-gdi:1.0:id:legacy-BSN`, en alleen de exacte
  waarde `uit` zet hem uit (de realmtest bewaakt dat het template dat buiten ontwikkeling niet doet). Restrisico: de werkelijke `NameQualifier` van de
  DigiD-preproductie is nog niet geverifieerd tegen echt DigiD-verkeer ([#550](https://github.com/pinkroccade/nl-portal/issues/550)).
  Een weigering in Keycloak bereikt de backend niet als aparte gebeurtenis: Keycloak toont een foutpagina en de backend logt de login niet.
- **BSN-kwalificatie bij een DigiD-broker via OIDC (Signicat)**: komt DigiD via een OIDC-broker binnen, dan is er geen SAML-assertie en geen `NameQualifier`. Signicat
  documenteert voor DigiD de claims `nin` (het BSN), `nin_type` (`BSN` bij sectorcode `s00000000`, `SSN` bij `s00000001`), `nin_issuing_country` en `idp_id`
  (sectorcode en nummer), en zegt dat een onverwachte sectorcode de authenticatie moet afbreken
  ([Signicat, DigiD attributes reference](https://developer.signicat.com/identity-methods/digid/attribute-reference)). `nlportal-oidc-claim-note-mapper` heeft daarom een
  optionele, fail-closed kwalificatietoets: is `qualifier.claim` ingesteld (voor Signicat `nin_type`), dan moet die claim van het gevalideerde ID-token exact
  `qualifier.value` (`BSN`) zijn zodra de BSN-claim een waarde heeft; een andere, ontbrekende of niet-tekstuele waarde laat de login falen met een beveiligingsevent
  (OIN, realm, koppeling en uitgever van het token als actor; nooit de waarde). Alleen `qualifier.toets=uit` zet hem uit (alleen ontwikkeling). Restrisico: er is nog
  geen realm-fragment voor Signicat. Niet vastgesteld uit een primaire bron zijn de `acr`-waarden van DigiD via Signicat, of `nin` in het ID-token of in userinfo
  komt (Signicat: standaard niet in het ID-token; de mapper leest alleen het ID-token, dus de client bij Signicat moet dat instellen), de claim voor DigiD Machtigen
  en het gedrag bij `Strip sector code from nameId`. De toets is niet getest tegen een echte Signicat-tenant; dat blijft nodig vóór de eerste DigiD-productie-uitrol (#550).
- **Back-channel logout (T24, #523).** De backend beantwoordt `POST <origin van de tenant>/api/public/backchannel-logout` (de host bepaalt de tenant, dus elke tenant heeft zijn eigen logout-URI; buiten CSRF en de Origin-regel, want de IdP is geen browser en het token is de authenticatie). Het logout-token wordt volledig getoetst: ondertekend met het algoritme van de realm (RS256) en de sleutels van de realm van de host-tenant, `iss` exact de issuer van die tenant (een token van een andere tenant wordt geweigerd voordat er een sleutel wordt opgehaald), `aud` de client, `typ` in de kop uitsluitend `logout+jwt`, `iat` aanwezig en hooguit twee minuten oud (plus een scheefloop van 60 seconden naar de toekomst), een aanwezige `exp` niet verstreken, `events` met de back-channel-logout-gebeurtenis, geen `nonce`, `jti` aanwezig en hooguit één keer verwerkt, en een `sid`. Elke afwijking is een 400 zonder uitleg en een securityevent met een vaste reden. Het register `nlp:sid:<OIN>:<sid>` (een set in Redis, met een TTL van de absolute sessieduur) koppelt de `sid` van het ID-token aan de portaalsessies van die tenant; de logout verwijdert ze uit de gedeelde sessiestore en vereist dus geen sticky replica. Het `jti` staat in Redis (`nlp:logout-jti:<OIN>:<jti>`, tien minuten), dus een replay op een andere replica is ook geweigerd. Een logout-token met alleen `sub` (zonder `sid`) wordt geweigerd; Keycloak stuurt de `sid` mee met `backchannel.logout.session.required`. Uitzondering op de regel "geen `JwtDecoder`" (besluit 14): alleen de exacte set klassen van besluit 14 mag de handtekening van het logout-token van de IdP controleren; dat is geen Bearer-token van een client en levert geen identiteit op. De sleutels komen uit een eigen JWKS-cache (cooldown van 60 seconden, ook na een mislukte ophaal) in plaats van de standaardophaal van Spring, die bij elke onbekende `kid` opnieuw ophaalt. De `jti` wordt pas vastgelegd nadat de sessies zijn verwijderd, zodat een herhaling na een storing geen replay is. Vóór de verwijdering staat een tombstone per `sid` (`nlp:sid-uit:<OIN>:<sid>`, met TTL): een login die tegelijk nog een sessie aanmaakt, of een sessie die de verwijdering miste, wordt bij het opslaan en bij elk volgend verzoek alsnog beëindigd. Het endpoint heeft een eigen limiet per IP en per tenant. Restrisico: de aflevering is best effort (Keycloak herhaalt niet); een gemiste logout laat de portaalsessie staan tot haar eigen timeouts (15 minuten inactiviteit, 8 uur absoluut) of tot de tombstone hem vangt, en lokaal in de compose bereikt Keycloak het tenantadres niet. Het formaat van het logout-token van een echte Keycloak (kop, claims, handtekening tegen de JWKS) is vastgelegd in `keycloak/integratietest/backchannel.test.mjs`. Geen stille herlogin: de SSO-tijden van het realm zijn nooit langer dan de portaaltijden en elke login begint met `prompt=login` en, als er een portaalsessie is, met een `end_session` voor de Keycloak-sessie van de eerdere login (zie [ADR 0034](./0034-upstream-keycloak-zonder-eigen-image.md)).

## Moduleverdeling

De authenticatiecode staat in drie modules met elk één verantwoordelijkheid, buiten `zgw/`:

- `portal-authentication` — het identiteitsmodel (`Gebruiker`, `Vertegenwoordigde`, `PortalAuthentication`) dat alle modules lezen, met `portal-authentication-test` voor de testhulpen.
- `bff-authentication` — de BFF zelf (pakket `nl.nlportal.bff`), met `bff-authentication-test` voor `ModuleTestApplicatie`. Alleen `app` en `app-dev` nemen hem op; geen module gebruikt BFF-klassen in `main`.
- `machtigingsbereik` — de configureerbare afbakening van zaak-, product- en taaktypes per machtiging. Dit is autorisatie van gegevens, geen authenticatie, en kent de machtiging zelf niet.

De vroegere module `zgw/common-ground-authentication` bundelde dit en gaf `:core` en `:portal-authentication` via `api(...)` door aan elf modules die er niets van gebruikten. Modules hangen nu direct af van wat ze gebruiken. De config-prefix `nl-portal.authentication.machtingsdienst` is `nl-portal.machtigingsbereik` geworden, zonder alias, omdat er nog niets live was (#753). Die runtimebrede prefix is inmiddels vervallen: het bereik staat per tenant in `modules.machtigingsbereik` (#845).

## Gevolgen

- **Frontend:** `react-oidc-context`, `oidc-client-ts` en de token-afhandeling verdwijnen. De SPA praat
  same-origin met `/graphql` en `/api`, met de sessiecookie en de CSRF-bescherming. Inloggen en uitloggen
  zijn navigaties naar de backend. Wat de UI over de gebruiker weet, komt van een backend-endpoint, niet uit
  een gedecodeerd token. Dit sluit aan op de eigen inlogpagina (#485): de backend start de login met het
  gekozen inlogmiddel en weigert een uitgeschakeld inlogmiddel.
- **Backend:** `oauth2Login` per tenant, Spring Session met Redis, CSRF, logout (RP-initiated en
  back-channel) en `private_key_jwt`. `common-ground-authentication` verliest de converter, de token exchange
  en het resource-server-pad. Resolvers lezen de identiteit uit de sessie.
- **Keycloak:** per tenant-realm één client `nl-portal-backend` (vertrouwelijk, "Signed JWT", `at+jwt` aan,
  exacte redirect-URI's op het gemeentedomein) met mappers voor de BSN-claims en het betrouwbaarheidsniveau.
  `nl-portal` en `nl-portal-m2m` vervallen in het realm-template en in de docker-compose-realms.
- **Hosting:** Redis is verplicht voor elke cel (ADR 0017 punt 3); bij uitval moet de gebruiker opnieuw
  inloggen, er gaan geen gegevens verloren.
- **Documentatie:** het authenticatiepatroon in arc42 en het C4-model (#215) beschrijft voortaan de BFF; de
  ASVS-toetsing van de token exchange wordt herzien.
- **Breaking change**, toegestaan onder [ADR 0012](./0012-breaking-changes-tot-eerste-productie-release.md):
  eigen apps op de frontend-library die zelf tokens gebruiken, moeten mee.

## Normatieve herleiding

| Bron | Eis | Hoe dit besluit eraan voldoet |
|---|---|---|
| RFC 10017 §6.1 | BFF voor toepassingen met persoonsgegevens; vertrouwelijke client; cookie-eisen; CSRF | Besluit 1 tot en met 4 |
| ASVS 5.0 10.1.1 (L2) | Tokens alleen bij de backend | Besluit 2 en 8 |
| ASVS 5.0 10.4.16 (L3) | Vertrouwelijke client met `private_key_jwt` of mTLS | Besluit 1 en 9 |
| ASVS 5.0 9.2.2, RFC 9068 | Tokentype afdwingen, ID-token niet als access-token | Besluit 8 (geen `Bearer`-pad, `at+jwt` aan) |
| ASVS 5.0 9.2.3, 9.2.4, 10.3.1 | `iss` en `aud` valideren | Besluit 8, ADR 0021 besluit 2.6 |
| ASVS 5.0 10.3.3 | Unieke gebruikersidentiteit over issuers | Besluit 11 |
| ASVS 5.0 3.3, 3.5 | Cookies en CSRF | Besluit 2 en 4 |
| ASVS 5.0 7.2, 7.3, 7.4, 7.6 | Sessiebeheer, timeouts, uitloggen, federatie | Besluit 3, 5 en 6 |
| ASVS 5.0 6.3.3 (L3) | Hardwaregebonden, phishingbestendige authenticatie | Besluit 12 (gedocumenteerde afwijking voor DigiD Substantieel) |
| NL GOV OAuth 2.0 v1.1.0, OpenID.NLGov 1.0.1 | PKCE (S256); geen `client_secret` | Besluit 1 en 9 |
