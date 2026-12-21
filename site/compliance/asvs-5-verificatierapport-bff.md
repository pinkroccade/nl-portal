# OWASP ASVS 5.0

Verificatierapport: gedeelde runtime met BFF

Toetsing van de gebouwde runtime uit epic [#499](https://github.com/pinkroccade/nl-portal/issues/499)
([ADR 0021](../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md) en
[ADR 0022](../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md)) aan OWASP ASVS 5.0 (level 2,
level 3 waar ADR 0022 dat vraagt), RFC 10017, de NL GOV-profielen voor OAuth en OpenID Connect en de DigiD-eisen.
Ticket: T26 ([#525](https://github.com/pinkroccade/nl-portal/issues/525)).

- **Stand:** `main` op commit `d1b4bac26` (na PR #781 en #787), 2026-12-03.
- **Toetser:** een security-agent die de runtime niet zelf heeft gebouwd. Het rapport toetst de code, de configuratie
  en de tests; er is geen pentest en geen DAST gedaan.
- **Review:** op 2026-12-03 onafhankelijk nagelopen (steekproef van de rijen tegen code en tests, eisnummers tegen de
  ASVS-brontekst, RFC 10017 tegen de RFC-tekst). Gecorrigeerd: 3.4.3, 10.3.3, 10.3.4, RFC 10017 §6.1.3.5 en §6.3.4.3,
  het niveau van 6.3.3 en de toelichting bij V11 en V12; de tellingen zijn daarop bijgewerkt.
- **Plaats:** onder `site/compliance/`, omdat dit een vastgelegde toetsing met status per eis is, naast het
  [register van normatieve bronnen](normatieve-bronnen.md). Onderzoek vóór een besluit hoort onder
  `site/development/research/`; dit is het omgekeerde: toetsing ná de bouw.

## Samenvatting

| Status | Aantal getoetste rijen |
|---|---|
| Voldoet | 66 |
| Voldoet gedeeltelijk | 14 |
| Voldoet niet | 4 |
| Niet van toepassing (waarvan 1 vastgelegde afwijking) | 10 |
| Niet geverifieerd | 15 |
| **Totaal** | **109** |

Een rij is één eis, of een paar eisen met hetzelfde bewijs (bijvoorbeeld 9.2.3 en 9.2.4). De rij "Overige 13.4.x"
verwijst naar het register en telt niet mee.

"Niet geverifieerd" is geen "voldoet": het betekent dat het bewijs ontbreekt of buiten het bereik van deze toets
lag. Onbekend is niet nul.

**Bevindingen met hoge ernst:**

- [#795](https://github.com/pinkroccade/nl-portal/issues/795): de limiet op login-starts per herkomst-IP deelt in de
  geleverde Helm-configuratie (lege `trustedProxies`, Ingress rechtstreeks naar de backend) één teller voor alle
  burgers achter een ingress-pod. 31 verzoeken per minuut blokkeren het inloggen voor een hele gemeente.

**Overige nieuwe bevindingen:**

| Issue | Ernst | Onderwerp |
|---|---|---|
| [#796](https://github.com/pinkroccade/nl-portal/issues/796) | Midden, blokkerend vóór productie; opgelost | BSN onversleuteld in de Redis-sessie; de AES-GCM-versleuteling die ADR 0022 aan T26 koppelt, ontbrak. Opgelost met AES-256-GCM en een sleutelring per cel |
| [#797](https://github.com/pinkroccade/nl-portal/issues/797) | Midden | BSN in de Keycloak-database (NameID, mogelijk sessie-notes) zonder besluit of opschoning; inmiddels verwerkt, zie [de bijwerking](#bijwerking-na-de-toetsing-797) |
| [#798](https://github.com/pinkroccade/nl-portal/issues/798) | Laag | Logout-token accepteert ook `typ: JWT` of geen `typ` (ASVS 10.5.5) |
| [#799](https://github.com/pinkroccade/nl-portal/issues/799) | Laag | De runtime start zonder TLS naar Redis, ook in productie |
| [#841](https://github.com/pinkroccade/nl-portal/issues/841) | Hoog | De runtime start zonder Redis-host of -wachtwoord, ook in productie; opgelost met een weigering in productie en acceptatie |
| [#800](https://github.com/pinkroccade/nl-portal/issues/800) | Laag | Geen cross-tenant-rapport per release; het PR-artefact verloopt na 14 dagen |
| [#801](https://github.com/pinkroccade/nl-portal/issues/801) | Laag | Correlatie-ID van beveiligingsevents niet gekoppeld; Keycloak-loginevents staan uit |
| [#802](https://github.com/pinkroccade/nl-portal/issues/802) | Laag | Navigatiegeschiedenis in `localStorage` blijft na uitloggen staan |
| [#803](https://github.com/pinkroccade/nl-portal/issues/803) | Laag (latent) | `legal_subject_id` staat in het ID-token en daarmee straks in `id_token_hint` |
| [#807](https://github.com/pinkroccade/nl-portal/issues/807) | Laag | CSP heeft `base-uri 'self'`; ASVS 3.4.3 eist `'none'` (uit de review) |

**Bestaande open punten die deze toets bevestigt:** [#214](https://github.com/pinkroccade/nl-portal/issues/214)
(GraphQL zonder dieptelimiet, ASVS 4.3.1), [#785](https://github.com/pinkroccade/nl-portal/issues/785) (geen
geheugenalarm op Redis), [#788](https://github.com/pinkroccade/nl-portal/issues/788) (WebKit-login niet bewezen, geen
https in de CI-stack), [#666](https://github.com/pinkroccade/nl-portal/issues/666) (menu verbergt een uitgeschakelde
module nog niet; nadien opgelost in [#921](https://github.com/pinkroccade/nl-portal/pull/921)), [#550](https://github.com/pinkroccade/nl-portal/issues/550) (NameQualifier tegen echt DigiD-verkeer
en het Signicat-pad) en [#529](https://github.com/pinkroccade/nl-portal/issues/529) (niveau en BSN-claim van een echte
wallet).

**Over testdekking.** Tot #787 gaf elk echt logout-token van Keycloak een 400, omdat Keycloak `typ: logout+jwt` zet en
de unittests zelfgemaakte tokens met `typ: JWT` gebruikten. De unittests waren groen en het gedrag fout. Dat geldt als
patroon: een test die een token zelf maakt, bewijst niets over het formaat van de echte IdP. Waar dit rapport alleen
unittests als bewijs heeft voor iets wat Keycloak of DigiD levert, staat dat erbij. Zie ook #798.

## Bronnen en wat er gelezen is

| Bron | Versie | Hoe gelezen |
|---|---|---|
| `N-ASVS-5.0` | 5.0.0 (2025-05-30) | De eisentabellen van V2, V3, V4, V7, V8, V10, V14 en V16 op 2026-12-03 via een fetch-tool die de tekst samenvat; 10.5.5 en 10.6.2 letterlijk. V6, V9 en V11 niet opnieuw gelezen: nummers uit het eerdere [onderzoek](../development/research/asvs-5-l3-token-exchange.md). V12 en V13 niet opnieuw gelezen. Bij de review op 2026-12-03 zijn de nummers, niveaus en eisteksten van de rijen in V2, V3, V4, V6, V7, V8, V9, V10, V11, V13, V14 en V16 letterlijk gecontroleerd tegen de Markdown-bronbestanden van de tag `v5.0.0_release`. |
| RFC 10017 (BCP 212, augustus 2026), OAuth 2.0 for Browser-Based Applications | RFC 10017 | Op 2026-12-03 de inhoudsopgave en §6.1 (BFF) via een samenvattende fetch-tool. Bij de review dezelfde dag de tekstversie van de RFC letterlijk gelezen: §6.1.2.2, §6.1.3.1 tot en met §6.1.3.6, §6.1.4.3 en §6.3.4.3. §6.3.4.3 bestaat ("Summary" van de dreigingsanalyse van de browser-based client) en zegt wat ADR 0022 eraan ontleent. |
| `N-NLGOV-OAUTH-1.1.0` | 1.1.0 | Niet opnieuw gelezen; volgt het register (hoofdstuk 1 t/m 5 letterlijk gelezen op 2026-11-21). |
| OpenID.NLGov 1.0.1 | 1.0.1 | Niet zelf gelezen; de verwijzing naar §7.2.1 (PS256 aanbevolen, RS256 verplicht) komt uit ADR 0022. Bij de review gecontroleerd in de huidige Logius-werkversie (20 november 2026), niet in versie 1.0.1 zelf: §7.2.1 "Algorithms" zegt "MUST support RS256" en "usage of PS256 is RECOMMENDED over RS256". |
| DigiD: Koppelvlakspecificatie DigiD SAML Authenticatie 3.7 en de DigiD-checklist (T14, T15) | Zoals ADR 0022 ze noemt | **Niet zelf gelezen.** De eisen komen uit ADR 0022; de toets is of de code doet wat de ADR zegt. |
| `N-RFC-9700` | RFC 9700 | Niet opnieuw gelezen. |

Eisnummers en niveaus zijn waar mogelijk tegen de ASVS-tabellen gecontroleerd. Waar een eis niet tegen de brontekst is
gecontroleerd, staat dat in de rij.

## Lezing van ASVS 8.3.1 (tenant uit de host)

ASVS 5.0 8.3.1 (L1) vraagt autorisatie af te dwingen op een vertrouwde servicelaag, niet op iets wat de gebruiker kan
manipuleren. Het eerdere [onderzoek](../development/research/multitenancy-bio-asvs-tenantscheiding.md) las dat als
"tenant niet alleen uit `Host` of een header, maar uit het gevalideerde token". ADR 0021 (besluit 2) vroeg deze lezing
hier vast te leggen.

**Onze lezing:** de host is invoer van de client, maar telt alleen als selector binnen een gesloten allowlist, en
geeft op zichzelf geen toegang tot gegevens. De autorisatie zit in drie bindingen die de client niet kan zetten:

1. De host wordt genormaliseerd en exact tegen de allowlist gezocht; forwarded-headers tellen alleen van vertrouwde
   proxy's, en een onbekende host krijgt een kale 404 (`backend/core/src/main/kotlin/nl/nlportal/core/tenancy/TenantWebFilter.kt:43-60,65-103`;
   `TenantResolutionIT`, `TrustedProxyIT`, `ForwardedHeadersIT`; in de e2e-suite `onbekende-host.spec.ts`).
2. Bij de callback moet het ID-token van de realm van de host-tenant komen: `iss` en `aud`/`azp` tegen de registratie
   van die tenant (`Inlogbeslisser.kt:70-75`), de registratie-id is de OIN van de host (`BffAuthenticatie.kt:119`,
   `BffFilters.kt:183-189`), en de `iss`-parameter van de authorization response moet exact de issuer zijn
   (`BffFilters.kt:191-197`).
3. Elke sessie draagt de tenant als attribuut en wordt bij elk request tegen de host-tenant gehouden; een afwijking maakt
   de sessie ongeldig met een securityevent (`BffFilters.kt:227-233`; `TenantBindingTest`, `GraphQlSessieTest`; in de
   e2e-suite "cookie: de sessie van De Bosrand levert op Het Wijde Veld niets op").

Een gebruiker kan met een andere host dus alleen een andere tenant kiezen waarin hij niet is ingelogd. Daarmee
**voldoet** de runtime aan 8.3.1 en 8.4.1 in deze lezing. Een auditor die eist dat de tenant uit het token *komt* in plaats
van ertegen wordt *gecontroleerd*, krijgt hetzelfde resultaat: de sessie-identiteit komt uit een token waarvan `iss` aan
de host-tenant gebonden is. Voorwaarde blijft dat de ingress `X-Forwarded-Host` en `Forwarded` overschrijft en dat
`trustedProxies` alleen de ingress noemt; dat is een eis aan de uitrol. Voor het herkomst-IP (zie #795, #811) is dit getoetst
in een echte ingress: de CI-job `ingress-limiet` draait `IngressHerkomstTest` op kind achter ingress-nginx en achter Istio (Gateway API). De
host-headers (`X-Forwarded-Host`, `Forwarded`) zitten niet in die toets.

## Vastgelegde afwijking: ASVS 6.3.3 (L3-deel)

ASVS 6.3.3 (L2) vraagt meerfactorauthenticatie, en op L3 dat één factor hardwaregebonden is en phishingbestendig. Het
L2-deel haalt DigiD Substantieel wel; de afwijking betreft alleen het L3-deel. DigiD Substantieel (het standaard
minimum per tenant) voldoet daar niet aan, en NL Portal kan dat niet oplossen: de burger logt in bij DigiD.
ADR 0022 (besluit 12) legt de afwijking vast. Compenserend: het minimumniveau wordt bij de callback afgedwongen
(`Inlogbeslisser.kt:88-91`), Keycloak vraagt het minimum op bij DigiD (`authnContextComparisonType: minimum`,
`keycloak/realm-template/inlogmiddel/digid.json:24-25`), de validator weigert een minimum onder Substantieel in
productie, en de sessie is kort (15 minuten inactiviteit, 8 uur absoluut). Een gemeente kan per tenant DigiD Hoog
eisen. **Status: bewust niet toegepast**, met besluit.

## Toetsing per eis

Kolommen: eis (ASVS-nummer en niveau, of de andere bron), status, bewijs (code `pad:regel`, tests), afwijking of
bevinding. Paden in de BFF zijn relatief aan
`backend/bff-authentication/src/main/kotlin/nl/nlportal/bff/`, tenzij anders
vermeld.

### V2 Validatie en bedrijfslogica

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 2.2.2 (L1) validatie op een vertrouwde laag | Voldoet | Inlogmiddel, niveau, BSN (elfproef), `returnTo` en `iss` worden in de backend getoetst (`Inlogbeslisser.kt:78-96,163-167`; `InlogStartResolver.kt:87-95`) | Alleen de BFF getoetst, niet de modules |
| 2.4.1 (L2) anti-automatisering zonder DoS | Voldoet niet | Limieten per tenant en IP op login-start en back-channel logout (`Limiet.kt:37-93`, `InlogStartResolver.kt:66-78`, `BackchannelLogout.kt:256-268`; `LoginStartLimietTest`, `BackchannelLogoutLimietTest`) | [#795](https://github.com/pinkroccade/nl-portal/issues/795): in de geleverde chart telt het IP van de ingress, dus de limiet is zelf de DoS. Standaardwaarden zonder belastingdata. Alleen getest met localhost als vertrouwde proxy |

### V3 Webfrontend

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 3.3.1 (L1) `Secure` en `__Host-`/`__Secure-` | Voldoet | Sessie `__Host-Http-NLP`, flow `__Host-nlp-flow`, CSRF `__Host-XSRF-TOKEN`, alle `Secure` (`BffNamen.kt:23-29`; `BffAutoConfiguration.kt:209-220`; `PreAutorisatieRepository.kt:138-149`; `BffSecurityConfigurer.kt:95-100`); `InloggenTest` "alle cookies hebben de vaste attributen" | - |
| 3.3.2 (L2) SameSite per doel | Voldoet | Sessie `Strict`, flow `Lax` (cross-site callback), CSRF `Strict`; tussenpagina zodat de eerste navigatie first-party is (`BffAuthenticatie.kt:164-191`); Playwright in Chromium en Firefox ziet het Strict-cookie na de tussenpagina (run 47073160188) | In WebKit niet bewezen: de test is een verwachte mislukking over http ([#788](https://github.com/pinkroccade/nl-portal/issues/788)) |
| 3.3.3 (L2) `__Host-`-prefix | Voldoet | Zie 3.3.1 | - |
| 3.3.4 (L2) `HttpOnly` | Voldoet | Sessie- en flowcookie `HttpOnly`; het CSRF-cookie bewust niet (double submit, `BffSecurityConfigurer.kt:63-67,96`) | - |
| 3.4.1 (L1) HSTS minstens een jaar | Voldoet gedeeltelijk | Backend `max-age` 365 dagen (`backend/core/src/main/kotlin/nl/nlportal/core/security/OauthSecurityAutoConfiguration.kt:69-74`); nginx alleen bij `X-Forwarded-Proto: https` (`frontend/packages/app/conf/nginx.conf:1-4`) | Hangt af van de ingress die `https` meldt; niet in een echte uitrol gezien |
| 3.4.3 (L2) CSP met `object-src` en `base-uri` | Voldoet gedeeltelijk | `default-src 'self'`, script en style met nonce, `object-src 'none'`, `base-uri 'self'`, `frame-ancestors 'none'`, `connect-src 'self'` (`nginx.conf:23`); tussenpagina `default-src 'none'` (`BffAuthenticatie.kt:188`) | ASVS eist als minimum letterlijk `base-uri 'none'`; `'self'` is ruimer (zonder externe bron) en staat zo vast in `scripts/nginx-conf.test.mjs`: [#807](https://github.com/pinkroccade/nl-portal/issues/807). `form-action` ontbreekt bewust (uitlog-redirect, toelichting in `nginx.conf:20-22`) |
| 3.4.4 (L2) `nosniff` | Voldoet | `nginx.conf:16,81,88`; backend `contentTypeOptions` (`OauthSecurityAutoConfiguration.kt:75`) | - |
| 3.4.5 (L2) Referrer-Policy | Voldoet | `same-origin` (nginx en backend); `no-referrer` op de tussenpagina | - |
| 3.4.6 (L2) `frame-ancestors` | Voldoet | `nginx.conf:23` | De backend zet daarnaast `X-Frame-Options: DENY` (Spring-standaard, expliciet in `OauthSecurityAutoConfiguration.kt`); consistent met `frame-ancestors 'none'` |
| 3.5.1 (L1) CSRF op gevoelige functies | Voldoet | Double-submit-token plus Origin-regel (exact de origin van de host-tenant, of `Sec-Fetch-Site: same-origin`), alleen twee benoemde uitzonderingen (`BffSecurityConfigurer.kt:105-123`, `BffFilters.kt:111-158`, `BffUitzonderingen.kt`); `CsrfEnOriginTest` (vaste matrix, token van ander cookie, vreemde Origin, `text/plain`) | - |
| 3.5.3 (L1) geen gevoelige functies via `GET` | Voldoet | Uitloggen alleen `POST` (`BffSecurityConfigurer.kt:136`), GraphQL-mutaties alleen `POST` met JSON (`BffFilters.kt:149-151`); `CsrfEnOriginTest` "een mutatie via GET bestaat niet" | De login-start is een `GET` die alleen een redirect en een pre-auth-sleutel maakt; begrensd door de limiet (zie 2.4.1) |
| 3.7.2 (L2) automatische redirect alleen binnen een allowlist | Voldoet | `returnTo` alleen een relatief pad (`BffNamen.kt:59`, `InlogStartResolver.kt:92-95`, opnieuw bij de succes-handler `BffAuthenticatie.kt:172`); redirect- en post-logout-URI's exact per realm (`keycloak/realm-template/realm.json:54,70`; realmtest `scripts/lib/realm.test.mjs`); externe URL's naar de browser (`formulierUrl` van Open Product, `redirectUrl` van de betaling) alleen naar `https` en een host uit `modules.openproduct.formulierHosts` of `modules.payment-direct.redirectHosts` van de tenant (`RedirectHosts`, issue #991); een geweigerde `redirectUrl` laat bij Worldline een niet-gebruikte checkout achter, daarom noemt de ene logregel het `hostedCheckoutId` (geen persoonsgegeven) zodat die te herleiden is; de URL zelf staat nooit in fout of log | - |

### V4 API en webservices

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 4.1.3 (L2) headers van tussenstations niet door de gebruiker te vervalsen | Voldoet gedeeltelijk | Forwarded-headers alleen van `trustedProxies` (`TenantWebFilter.kt:65-103`, `TrustedProxies.kt`); Spring verwerkt ze zelf niet (`ForwardedHeadersGuard.kt`); nginx overschrijft ze (`nginx.conf:35-39`); e2e: meegestuurde `X-Forwarded-Host` verandert de tenant niet | `X-Forwarded-For` is getoetst in een echte ingresscontroller op kind (ingress-nginx en Istio met Gateway API; CI-job `ingress-limiet`, `IngressHerkomstTest`, [#811](https://github.com/pinkroccade/nl-portal/issues/811), zie [#795](https://github.com/pinkroccade/nl-portal/issues/795)); `X-Forwarded-Host` en `Forwarded` niet; via de frontend-nginx leest `real-ip.sh` de client uit `X-Forwarded-For` van vertrouwde proxy's (`scripts/nginx-conf.test.mjs`, [#812](https://github.com/pinkroccade/nl-portal/issues/812)) |
| 4.3.1 (L2) GraphQL-diepte of -kosten begrensd | Voldoet niet | Geen `MaxQueryDepthInstrumentation`, -complexiteit of allowlist in de code | Bestaand issue [#214](https://github.com/pinkroccade/nl-portal/issues/214) |
| 4.3.2 (L2) introspectie uit in productie | Voldoet | `spring.graphql.schema.introspection.enabled: false`, GraphiQL uit (`backend/app/src/main/resources/config/application.yml:42-48`); `ModuleGateEindpuntenIT` (introspectie geweigerd) | `/graphiql` staat in de permitAll-lijst (`OauthSecurityAutoConfiguration.kt:81`), maar is uitgeschakeld |

### V6 Authenticatie

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 6.3.3 (L2, L3-deel) hardwaregebonden, phishingbestendig | Niet van toepassing (vastgelegde afwijking) | ADR 0022 besluit 12; zie de paragraaf hierboven | Bewust niet toegepast; compenserende maatregelen beschreven |
| 6.8.x (L2) authenticatie via een IdP | Niet geverifieerd | Inlogmiddel en niveau komen uit IdP-mappers, niet uit de hint (`realm.json:89-116`, `Inlogbeslisser.kt:78-81`) | De V6-tekst is niet opnieuw tegen de bron gelezen; de nummers van 6.8 zijn daarom niet per eis gescoord |

### V7 Sessiebeheer

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 7.1.1 (L2) timeouts gedocumenteerd | Voldoet | ADR 0022 besluit 5 (15 minuten, 8 uur, DigiD T15) | - |
| 7.1.2 (L2) aantal gelijktijdige sessies gedocumenteerd | Niet geverifieerd | Geen limiet gevonden en geen vastgelegde keuze | Geen issue: eerst een besluit nodig; meegenomen als open vraag |
| 7.1.3 (L2) sessies in de federatie gedocumenteerd | Voldoet | ADR 0022 (SSO-tijden niet langer dan de portaaltijden, `prompt=login`, back-channel logout) | - |
| 7.2.1 (L1) sessie alleen in de backend verifiëren | Voldoet | `SessieSecurityContextRepository.load` (`Sessie.kt:178-183`) | - |
| 7.2.2 (L1) dynamische tokens | Voldoet | Referentietoken in Redis | - |
| 7.2.3 (L1) CSPRNG, minstens 128 bit | Voldoet | 256 bit uit `SecureRandom` (`Sessie.kt:53-57`, `BffRedisConfiguration.kt:50`); `RedisAdapterTest`, `RedisSessieIT` (43 tekens base64url) | - |
| 7.2.4 (L1) nieuw token bij (her)authenticatie | Voldoet | `changeSessionId` bij opslaan (`Sessie.kt:152-154`); `InloggenTest` "het sessie-ID wijzigt bij inloggen ..." en "opnieuw inloggen ... maakt het oude waardeloos" | - |
| 7.3.1 (L2) inactiviteitstimeout | Voldoet | `SessieBewakingFilter` met injecteerbare `Clock`, sessie-endpoint en achtergrondrequests (`X-NLP-Achtergrond`) tellen niet als activiteit (`BffFilters.kt`); TTL als vangnet (`Sessie.kt:164`); `SessieLevensduurTest` | - |
| 7.3.2 (L2) absolute levensduur | Voldoet | `BffFilters.kt:234`; `SessieLevensduurTest`, `SessieEnUitlogUnitTest` (15 minuten, 8 uur) | - |
| 7.4.1 (L1) beëindigde sessie onbruikbaar | Voldoet | Uitloggen maakt de sessie ongeldig (`BffAuthenticatie.kt:243-244`); back-channel logout verwijdert uit de gedeelde store en zet een tombstone (`BackchannelLogout.kt:194-235`, `BffFilters.kt:238-242`); `UitloggenTest`, `BackchannelLogoutTest`, `RedisSessieIT` (over twee instanties); e2e "uitloggen ... eindigt ook de Keycloak-sessie" en back-channel | Aflevering door Keycloak is best effort (ADR 0022) |
| 7.4.2 (L1) sessies weg bij uitgeschakeld account | Niet van toepassing | Er zijn geen accounts in NL Portal; een DigiD-account is buiten bereik | - |
| 7.4.4 (L2) zichtbaar uitloggen op elke pagina | Niet geverifieerd | Niet in de frontend getoetst | - |
| 7.4.5 (L2) beheerder kan sessies beëindigen | Niet geverifieerd | Geen beheerfunctie gevonden; via Keycloak (back-channel) of Redis kan het operationeel | Besluit nodig; geen issue aangemaakt |
| 7.6.1 (L2) levensduur tussen RP en IdP zoals gedocumenteerd | Voldoet | SSO Idle en Max gelijk aan de portaaltijden (`scripts/lib/realm.mjs:167-168`), `prompt=login` en `auth_time`-controle (`InlogStartResolver.kt:103`, `Inlogbeslisser.kt:95-96`) | - |
| 7.6.2 (L2) geen sessie zonder handeling van de gebruiker | Voldoet | Elke login is een expliciete start met `prompt=login` | - |

### V8 Autorisatie

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 8.2.1 (L1) toegang per functie | Voldoet | Alles behalve de benoemde publieke paden vereist een sessie (`OauthSecurityAutoConfiguration.kt:79-92`). `/graphql` is permitAll: daar weigert het oplossen van de `PortalAuthentication`-parameter een anonieme aanroep (`GraphQlSessieTest`), en de ArchUnit-regels `AuthenticatieParameterRegels` eisen die parameter op elke rootoperatie en REST-handler buiten `/api/public` ([#213](https://github.com/pinkroccade/nl-portal/issues/213)). De modulegate weigert elk veld en pad van een uitgeschakelde module (`ModuleGateEindpuntenIT`; e2e "route: een uitgeschakelde module is ... onbereikbaar") | Een genest veld zonder identiteit leunt op de controle van zijn rootveld; het mag daarom geen client-argument hebben (zelfde regels) |
| 8.2.2 (L1) toegang per gegeven (IDOR) | Niet geverifieerd | Buiten deze toets: de resolvers van de modules zijn niet per object nagelopen | Hoort bij de pentest (epic #618) |
| 8.3.1 (L1) autorisatie op een vertrouwde laag | Voldoet | Zie "Lezing van ASVS 8.3.1" | - |
| 8.4.1 (L2) cross-tenant-controles | Voldoet | Tenant per host, sessie en registratie (zie hierboven); koppelingen per tenant met host-binding; `TweeDemoTenantsAppTest`, `GraphQlSessieTest` (nul uitgaande aanroepen bij een vreemde sessie); e2e cross-tenant-scenario's | Het rapport bestaat alleen per PR: [#800](https://github.com/pinkroccade/nl-portal/issues/800) |
| 8.4.2 (L3) beheerinterface niet alleen op netwerklocatie | Voldoet gedeeltelijk | Beheerpoort op eigen poort die de runtime afdwingt (`ManagementExposureGuard`), HTTP Basic met aparte beheerrol, zonder configuratie altijd 401 (`ModuleStatusManagementPortTest`); optioneel een clientcertificaat als tweede laag (`nl-portal.beheer.mtls`, `BeheerClientCertificaatFilterTest`, `ManagementExposureGuardTest`) | Restrisico (niveau L2 met L3 als streef): zonder mTLS (standaard uit) steunt de poort op netwerkscheiding en één statische credential uit dezelfde pod. mTLS is niet end-to-end getest met echte certificaten. De applicatie eist een truststore in de bundel, maar ziet niet of die alleen de client-CA bevat (anders geldt de JVM-standaard of een te brede CA). Bij Istio-mTLS vóór de poort hoeft de app het niet dubbel te doen; de topologie volgt in [#1316](https://github.com/pinkroccade/nl-portal/issues/1316) |

### V9 Zelfstandige tokens (ID-token en logout-token)

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 9.1.1, 9.2.1 (L1) handtekening, `exp`, `nbf` | Voldoet | Spring valideert het ID-token met de JWKS van de realm, algoritme gepind op RS256 (`BffAuthenticatie.kt:83`; `IdTokenAlgoritmeTest`); logout-token met eigen JWKS-bron (`BackchannelLogout.kt:82-95`); `CallbackTest` | Geen eigen test met een foute handtekening (zie register, rij 9.1.1) |
| 9.2.2 (L2) tokentype | Voldoet gedeeltelijk | Geen Bearer-pad (`InloggenTest`), `at+jwt` in het realm (`realm.json:63`) | Logout-token: zie 10.5.5 |
| 9.2.3, 9.2.4 (L2) `iss` en `aud` | Voldoet | `Inlogbeslisser.kt:70-75`; logout-token `BackchannelLogout.kt:128,156-157`; `CallbackTest`, `BackchannelLogoutTest` | - |

### V10 OAuth en OIDC

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 10.1.1 (L2) tokens alleen bij de componenten die ze nodig hebben | Voldoet | Access- en refreshtoken worden weggegooid (`BffSecurityConfigurer.kt:43-61`); in de sessie alleen identiteit en ID-token (`Sessie.kt:63-72`); de frontend heeft geen OIDC-bibliotheek en geen token | Het ID-token gaat bij uitloggen als `id_token_hint` naar de browser (zonder BSN); zie [#803](https://github.com/pinkroccade/nl-portal/issues/803) voor `legal_subject_id` |
| 10.1.2 (L2) response gebonden aan sessie en transactie | Voldoet | `state`, PKCE en `nonce` van Spring; flow eenmalig (`GETDEL`) en gebonden aan de tenant (`PreAutorisatieRepository.kt:88-126`); `CallbackTest` (replay, andere state, flowcookie van tenant A op B) | - |
| 10.2.1 (L2) CSRF op de code-flow | Voldoet | PKCE S256 en `state` | - |
| 10.2.2 (L2) mix-up | Voldoet | `iss`-parameter precies één keer en exact (`BffFilters.kt:191-197`); `CallbackTest` | - |
| 10.2.3 (L3) alleen nodige scopes | Voldoet | `scope=openid` (`TenantClientRegistraties.kt:180`), `fullScopeAllowed: false` (`realm.json:53`) | - |
| 10.3.1 (L2) alleen access tokens voor deze service | Niet van toepassing | De backend ontvangt geen access tokens (register, rij 10.3.1; `AuthenticatiePadRulesTest`) | - |
| 10.3.3 (L2) gebruiker als `iss` + `sub` | Niet van toepassing | De eis gaat over een resource server die de gebruiker uit een access token haalt; de backend ontvangt geen access tokens (zie 10.3.1) | De ID-token-variant staat onder 10.5.2 |
| 10.3.4 (L2) sterkte en recentheid | Niet van toepassing | De eis gaat over een resource server die een access token toetst; de backend ontvangt geen access tokens (zie 10.3.1) | Het ID-token wordt wel getoetst: `acr` tegen het minimum, `auth_time` tegen het begin van de login (`Inlogbeslisser.kt:88-96`; `BffBouwstenenTest`). Wallet-niveau vast op laag tot [#529](https://github.com/pinkroccade/nl-portal/issues/529) |
| 10.3.5 (L3) sender-constrained tokens | Niet van toepassing | Geen access tokens bij backend of browser | ADR 0022 besluit 10 |
| 10.4.1 (L1) exacte redirect-URI's | Voldoet | `realm.json:54`; realmtest | Eis aan Keycloak; via het template getoetst |
| 10.4.2 (L1) code eenmalig | Niet geverifieerd | Gedrag van Keycloak; niet zelf getoetst | - |
| 10.4.3 (L1) code kort geldig | Voldoet | `accessCodeLifespan: 60` (`realm.json:24`) | - |
| 10.4.4 (L1) alleen nodige grants | Voldoet | Alleen authorization code; geen implicit, ROPC, client credentials of device (`realm.json:48-51,65-66`) | ROPC realmbreed weigeren: [#488](https://github.com/pinkroccade/nl-portal/issues/488) |
| 10.4.5, 10.4.8 (L1/L2) refresh tokens | Niet van toepassing | `use.refresh.tokens: false` (`realm.json:65`); de BFF bewaart er geen | - |
| 10.4.6 (L2) PKCE zonder `plain` | Voldoet | `pkce.code.challenge.method: S256` (`realm.json:62`); `InloggenTest` | - |
| 10.4.10 (L2) clientauthenticatie | Voldoet | `private_key_jwt` (`TenantClientRegistraties.kt:177`); `InloggenTest` | - |
| 10.4.11 (L2) alleen nodige scopes per client | Voldoet | `defaultClientScopes: basic`, `optionalClientScopes: []` (`realm.json:72-75`) | - |
| 10.4.12, 10.4.13, 10.4.15 (L3) response_mode, PAR | Niet geverifieerd | Geen PAR geconfigureerd | ADR 0022 vraagt L3 hier niet; geen issue |
| 10.4.14 (L3) alleen sender-constrained tokens | Niet van toepassing | ADR 0022 besluit 10; eis aan Keycloak | - |
| 10.4.16 (L3) sterke clientauthenticatie | Voldoet | `private_key_jwt` met PS256, RSA ≥ 3072 bit, eigen sleutel per tenant, dubbele `kid` of sleutel weigert het opstarten, `aud` is de issuer, `jti` 256 bit, `typ` `client-authentication+jwt` (`TenantClientRegistraties.kt:40-78`, `BffAuthenticatie.kt:72-101`; `BffBouwstenenTest`, `InloggenTest`) | Door ADR 0022 als L3 gevraagd |
| 10.5.1 (L2) `nonce` | Voldoet | Spring (`OidcAuthorizationCodeReactiveAuthenticationManager`) | Standaardgedrag, geen eigen test op een fout `nonce` gevonden |
| 10.5.2 (L2) gebruiker uit `sub` | Voldoet | `Gebruiker(issuer, subject, ...)` (`Inlogbeslisser.kt:98-102`); actor in events | De gegevenssleutel is (tenant, BSN), bewust (ADR 0022 besluit 11) |
| 10.5.3 (L2) issuer van de metadata | Voldoet | Geen discovery: de endpoints volgen uit de vaste issuer (`TenantClientRegistraties.kt:138-149`); issuer onder de broker-basis (`TenantClientRegistraties.kt:84-118`) | - |
| 10.5.4 (L2) `aud` is de client | Voldoet | `Inlogbeslisser.kt:71-75` | - |
| 10.5.5 (L2) logout-token getypeerd als `logout+jwt`, `events`, geen `nonce`, korte geldigheid | Voldoet gedeeltelijk | `events`, `nonce`, `jti`-replay, `sid`, `iss`, `aud` (`BackchannelLogout.kt:142-169`); echt token van Keycloak in `keycloak/integratietest/backchannel.test.mjs` | Verholpen in [#798](https://github.com/pinkroccade/nl-portal/issues/798): alleen `typ: logout+jwt`, maximale leeftijd 2 minuten |
| 10.6.1 (L2) alleen `code` | Voldoet | Implicit uit (`realm.json:49`) | - |
| 10.6.2 (L2) geforceerde logout bij de OP | Voldoet | RP-initiated logout met `id_token_hint` (`BffAuthenticatie.kt:262-285`); de uitlog-POST zelf is CSRF-beschermd | Eis aan Keycloak; het `id_token_hint` wordt meegestuurd |
| 10.7.x (L2) toestemming | Niet van toepassing | First-party client van de gemeente; geen delegatie aan derden | - |

### V11 Cryptografie

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| Sleutels niet gedeeld tussen tenants (11.1.1 volgens ADR 0021) | Voldoet | Eigen clientsleutel per tenant, dubbel weigert het opstarten (`TenantClientRegistraties.kt:50-64`) | Nummer bij de review gecontroleerd: 11.1.1 (L2) vraagt vooral een vastgelegd sleutelbeleid met levenscyclus (NIST SP 800-57); deze rij dekt alleen het deel "sleutels niet overdelen". Het sleutelbeleid zelf is niet getoetst |
| Versleuteling van het BSN in Redis (eis uit ADR 0022) | Voldoet (opgelost in #796; bij het schrijven van het rapport: voldoet niet) | AES-256-GCM met sessie-ID en OIN als AAD, sleutelring met versienummer (`SessieVersleuteling`, `SessieSecurityContextRepository`); `SessieVersleutelingTest`, `SessieEnUitlogUnitTest` | [#796](https://github.com/pinkroccade/nl-portal/issues/796) opgelost; sleutel per cel uit de secret store, procedure in de [hosting-handleiding](../hosting-en-configuratie/deployment-guide.md#sessiesleutel-van-de-cel) |
| HSM-backed secret store (13.3.1/13.3.3 L3 volgens ADR 0021) | Niet geverifieerd | Bestandsmount van de secret store | Open punt in ADR 0021; hosting moet het bevestigen |

### V12 Veilige communicatie

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| TLS naar IdP en koppelingen in productie en acceptatie | Voldoet | Issuer en interne basis-URL https buiten ontwikkeling (`backend/core/src/main/kotlin/nl/nlportal/core/tenancy/TenantFileLoader.kt:370-397`); koppelingen https in productie en acceptatie, in test en ontwikkeling mag http (`TenantRegels.kt:76-93`); realm `sslRequired: all` buiten ontwikkeling (`scripts/lib/realm.mjs:166`) | V12-nummers niet tegen de bron gecontroleerd |
| TLS naar Redis | Voldoet gedeeltelijk | Standaard aan (`application.yml:38-39`) | Maatregel in [#799](https://github.com/pinkroccade/nl-portal/issues/799): `RedisTlsGuard` laat de runtime niet starten zonder TLS naar Redis bij een tenant `productie` of `acceptatie`; status ongewijzigd |
| TLS tot de browser | Niet geverifieerd | Eis aan de ingress; de CI-stack is http ([#788](https://github.com/pinkroccade/nl-portal/issues/788)) | - |

### V13 Configuratie

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 13.4.5 (L2) geen monitoring-endpoints op de applicatiepoort | Voldoet | Actuator alleen op de managementpoort, alleen `health` en `modulestatus` (`application.yml:8-25`); `ManagementExposureGuard` | - |
| Overige 13.4.x | Zie register | Rijen 13.4.1 tot 13.4.6 in het [register](normatieve-bronnen.md) | Ongewijzigd door deze toets |

### V14 Gegevensbescherming

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 14.1.1, 14.1.2 (L2) gevoelige gegevens geïdentificeerd en beschermingsniveaus vastgelegd | Voldoet gedeeltelijk | ADR 0022 noemt BSN, ID-token en restrisico's | Geen classificatie per gegeven; de BSN in Keycloak had geen besluit: [#797](https://github.com/pinkroccade/nl-portal/issues/797), inmiddels verwerkt (zie [de bijwerking](#bijwerking-na-de-toetsing-797)) |
| 14.2.1 (L1) geen gevoelige gegevens in URL's | Voldoet | Geen BSN-claim (`acting_subject_id`, `legal_subject_id`) in het ID-token: de realm zet ze alleen in userinfo en `Inlogbeslisser` weigert ze in het ID-token; sessie-endpoint zonder BSN (`SessieController.kt:34-83`) | `legal_subject_id` stond in het ID-token: opgelost in [#803](https://github.com/pinkroccade/nl-portal/issues/803) |
| 14.2.4 (L2) maatregelen per niveau uitgevoerd | Voldoet voor de sessieopslag (opgelost in #796) | Zie V11, versleuteling | [#796](https://github.com/pinkroccade/nl-portal/issues/796) opgelost |
| 14.3.1 (L1) clientopslag wissen na de sessie | Voldoet gedeeltelijk | Geen tokens in de browser | Paden in `localStorage` blijven staan: [#802](https://github.com/pinkroccade/nl-portal/issues/802) |
| 14.3.2 (L2) anti-caching | Voldoet | `Cache-Control: no-store` op sessie-endpoint, tussenpagina, uitloggen en back-channel; Spring `cache` (`OauthSecurityAutoConfiguration.kt:63`) | - |
| 14.3.3 (L2) geen gevoelige gegevens in browseropslag | Voldoet | Alleen paden, taal en de REST-URI (`AppContext.tsx:71-85`, `frontend/packages/api/src/contexts/ApiContext.tsx:114`) | - |

### V16 Logging en foutafhandeling

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| 16.1.1 (L2) loginventaris | Voldoet gedeeltelijk | [Loginventaris](loginventaris.md) per component; logbeleid van de afnemer niet vastgesteld | [#1318](https://github.com/pinkroccade/nl-portal/issues/1318) |
| 16.2.1 (L2) genoeg metadata | Voldoet gedeeltelijk | Vaste velden type, OIN, actor, uitkomst, reden (`Beveiligingsgebeurtenis.kt:80-112`); OIN in MDC (`TenantWebFilter.kt:59`) | Correlatie-ID per event willekeurig: [#801](https://github.com/pinkroccade/nl-portal/issues/801) |
| 16.2.5 (L2) gevoelige gegevens in logs | Voldoet | Nooit BSN of tokeninhoud in events; `InloggenTest` (geen BSN of token in de log) | - |
| 16.3.1 (L2) elke authenticatiepoging loggen | Voldoet gedeeltelijk | Backend logt geslaagde en geweigerde logins (`BffAuthenticatie.kt:174-182,205-207`) | Keycloak-loginevents uit (`realm.json:32`): [#801](https://github.com/pinkroccade/nl-portal/issues/801) |
| 16.3.2 (L2) mislukte autorisatie loggen | Voldoet gedeeltelijk | Tenant-mismatch, CSRF, Origin en registratie-id worden gelogd | Een geweigerde modulegate of resolver is niet nagelopen |
| 16.3.3 (L2) omzeilpogingen loggen | Voldoet | Limiet, CSRF, Origin, `iss`, logout-token: elk een event met vaste reden | - |
| 16.4.1 (L2) log-injectie | Voldoet | `schoon()` vervangt alles buiten een veilige tekenset (`Beveiligingsgebeurtenis.kt:107-111`); `BffBouwstenenTest` | - |
| 16.4.2, 16.4.3 (L2) bescherming en afvoer van logs | Niet geverifieerd | Hosting | - |
| 16.5.1 (L2) generieke foutmeldingen | Voldoet | Login-fout naar `/?inloggen=mislukt`, logout-token 400 zonder uitleg, onbekende host kale 404 | - |
| 16.5.3 (L2) veilig falen | Voldoet | `TenantContext.current()` fail-closed, onbekende tenant 404, uitlog-URL-fout breekt het beëindigen niet (`BffAuthenticatie.kt:236-244`) | - |

### RFC 10017 (OAuth 2.0 for Browser-Based Applications)

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| §6.1.3.1 vertrouwelijke client met authorization code | Voldoet | Zie 10.4.10 en 10.4.16 | - |
| §6.1.3.2 cookies `Secure`, `HttpOnly`, `SameSite=Strict`, `Path=/`, geen `Domain`, `__Host-Http-` | Voldoet | Zie V3 | WebKit niet bewezen ([#788](https://github.com/pinkroccade/nl-portal/issues/788)) |
| §6.1.3.3 CSRF-verdediging | Voldoet | Zie 3.5.1; same-origin uitrol, double submit plus Origin-regel | - |
| §6.1.3.5 operationeel: resource servers houden in hun rate limiting rekening met de BFF (alle burgers komen van het IP van de BFF) | Niet geverifieerd | Het rate limiting van de koppelingen (en de cloud gateway ervoor) is niet nagelopen | De paragraaf gaat over uitgaand verkeer naar resource servers, niet over de limiet van de BFF zelf; die staat onder 2.4.1 ([#795](https://github.com/pinkroccade/nl-portal/issues/795)) |
| §6.1.3.6 uitgaande allowlist van de BFF | Voldoet | `KoppelingClient` met host-binding per koppeling (ADR 0021; spec #499) | Niet opnieuw in detail nagelopen voor deze toets |
| §6.1.2.2 refresh tokens | Niet van toepassing | Geen refresh tokens | - |
| §6.3.4.3 browser-based client afgeraden voor toepassingen met persoonsgegevens (zoals ADR 0022 citeert) | Voldoet | Geen tokens in de browser en geen OIDC-bibliotheek in de frontend (zie 10.1.1) | Bronverwijzing in ADR 0022 klopt: §6.3.4.3 is de "Summary" van de dreigingsanalyse van de browser-based client |

### NL GOV-profielen

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| OAuth 1.1.0 2.1.1, 2.3.3: `private_key_jwt`, geen `client_secret` | Voldoet | Zie 10.4.16; register | - |
| OAuth 1.1.0: PKCE S256 | Voldoet | `realm.json:62`; `InloggenTest` | Paragraafnummer niet tegen de bron gecontroleerd |
| OpenID.NLGov 1.0.1 §7.2.1: RS256 ondersteund, PS256 aanbevolen | Voldoet | Clientassertion PS256, ID-token RS256 (ADR 0022 besluit 9; `IdTokenAlgoritmeTest`) | Niet zelf gelezen |

### DigiD-eisen (zoals ADR 0022 ze noemt)

| Eis | Status | Bewijs | Afwijking of bevinding |
|---|---|---|---|
| T15: lokale sessie maximaal 15 minuten inactief | Voldoet | Zie 7.3.1 | Brontekst niet zelf gelezen |
| T14: uitloggen beëindigt de lopende sessie | Voldoet | Zie 7.4.1; e2e uitloggen bij Keycloak | Brontekst niet zelf gelezen |
| Inlogpoging met te laag niveau afbreken | Voldoet | Keycloak vraagt het minimum (`digid.json:24-25`) en de backend weigert (`Inlogbeslisser.kt:88-91`); `CallbackTest`, `BffBouwstenenTest` | Getoetst tegen de DigiD-simulator, niet tegen echt DigiD |
| BSN alleen met `NameQualifier` legacy-BSN (SAML) | Niet geverifieerd | Fail-closed mapper (`keycloak/provider/src/main/java/nl/nlportal/keycloak/SamlAttributeToSessionNoteMapper.java`; `SamlAttributeToSessionNoteMapperTest`); realmtest | Niet tegen echt DigiD-preproductieverkeer: [#550](https://github.com/pinkroccade/nl-portal/issues/550) |
| BSN-kwalificatie via een OIDC-broker (Signicat) | Niet geverifieerd | Fail-closed toets in `OidcClaimToSessionNoteMapper.java`; `OidcClaimToSessionNoteMapperTest` | Geen realm-fragment voor Signicat en geen echte tenant getest: [#550](https://github.com/pinkroccade/nl-portal/issues/550) |
| Wallet: niveau en BSN-claim | Niet geverifieerd | Vast niveau laag (`Inlogbeslisser.kt:45-46,151-156`) | [#529](https://github.com/pinkroccade/nl-portal/issues/529) (extern) |

## Wat niet geverifieerd kon worden

- **Uitrol in een echt cluster:** gedrag van de ingresscontroller (forwarded-headers, `X-Forwarded-For`), TLS tot de
  browser, HSTS, NetworkPolicy's. De chart is gelint en op kind geïnstalleerd, maar niet met een ingress en echte
  clients getoetst.
- **WebKit:** de login met het Strict-cookie is in Chromium en Firefox bewezen, in WebKit een verwachte mislukking
  over http ([#788](https://github.com/pinkroccade/nl-portal/issues/788)).
- **Menu per tenant:** het scenario staat als `fixme` in de e2e-suite ([#666](https://github.com/pinkroccade/nl-portal/issues/666));
  de route is wel onbereikbaar. Nadien opgelost: sinds [#921](https://github.com/pinkroccade/nl-portal/pull/921) verbergt de frontend
  het item en toetst de suite dat in de DOM ([#948](https://github.com/pinkroccade/nl-portal/issues/948)).
- **Cross-tenant-rapport op `main`:** gezien als artefact `e2e-cross-tenant-rapport` op de PR-run van #787
  (run 47073160188: 18 geslaagd, waarvan 2 verwachte WebKit-mislukkingen, 1 overgeslagen). Niet per release, zie
  [#800](https://github.com/pinkroccade/nl-portal/issues/800).
- **Ondertekening en SLSA-provenance van het Keycloak-image:** geconfigureerd (`build-once.yml`, job `image-kc` via
  `_build-app-image.yml` met `cosign sign` en provenance-controle), maar op `main` niet geslaagd gezien: de laatste
  runs van `build-once.yml` op `main` faalden in `stage-be`, en daarna slaat de keten `image-kc` over.
- **Redis-geheugen:** geen alarm ([#785](https://github.com/pinkroccade/nl-portal/issues/785)); met `noeviction` geeft een
  volle Redis fouten bij elke login.
- **Echte DigiD, Signicat en wallet:** zie [#550](https://github.com/pinkroccade/nl-portal/issues/550) en
  [#529](https://github.com/pinkroccade/nl-portal/issues/529).
- **Autorisatie per object in de modules (IDOR, ASVS 8.2.2):** buiten deze toets; hoort bij de pentest (#618).
- **Afhankelijkheden:** de open grype-meldingen voor `spring-session` (CVE-2016-5007, CVE-2016-9878; #684 tot en met #687)
  zijn niet beoordeeld. Gezien het jaartal is een vals-positieve match op versie waarschijnlijk, maar dat is niet
  vastgesteld.
- **Keycloak-gedrag:** eenmalige code (10.4.2), wat Keycloak 26.8 van een DigiD-login in de database bewaart
  ([#797](https://github.com/pinkroccade/nl-portal/issues/797)).

## Bijwerking na de toetsing: #797

De bevinding [#797](https://github.com/pinkroccade/nl-portal/issues/797) is na de toetsing verwerkt (epic [#810](https://github.com/pinkroccade/nl-portal/issues/810)).
De status per eis en de tellingen hierboven zijn bewust niet gewijzigd: ze beschrijven de stand van de toetsing op `d1b4bac26`. De rijen 14.1.1 en 14.1.2 blijven
"Voldoet gedeeltelijk" zolang er geen classificatie per gegeven is.

- **Wat is gedaan:** een workflow `bsn-opruimen` per realm verwijdert het burgeraccount (en daarmee het BSN in `federated_identity`) na een bewaartermijn,
  standaard 24 uur (effectief tot ongeveer 36 uur); aangetoond op Keycloak 26.8.2 en bewaakt door een integratietest. De sessierij met het BSN verdwijnt bij uitloggen of verlopen.
- **Wat open blijft:** back-ups en replica's van de Keycloak-database; of de NameID van echt DigiD het BSN is ([#550](https://github.com/pinkroccade/nl-portal/issues/550));
  de eigenaar van het restrisico, die de gemeente aanwijst.
- **Uitrol:** de workflow komt niet mee met de realm-import; de beheerder draait `mise run keycloak:workflows` (zie [Keycloak configuratie](../hosting-en-configuratie/keycloak.md#bsn-in-de-keycloak-database)).
- Invoer voor het verwerkingsregister en de DPIA: [BSN in Keycloak](verwerkingsregister/bsn-in-keycloak.md); onderbouwing van de termijn:
  [Bewaartermijn van burgeraccounts](verwerkingsregister/bsn-bewaartermijn-onderbouwing.md).

## Wat dit rapport wijzigt

- Het [register van normatieve bronnen](normatieve-bronnen.md) heeft nieuwe matrixrijen voor de eisen hierboven met een
  eigen guardrail of een open bevinding.
- De restrisico's die de bestaande documentatie aan "T26" toeschreef, hadden een issue: versleuteling van de sessie
  ([#796](https://github.com/pinkroccade/nl-portal/issues/796), inmiddels opgelost) en het BSN in Keycloak
  ([#797](https://github.com/pinkroccade/nl-portal/issues/797)).
