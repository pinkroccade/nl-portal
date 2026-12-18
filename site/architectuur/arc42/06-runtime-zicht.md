# 6. Runtime-zicht

Vier representatieve scenario's. Elk laat zien waarom de backend de enige ZGW-cliënt is (hoofdstuk
4.2) en wat dat betekent voor foutafhandeling.

## 6.1 Burger logt in en bekijkt een zaakdossier

De backend is de enige OIDC-client; de browser krijgt nooit een token (8.1, [ADR 0022](../../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md)).

```
Burger → Frontend: opent NL Portal (de host bepaalt de tenant)
Frontend → Backend: GET /api/public/sessie
Backend → Frontend: { ingelogd: false, loginPad, inlogmiddelen } (zonder token of BSN)
Burger → Frontend: kiest een inlogmiddel op de inlogpagina
Frontend → Backend: navigatie naar /oauth2/authorization/<OIN>?inlogmiddel=digid&returnTo=<pad>
Backend → Keycloak: beëindigt de Keycloak-sessie van een eerdere login (end_session met id_token_hint, alleen als er een portaalsessie is; bij een storing geen login, 503)
Backend → Redis: legt de lopende login vast (state, nonce, PKCE; eenmalig, korte TTL); zet het flowcookie
Backend → Burger: redirect naar Keycloak (realm van de tenant, prompt=login)
Burger → Keycloak → DigiD: authenticeert
Keycloak → Burger: redirect naar /login/oauth2/code/<OIN> op het domein van de tenant
Backend → Keycloak: wisselt de code in; clientassertie met private_key_jwt (PS256)
Backend → Keycloak: haalt de userinfo op (daar staat het BSN, niet in het ID-token)
Backend: Inlogbeslisser toetst issuer, inlogmiddel, niveau, BSN en vertegenwoordiging
Backend → Redis: nieuwe sessie (nieuw sessie-ID, tenant als attribuut, identiteit, ID-token voor uitloggen)
Backend → Burger: tussenpagina (meta refresh) en sessiecookie __Host-Http-NLP (SameSite=Strict)
Burger → Backend: GraphQL-query (zaken), met sessiecookie en X-XSRF-TOKEN
Backend: SessieBewakingFilter (tenant van de sessie = tenant van de host), ModuleGate, identiteit uit de sessie
Backend → Open Zaak: haalt zaken op (ZGW zaken-API), gefilterd op het BSN van de vertegenwoordigde
Backend → Frontend: zaaksamenvattingen (GraphQL-response)
```

Noot: Keycloak federeert DigiD; NL Portal zelf kent geen eigen identiteiten (zie hoofdstuk 2 en 3). Een weigering door de
`Inlogbeslisser` of de callback eindigt op `?inloggen=mislukt` zonder reden voor de burger; de reden staat als securityevent
in de log (zonder BSN). eHerkenning en machtigen zijn niet gebouwd (8.1).

## 6.2 Klant dient een document in bij een verzoek

Gebaseerd op [`site/architectuur/patronen/verzoek.md`](../patronen/verzoek.md):

```
Klant → Formulierencomponent (buiten NL Portal): vult verzoek in, voegt document toe
Formulierencomponent → Documenten API (Open Zaak): legt het document vast (zaakinformatieobject)
Formulierencomponent → Open Object: dient het verzoek in, met verwijzing naar het document
Open Object → Open Notificaties: publiceert notificatie
Open Notificaties → Backend (NL Portal): webhook, "er is iets gewijzigd"
Backend → Open Object / Open Zaak: haalt de actuele status op (niet de notificatie-payload zelf vertrouwen)
```

Het indienen zelf verloopt dus **niet** via NL Portal (dat doet het formulierencomponent) — NL
Portal toont wel het resultaat ervan. Dit is een scope-grens die makkelijk te vergeten is bij nieuwe
functionaliteit: "een document uploaden" voelt als een NL Portal-feature, maar hoort architecturaal
bij het formulierencomponent of de documentupload-flow die NL Portal richting Open Zaak/ClamAV
aanbiedt voor zijn éígen upload-schermen (bijv. reactie op een externe taak), niet voor het
oorspronkelijke verzoek.

## 6.3 Document-upload met virusscan (externe taak)

Gebaseerd op [`site/architectuur/patronen/externe-taak.md`](../patronen/externe-taak.md):

```
Ketenpartner-systeem → Open Object / Taak-API: maakt een externe taak aan (bijv. "lever document aan")
Backend → Open Object: haalt openstaande taken op voor de klant
Klant → Frontend: uploadt het gevraagde document
Frontend → Backend: upload (GraphQL mutation / REST, afhankelijk van implementatie)
Backend → ClamAV: scant het document (ICAP)
Backend → Documenten API (Open Zaak): legt het document vast zodra schoon
Backend → Open Object: markeert de taak als afgerond
```

De taakmodule is de enige die documenten uploadt, en dus de enige waarvoor ClamAV verplicht is (#866). Heeft een
tenant met `modules.taak` het omgevingstype `productie` of `acceptatie` en staat de flag `permission.taak.enabled` voor die
tenant aan, dan weigert de runtime te starten zonder virusscan-configuratie. Het uploadendpoint faalt dicht: zonder scanner, of met een onbereikbare scanner, volgt een 503 met
de code `VIRUSSCAN_NIET_BESCHIKBAAR` en gaat er niets naar de Documenten API. Lokaal en in test (`ontwikkeling`, `test`)
blijft uploaden zonder scanner mogelijk. Andere modules hangen niet van ClamAV af. Vindt de scan een virus, dan volgt een 400 met de code `VIRUS_GEVONDEN` zonder de virusnaam.

Een virusscan-afwijzing moet een expliciete, voor de klant begrijpelijke fout opleveren (zie
hoofdstuk 8, "generieke foutpagina") in plaats van een generieke 500 — dit is een concreet
testscenario voor hoofdstuk 10.

## 6.4 Sessie eindigt: uitloggen, time-out en back-channel logout

```
Burger → Backend: POST /logout (formulier met _csrf)
Backend → Redis: maakt de sessie ongeldig
Backend → Burger: redirect naar het end_session_endpoint van Keycloak (id_token_hint, post_logout_redirect_uri)

Keycloak → Backend: POST <origin van de tenant>/api/public/backchannel-logout (logout-token, bij een beëindigde Keycloak-sessie)
Backend: valideert het logout-token (handtekening, iss, aud, iat, exp, events, geen nonce, jti, sid)
Backend → Redis: zet een tombstone per sid, verwijdert de sessies uit het sessieregister, legt daarna het jti vast
```

Los daarvan verloopt de sessie na 15 minuten inactiviteit of 8 uur absoluut (per tenant strenger in te stellen); de
frontend toont daarvoor een waarschuwing, de backend handhaaft. Back-channel logout is best effort: Keycloak herhaalt
niet, dus een gemiste logout laat de portaalsessie staan tot die time-outs. In de lokale compose bereikt Keycloak het
tenantadres via een netwerkalias van de frontend; de e2e-suite bewijst het, zie
[e2e-tenants](../../development/workflows/e2e-tenants.md). Zie 8.1 voor de details.
