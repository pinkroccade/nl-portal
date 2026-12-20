---
description: "NL Portal gebruikt het backend-for-frontend-patroon (RFC 10017): de backend is de enige OIDC-client en de browser krijgt alleen een sessiecookie."
---

# Authenticatie en autorisatie

Deze pagina beschrijft het authenticatiepatroon van NL Portal en de inlogroutes. De technische uitwerking (cookies, CSRF,
sessietijden, back-channel logout) staat in [arc42 8.1](./arc42/08-dwarsdoorsnede-concepten.md#81-authenticatie-en-autorisatie), het besluit en de
afweging in [ADR 0022](../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md) en
[ADR 0024](../development/adr/0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md).

## Het patroon: backend-for-frontend

NL Portal volgt het **backend-for-frontend-patroon (BFF)** uit RFC 10017 (OAuth 2.0 for Browser-Based Applications, §6.1). RFC 10017 staat
niet als eigen ID in het [bronnenregister](../compliance/normatieve-bronnen.md); de uitvoering wordt getoetst aan
ASVS 5.0 (`N-ASVS-5.0`, onder meer 10.1.1, 10.4.10, 10.4.16, 3.3, 3.5 en 7.2 tot en met 7.6) en aan het NL GOV Assurance profile for OAuth 2.0
(`N-NLGOV-OAUTH-1.1.0`), met RFC 9700 als basis (`N-RFC-9700`).

- De **backend is de enige OIDC-client** (`nl-portal-backend`, vertrouwelijk) van het Keycloak-realm van de tenant. Hij doet de
  authorization code flow met PKCE en authenticeert zich met `private_key_jwt` (PS256), nooit met een `client_secret`.
- De **browser krijgt nooit een token**. Hij heeft alleen cookies: de sessie (`__Host-Http-NLP`, `HttpOnly`, `Secure`,
  `SameSite=Strict`), een flowcookie tijdens het inloggen en een leesbaar CSRF-cookie.
- De **sessie staat in Redis** (vluchtige state, [ADR 0017](../development/adr/0017-vluchtige-state-toegestaan.md)). Daarin staat de
  afgeleide identiteit (met het BSN) als AES-256-GCM-ciphertext met een sleutel per cel ([ADR 0022](../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md), [#796](https://github.com/pinkroccade/nl-portal/issues/796)) en het ID-token voor het uitloggen; access- en refreshtokens worden niet bewaard. Valt Redis uit, dan moeten
  gebruikers opnieuw inloggen.
- **Geen resource server en geen token exchange.** De backend accepteert geen `Bearer`-tokens van buiten, doet geen token exchange en
  de client `nl-portal-m2m` bestaat niet meer. Dat is met ArchUnit afgedwongen (`AuthenticatiePadRules`).
- De **frontend** doet geen OIDC. Hij vraagt `GET /api/public/sessie` (ingelogd of niet, het inlogmiddel, de resterende tijd; nooit een
  token of BSN) en stuurt bij inloggen en uitloggen de browser naar de backend. Elke aanroep gaat same-origin met het sessiecookie en een
  CSRF-token. De bibliotheken `react-oidc-context` en `oidc-client-ts` zijn verwijderd; er staat geen token in `localStorage` of
  `sessionStorage` (een ESLint-regel keurt dat af; de enkele uitzonderingen bewaren een pad of taalkeuze, geen sessiegegeven).

### Waarom niet het eerdere patroon

Eerder was de SPA een publieke OIDC-client: het access-token stond in de browser en ging als `Bearer` naar de backend, die het per
GraphQL-aanroep valideerde en voor de BSN-claims een token exchange deed met de confidential client `nl-portal-m2m`. RFC 10017 noemt dat
het *browser-based client*-patroon en raadt het af voor toepassingen met persoonsgegevens (§6.3.4.3); een publieke client kan ook niet
voldoen aan ASVS 10.4.16 (L3). Voor een portaal met BSN's in een gedeelde runtime voor meerdere gemeenten is het BFF-patroon gekozen.
De overwogen alternatieven (token-mediating backend, een aparte gateway) staan in ADR 0022.

Wie een eigen app op de frontend-bibliotheek bouwt en zelf tokens gebruikte, moet mee veranderen. Dit is een breaking change:
vanaf 1.0.0 vraagt die een major-versie, en de compatibiliteitsbelofte van [ADR 0036](../development/adr/0036-compatibiliteitsbelofte-vanaf-1-0.md)
geldt voor de Helm-values en de REST-API, niet voor de frontendpackages.

## Inlogroutes

Alle routes lopen via dezelfde BFF-login en dezelfde toets na de callback (`Inlogbeslisser`): issuer, inlogmiddel, betrouwbaarheidsniveau
(`acr`, met een minimum per tenant) en BSN. Welke middelen een tenant aanbiedt, staat in `inlogmiddelen` van het tenantbestand; de backend
staat alleen die middelen toe, ook als iemand de login rechtstreeks aanroept. De tabel dekt ASVS 5.0 6.1.3 (meerdere
authenticatiepaden documenteren, met de controles en de sterkte die overal gelijk moeten gelden).

| Route | Stand | Hoe het loopt |
|---|---|---|
| DigiD | gebouwd | Keycloak is broker: de OIDC-koppeling met Signicat (ADR 0034). De ingebouwde mappers zetten `acr` en `nin` in de sessie, en `nin_type` = `BSN`; het BSN komt via de userinfo bij de backend, niet via het ID-token (ADR 0035) |
| Wallet (Yivi via Ver.iD) | alleen demo | OIDC-koppeling; het realm weigert hem buiten ontwikkeling; vast niveau Basis ([#529](https://github.com/pinkroccade/nl-portal/issues/529)) |
| Gebruikersnaam en wachtwoord | alleen niet-productie | Standaardformulier van Keycloak, voor ontwikkeling en test |
| DigiD Machtigen | niet gebouwd | De backend weigert een login met `LegalSubjectID` zolang machtigen voor de tenant uit staat |
| eHerkenning | niet gebouwd | De backend weigert de login en een token met een KvK-nummer; de identiteit `Bedrijf` bestaat wel in het model |
| Medewerker | bestaat niet | Medewerkers loggen niet in op het portaal. De beheerpoort gebruikt HTTP Basic met een beheerrol en is alleen intern bereikbaar |

Controles die voor alle routes gelijk zijn: een nieuw sessie-ID bij elke login, `prompt=login` (geen stille herlogin), een
inactiviteitstimeout van 15 minuten en een absoluut maximum van 8 uur (per tenant strenger), uitloggen met RP-initiated logout en
back-channel logout, een limiet op login-starts, en een sessie die alleen op het domein van haar eigen tenant geldt. De sterkte per
route is het niveau uit de tabel in arc42 8.1. DigiD Substantieel voldoet niet aan de L3-eis van hardwaregebonden authenticatie (ASVS 6.3.3);
dat is een vastgelegde afwijking (ADR 0022 besluit 12).

## Autorisatie

Na het inloggen kent de sessie een **gebruiker** (wie inlogt) en een **vertegenwoordigde** (namens wie het portaal gegevens toont;
vooralsnog altijd dezelfde burger). De sleutel voor toegang tot gegevens is (tenant, BSN van de vertegenwoordigde). Modules lezen de
identiteit alleen via de sessie. Of een module voor een tenant beschikbaar is, beslist de `ModuleGate` per request ([8.8](./arc42/08-dwarsdoorsnede-concepten.md#88-feature-flags)).
Logs en securityevents noemen (`iss`, `sub`) als actor, nooit het BSN.

## Beperkingen en open punten

Deze punten zijn bewust niet verstopt; elk heeft een issue. De volledige lijst met effect staat in
[arc42 8.1](./arc42/08-dwarsdoorsnede-concepten.md#81-authenticatie-en-autorisatie) en de toetsing per eis in het
[ASVS 5.0-verificatierapport](../compliance/asvs-5-verificatierapport-bff.md).

- BSN in de Redis-sessie: versleuteld, maar wie Redis én de sessiesleutel van de cel heeft, leest het ([epic #1311](https://github.com/pinkroccade/nl-portal/issues/1311)).
- BSN in de Keycloak-database: opgeruimd na een bewaartermijn ([#797](https://github.com/pinkroccade/nl-portal/issues/797), zie [Keycloak configuratie](../hosting-en-configuratie/keycloak.md#bsn-in-de-keycloak-database)); back-ups niet gedekt.
- Login-limiet per IP deelt een teller achter de ingress bij lege `trusted-proxies` ([#795](https://github.com/pinkroccade/nl-portal/issues/795)).
- Signicat-BSN (`nin`, `nin_type`) niet getoetst tegen echt verkeer ([#550](https://github.com/pinkroccade/nl-portal/issues/550)).
- WebKit-login in de CI-stack niet bewezen ([#788](https://github.com/pinkroccade/nl-portal/issues/788)); Redis-geheugenalarm ontbreekt ([#785](https://github.com/pinkroccade/nl-portal/issues/785)).

## DigiD en eHerkenning kort uitgelegd

**DigiD** is de digitale identiteit waarmee inwoners zich bij overheidsorganisaties identificeren. **eHerkenning** is de vergelijkbare
dienst voor bedrijven en organisaties. NL Portal kent zelf geen identiteiten: beide lopen via Keycloak als broker.
