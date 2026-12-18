# Keycloak: alleen ID-token-claims, uitloggen zonder ID-token in de browser, en één claimcontract voor alle inlogmiddelen

Geraadpleegd op: 2026-12-17. Onderzoek naar de vraag of de BFF voor alle inlogmiddelen kan werken op OIDC-claims uit het ID-token (de userinfo-aanroep vervalt), onder de voorwaarde dat het ID-token de browser niet meer in gaat. Ontwerpbasis: [ADR 0022](../adr/0022-backend-for-frontend-als-authenticatiepatroon.md) (sectie "BSN alleen via userinfo").

Lezen: **Feit** = met bron; **Interpretatie** = onze conclusie, niet door een bron gedekt; **Niet vastgesteld** = niet uit een primaire bron te halen. Onbekend is niet nul. Er is niets in de code, de realm-template of de ADR gewijzigd.

## Samenvatting

- **Vraag 1.** Keycloak 26.8.2 (onze versie) kent RP-initiated logout met alleen `client_id`, maar toont dan de bevestigingspagina zodra de browser een Keycloak-SSO-cookie heeft (en dat is bij uitloggen altijd zo). Zonder bevestiging gaat het alleen met `id_token_hint`. Server-naar-server uitloggen kan op twee manieren: `POST …/logout` met `refresh_token` plus clientauthenticatie (de BFF bewaart nu geen refresh-token en de client geeft er geen uit), of de admin-API (`DELETE /admin/realms/{realm}/sessions/{id}`, vraagt een admin-serviceaccount per realm). Beide beëindigen de Keycloak-sessie en roepen de upstream-IdP-logout aan, maar die doet voor SAML alleen iets als `singleLogoutServiceUrl` is ingesteld en de koppeling "backchannel logout" aan heeft; ons `digid.json` stelt geen `singleLogoutServiceUrl` in, dus nu gebeurt upstream in geen enkel pad iets.
- **Vraag 2.** Ja: per mapper zijn "Add to ID token", "Add to access token" en "Add to userinfo" apart instelbaar; ons realm-template gebruikt dat al. Met server-naar-server uitloggen blijft het ID-token in de versleutelde Redis-sessie; in de browser komen alleen het sessiecookie, de login-redirects (`code`, `state`) en de Keycloak-eigen cookies.
- **Vraag 3.** Elk inlogmiddel levert andere bronattributen met een eigen niveau-schema (DigiD SAML: vier SAML-URN's; Stelsel Toegang SAML en Yivi: eIDAS-URI's; Signicat: `low/substantial/high`). Naar één contract mappen kan grotendeels met wat ons eigen image al doet; de waardevertaling van `acr` (en het strippen van de `s00000000:`-prefix) kan niet met standaardmappers en vraagt een kleine uitbreiding van de eigen provider.
- **Vraag 4.** Weg uit de BFF kunnen: de userinfo-aanroep, de BSN-weigerregel, het prefix-strippen en (met een vertaalmapper) de `NIVEAUS`-tabel. Blijven: issuer-, client-, `auth_time`-, minimumniveau-, elfproef- en tenant-controles, en een korte "verplichte claims per middel"-tabel. Voorgestelde volgorde onder "Vraag 4".

## 1. Uitloggen zonder ID-token in de browser

### 1.1 Wat er nu gebeurt

`UitlogHandler` (`BffAuthenticatie.kt`, `bouwUrl`) redirect de browser naar `end_session_endpoint` met `id_token_hint`, `client_id` en `post_logout_redirect_uri`. Daardoor gaat het ID-token via de adresbalk, de browsergeschiedenis en mogelijk proxy- en toegangslogs. Dat is de reden dat het BSN nu alleen in userinfo staat (ADR 0022). Het ID-token zit in `OpgeslagenIdentiteit` en daarmee in de versleutelde sessie (`Sessie.kt`); de BFF bewaart geen access- of refresh-token (`BffSecurityConfigurer.kt`, regel 42) en de client `nl-portal-backend` heeft `use.refresh.tokens: false` (`keycloak/realm-template/realm.json`).

### 1.2 Wat de specificatie en Keycloak zeggen

| Punt | Bevinding | Bron |
|---|---|---|
| `id_token_hint` in de standaard | RECOMMENDED. De OP MOET de gebruiker om bevestiging vragen als er geen `id_token_hint` is. `client_id` is optioneel; bij beide moet de OP de overeenkomst controleren. `post_logout_redirect_uri` moet vooraf geregistreerd en exact gelijk zijn. | [OIDC RP-Initiated Logout 1.0, §2 en §3](https://openid.net/specs/openid-connect-rpinitiated-1_0.html) |
| Keycloak-documentatie | `post_logout_redirect_uri` vereist `client_id` of `id_token_hint`; de gebruiker kan om bevestiging worden gevraagd "in case the id_token_hint parameter was not used"; de URI moet in "Valid Post Logout Redirect URIs" staan. | [Keycloak Server Administration Guide, "RP-Initiated Logout"](https://www.keycloak.org/docs/latest/server_admin/index.html) |
| Keycloak 26.8.2 broncode, alleen `client_id` | `confirmationNeeded` start `true`; alleen een `id_token_hint` voor dezelfde client zet hem op `false`. Met alleen `client_id` blijft hij `true`. Uitzondering: er is geen browsersessie (geen SSO-cookie) én er is een geldige `post_logout_redirect_uri`; dan wordt de bevestiging overgeslagen. Een onbekende `client_id` dwingt de bevestiging af. | [`LogoutEndpoint.java` @ 26.8.2](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/endpoints/LogoutEndpoint.java), methode `logout(...)` (de blokken rond `confirmationNeeded`, `forcedConfirmation` en `authenticateIdentityCookie`) |
| Bevestiging bij `id_token_hint` | Wordt toch afgedwongen als de sessie in de token afwijkt van de sessie in het cookie (`forcedConfirmation`). | idem |
| Bevestigingsinstelling per client | De clientinstelling "Logout confirmation" (standaard uit) betreft de pagina "You are logged out" ná de logout, een ander scherm dan de vraag vóór de logout. | [Server Administration Guide, "Logout confirmation"](https://www.keycloak.org/docs/latest/server_admin/index.html); standaardwaarde in [`OIDCAdvancedConfigWrapper.java` @ 26.8.2](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/OIDCAdvancedConfigWrapper.java) (`isLogoutConfirmationEnabled`, standaard `false`) |
| Direct aanroepen | "The endpoint can also be invoked directly by the application"; dan moeten het refresh-token en de clientcredentials mee. Keycloak raadt het niet aan. | [Keycloak Securing Apps, OIDC, "Logout endpoint"](https://www.keycloak.org/securing-apps/oidc-layers) |

**Feit (broncode).** `POST …/protocol/openid-connect/logout` met `refresh_token` gaat naar `logoutToken()`: `authorizeClient()` (clientauthenticatie, dus ook `private_key_jwt`), `verifyRefreshToken(..., false)`, daarna `logout(userSession, offline)` en antwoord 204. Een POST zonder `refresh_token` valt terug op de browserlogica van de GET. Bron: `LogoutEndpoint.java` @ 26.8.2, `logout()` (POST), `logoutToken()` en `logout(UserSessionModel, boolean)`.

**Interpretatie.** Bij `client_id` zonder `id_token_hint` ziet de burger vrijwel altijd de bevestigingspagina, omdat de browser vlak na de BFF-uitlog nog het Keycloak-SSO-cookie heeft. Niet in onze integratietest bevestigd; `keycloak/integratietest/bff-login.test.mjs` toetst nu alleen het pad mét `id_token_hint`.

### 1.3 Wat een server-naar-server logout met de upstream-IdP doet

**Feit (broncode).** Zowel `logout(userSession, offline)` van het POST-pad als de admin-API roepen `AuthenticationManager.backchannelLogout(..., logoutBroker = true)` aan. In `backchannelLogoutAll` leest Keycloak `userSession.getNote(Details.IDENTITY_PROVIDER)` en roept `identityProvider.backchannelLogout(...)` aan. Dat gebeurt ook voor de clients met een back-channel-logout-URL, dus ook voor onze eigen BFF. Bronnen: [`AuthenticationManager.java` @ 26.8.2](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/managers/AuthenticationManager.java) (`backchannelLogoutAll`), [`UserResource.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/resources/admin/UserResource.java) (`logout()`, `POST /users/{id}/logout`, sessies van de gebruiker) en [`RealmAdminResource.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/resources/admin/RealmAdminResource.java) (`deleteSession`, `DELETE /sessions/{session}`).

**Feit (broncode, SAML-koppeling).** `SAMLIdentityProvider.backchannelLogout` doet niets als `singleLogoutServiceUrl` leeg is of "backchannel supported" uit staat; anders post Keycloak zelf (server-naar-server) een `LogoutRequest`. In het browserpad (`keycloakInitiatedBrowserLogout`) stuurt Keycloak, bij "backchannel" uit, de browser met een redirect- of POST-binding naar de IdP. Bron: [`SAMLIdentityProvider.java` @ 26.8.2](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/saml/SAMLIdentityProvider.java), regels rond 308 tot 355. De beheerdershandleiding zegt algemeen dat Keycloak bij uitloggen de gebruiker ook bij de externe IdP uitlogt ([Server Administration Guide, "Identity broker logout"](https://www.keycloak.org/docs/latest/server_admin/index.html)).

**Feit (DigiD).** De Koppelvlakspecificatie DigiD SAML Authenticatie (versie 3.3, 2016-08-31; de ADR citeert 3.7, die niet gelezen is) onderscheidt aansluitingen met en zonder Eenmalig Inloggen (EI). Zonder EI-aansluiting ondersteunt DigiD "alleen de authenticatiefunctie"; federatief uitloggen is voor EI-aansluitingen (§4.2). Het door de dienstaanbieder gestarte `LogoutRequest` gaat via de browser (HTTP Redirect of POST); alleen het DigiD naar dienstaanbieder-bericht is SOAP (§4.2.1). Bron: [Koppelvlakspecificatie SAML DigiD v3.3](https://logius.nl/sites/default/files/public/bestanden/diensten/DigiD/Koppelvlakspecificatie-SAML-DigiD.pdf), §3 en §4.2.

**Interpretatie.** Een server-naar-server logout kan dus de DigiD-EI-sessie niet beëindigen (DigiD kent voor SP-initiated logout geen server-binding), en bij een aansluiting zonder EI is er bij DigiD niets om te beëindigen. Dat NL Portal zonder EI is aangesloten en dat Keycloak `ForceAuthn` doorzet bij `prompt=login`: **niet vastgesteld**. De huidige realm-template stelt voor DigiD geen `singleLogoutServiceUrl` in (`keycloak/realm-template/inlogmiddel/digid.json`), dus ook het browserpad stuurt nu geen `LogoutRequest` naar DigiD.

**Niet vastgesteld.** Of Keycloak bij een OIDC-broker (Signicat, Ver.iD, Yivi) iets naar de upstream stuurt: dat vraagt een `logoutUrl` in de koppeling en is niet nagelopen. Idem of Signicat en Ver.iD een `end_session_endpoint` aanbieden.

### 1.4 Opties met voor- en nadelen

| Optie | Werking | Voordelen | Nadelen |
|---|---|---|---|
| A. Huidig: browser met `id_token_hint` | Redirect naar `end_session_endpoint`, geen bevestiging | Geen extra code; Keycloak kan upstream-SLO via de browser doen (alleen als ingesteld) | ID-token (met BSN) in URL, history en logs; blokkeert BSN in ID-token |
| B. Browser met alleen `client_id` + `post_logout_redirect_uri` | Zelfde redirect zonder hint | Geen token in de URL; geen extra Keycloak-rechten | Bevestigingspagina bij elke logout (1.2); slechtere UX; burger kan "annuleren" kiezen en blijft dan in Keycloak ingelogd terwijl de portaalsessie al weg is |
| C. Server-naar-server `POST /logout` met `refresh_token` | BFF roept Keycloak aan met `private_key_jwt` en het refresh-token, antwoord 204, browser gaat daarna naar eigen origin | Geen token via de browser; beëindigt de Keycloak-sessie en trekt back-channel-logout naar andere clients (zoals Open Formulieren) | Vraagt een refresh-token: de client moet het uitgeven (`use.refresh.tokens` aan) en de BFF moet het versleuteld in Redis bewaren. Dat is een extra geheim in de sessie en wijkt af van de huidige regel "geen refreshtoken" (ADR 0022, `Sessie.kt`). Dat `use.refresh.tokens=false` het refresh-token uit de codeuitwisseling weglaat is niet in de Keycloak-bron nagelopen (attribuut bestaat, standaard `true`) |
| D. Server-naar-server via admin-API | `DELETE /admin/realms/{realm}/sessions/{sid}` met `sid` uit het ID-token | Geen refresh-token nodig; precies één sessie; `sid` staat al in de sessie | Vraagt een serviceaccount met `manage-users` in `realm-management` per realm: veel meer macht dan een login-client nodig heeft, en de BFF draagt dan admin-credentials. `POST /users/{id}/logout` is breder: beëindigt alle sessies van de gebruiker en zet `notBefore` |
| E. Niet uitloggen bij Keycloak | Alleen portaalsessie weg | Eenvoudig | Keycloak-SSO-sessie (met BSN-notitie) blijft tot de SSO-timeouts; DigiD-eis uit ADR 0022 besluit 6 niet gehaald |

**Interpretatie.** Optie C past het best bij de bestaande architectuur (de BFF is al vertrouwelijke client met `private_key_jwt`), tegen de prijs van een refresh-token in de sessie. Optie D past als je geen refresh-token wilt, tegen de prijs van een admin-serviceaccount per realm. Wie dat te zwaar vindt, kiest B en accepteert de bevestigingspagina. Dit is een ontwerpkeuze voor de eigenaar; deze notitie kiest niet.

### 1.5 Gevolgen voor SSO-hergebruik

- Na C of D is de Keycloak-sessie weg. De volgende login gaat opnieuw langs de upstream-IdP. De BFF start elke login al met `prompt=login` (ADR 0022, Back-channel logout), dus stille hergebruik was er al niet.
- Het browsercookie `KEYCLOAK_IDENTITY` blijft staan maar verwijst naar een verdwenen sessie. Dat Keycloak dat als "geen sessie" behandelt, volgt uit `authenticateIdentityCookie`; niet apart getest.
- Keycloak stuurt bij C en D een back-channel-logout naar de BFF zelf (`backchannelLogoutAll`). De BFF heeft dan de eigen sessie al ongeldig gemaakt; het register `nlp:sid:<OIN>:<sid>` en de tombstone moeten die dubbele logout zonder fout of securityevent verwerken. **Open punt: testen.**
- Het realm bevat ook de client `open-formulieren` (`keycloak/realm-template/applicatie/open-formulieren.json`); uitloggen via C of D beëindigt daar ook de SSO, zoals nu via A.

## 2. Claims alleen in het ID-token

### 2.1 Kan Keycloak dat per mapper?

**Feit.** Ja. De beheerdershandleiding noemt per mapper "Add to ID token", "Add to access token", "Add to lightweight access token", "Add to userinfo" en "Add to introspection" en schrijft dat de meeste OIDC-mappers de plaats van de claim sturen ([Server Administration Guide, protocol mappers](https://www.keycloak.org/docs/latest/server_admin/index.html)). Ons realm-template gebruikt dat al: `acr` en `inlogmiddel` met `id.token.claim=true`, de BSN-claims met `userinfo.token.claim=true` en de rest `false` (`keycloak/realm-template/realm.json`, mappers `acr`, `inlogmiddel`, `acting-subject-id`, `legal-subject-id`). De wijziging is dus `id.token.claim` aan en `userinfo.token.claim` uit voor die twee mappers; `access.token.claim` blijft uit.

### 2.2 Risico's van BSN in het ID-token zonder browserpad

| Risico | Beoordeling |
|---|---|
| Opslag | Het ID-token staat al in de AES-GCM-versleutelde sessie (`OpgeslagenIdentiteit.idToken`, ADR 0022, #796). Het BSN staat daar al apart in. Geen nieuw restrisico, wel een tweede kopie. **Interpretatie:** bewaar na de callback alleen `sid` (en bij optie C het refresh-token) en gooi het ID-token weg; dan blijft er één kopie. |
| Logging | De BFF-klassen maskeren het token (`SessieDetails.toString`). Nieuw: foutmeldingen van Spring bij tokenvalidatie en debuglogging van de tokenrespons mogen het token niet bevatten. **Niet vastgesteld** voor Spring Security 7.1 en voor Keycloak-eventlogging; nalopen vóór livegang. |
| Refresh | Geen refresh-token in de huidige opzet; bij optie C wel, met als gevolg dat een refreshantwoord een nieuw ID-token met BSN kan bevatten. De BFF mag dat niet lezen of bewaren. |
| Front-channel logout | Staat uit (`frontchannelLogout: false` in `realm.json`). Bij aan zou Keycloak een iframe met `sid` in de browser laden; dat bevat geen ID-token. |
| Tokengrootte | Een BSN voegt enkele tientallen bytes toe. Geen reden tot zorg. |
| Andere clients | Een mapper op de client `nl-portal-backend` geldt alleen voor die client. Open Formulieren krijgt het BSN niet, tenzij zijn eigen mapper het toevoegt (`applicatie/open-formulieren.json`; niet nagelopen of die het BSN levert). |
| Vertrouwensgrens | Het ID-token komt rechtstreeks uit de code-uitwisseling (BFF naar Keycloak, `private_key_jwt`) en wordt gevalideerd (handtekening, `iss`, `aud`, `nonce`). Een ID-token met een BSN is daarmee even betrouwbaar als de userinfo-respons; de huidige weigerregel (`Reden.BSN_IN_ID_TOKEN`) beschermt alleen tegen realm-drift. |

### 2.3 Wat er na de wijziging nog in de browser komt

- Het sessiecookie `__Host-Http-NLP` (`Strict`) en het flowcookie `__Host-nlp-flow` (`Lax`, alleen een verwijzing); geen token.
- De login-redirect naar Keycloak met `client_id`, `redirect_uri`, `state`, `nonce` en PKCE-challenge; geen BSN.
- De callback-URL met `code` en `state` (eenmalig, nutteloos zonder clientauthenticatie). De bestaande tussenpagina met `meta refresh` beperkt de referrer; of een `Referrer-Policy` is gezet, is niet nagelopen.
- Bij A of B: de logout-URL. Bij C of D: niets naar Keycloak.
- De eigen cookies van Keycloak (`KEYCLOAK_IDENTITY`, `AUTH_SESSION_ID`). Of die cookie persoonsgegevens bevat is **niet vastgesteld** uit een primaire bron.

## 3. Claims per inlogmiddel en één claimcontract

### 3.1 Wat elk middel levert

| Middel | Bronattributen | Niveau-schema | Bron |
|---|---|---|---|
| DigiD, SAML rechtstreeks (koppelvlak v3.3) | `NameID` = `s00000000:<BSN>` (sectorcode en sectoraal nummer; `s00000001` is Sofinummer); `AuthnContextClassRef` met het niveau. Geen `ActingSubjectID`. | Basis `urn:oasis:names:tc:SAML:2.0:ac:classes:PasswordProtectedTransport`, Midden `…MobileTwoFactorContract`, Substantieel `…Smartcard`, Hoog `…SmartcardPKI`. De SP moet het sectorcodeprefix controleren (§3.3.6) en het niveau toetsen (§3.3.3). | [Koppelvlakspecificatie SAML DigiD v3.3, §3.3](https://logius.nl/sites/default/files/public/bestanden/diensten/DigiD/Koppelvlakspecificatie-SAML-DigiD.pdf) |
| DigiD of eHerkenning via Stelsel Toegang SAML 1.0.0 | `urn:nl-eid-gdi:1.0:ActingSubjectID` (precies één; de eindgebruiker), `urn:nl-eid-gdi:1.0:LegalSubjectID` (optioneel; de vertegenwoordigde), `urn:nl-eid-gdi:1.1:RepresentationType` (bij legale vertegenwoordiging), `urn:nl-eid-gdi:1.0:ServiceUUID`. Identiteiten komen versleuteld (`EncryptedID`); het type staat in de `NameQualifier`: BSN `urn:nl-eid-gdi:1.0:id:legacy-BSN`, versleuteld BSN `…:id:BSN`, pseudoniem `…:id:Pseudonym`. `NameID` van de assertie zelf is een `TransientID`. | `AuthnContextClassRef`: Basis `http://eID.logius.nl/LoA/basic`, Midden `http://eidas.europa.eu/LoA/low`, Substantieel `…/substantial`, Hoog `…/high` (§10.4). | [Stelsel Toegang SAML 1.0.0, §7.1.2.4.5, §7.1.2.4.6, §10.1, §10.2, §10.4](https://gitdocumentatie.logius.nl/publicatie/st/saml/1.0.0/) |
| eHerkenning, kenmerken | `EntityConcernedID` als `EncryptedID` met type in de `NameQualifier`: `urn:etoegang:1.9:EntityConcernedID:KvKnr`, `…:RSIN`, `…:Pseudo`, `urn:etoegang:1.12:EntityConcernedID:BSN`; vestigingsnummer als `urn:etoegang:1.9:ServiceRestriction:Vestigingsnr`. | Zie hierboven (Toegang) | [Afsprakenstelsel eToegang, identificerende kenmerken](https://afsprakenstelsel.etoegang.nl/Startpagina/as/identificerende-kenmerken) |
| DigiD via Signicat (OIDC) | Claims `nin` (BSN, scope `nin`), `nin_type` (`BSN` bij `s00000000`, `SSN` bij `s00000001`), `nin_issuing_country`, `idp_id` (scope `idp-id`, met sectorprefix, strip instelbaar). Standaard staat `nin` **niet** in het ID-token; instelbaar via "ID Token User data" of op te halen uit userinfo. | `acr` in het ID-token met `low`, `substantial`, `high` (`unspecified` bestaat ook); aanvragen met `acr_values=loa:<niveau>`. De vertaling van DigiD Basis/Midden naar deze waarden staat niet op de pagina. | [Signicat, DigiD attribute reference](https://developer.signicat.com/identity-methods/digid/attribute-reference), [Signicat, levels of assurance](https://developer.signicat.com/docs/eid-hub/concepts/levels-of-assurance) |
| eHerkenning via Signicat (OIDC) | **Niet vastgesteld.** De pagina met de OIDC-claims gaf bij ophalen een 404; een zoekfragment noemt claims met het voorvoegsel `eherkenning_`, maar geen volledige lijst. Voor EH 1.13 zegt Signicat dat `urn:etoegang:core:LegalSubjectID` een KvK of RSIN kan dragen met de `nameQualifier` als onderscheid. | `low`, `substantial`, `high` per de levels-of-assurance-pagina. | [Signicat, levels of assurance](https://developer.signicat.com/docs/eid-hub/concepts/levels-of-assurance); zoekfragment [Signicat, eHerkenning attributes](https://developer.signicat.com/identity-methods/eherkenning/attributes-reference/) (niet gelezen) |
| Yivi via Ver.iD | Onze template leest scope `nin` en claim `nin.identifier` uit het ID-token van Ver.iD en zet `acr` vast op `http://eidas.europa.eu/LoA/low` (`yivi-via-verid.json`). **Niet vastgesteld uit een primaire bron:** de scope- en claimnamen en het niveau van Ver.iD; de documentatie van Ver.iD is niet gevonden. Het prototype staat in `site/development/research/prototype-digid-wallet-claims.md` (intern, geen primaire bron). | eIDAS-URI's `http://eidas.europa.eu/LoA/low|substantial|high` is onze aanname | Yivi: [blog "OpenID full support"](https://docs.yivi.app/blog/2026-openid-full-support) zegt alleen dat OpenID4VCI/VP in private beta is, met Ver.iD als early partner; over niveaus niets |
| Yivi direct (OIDC) | Onze template leest `acr` en `acting_subject_id` uit het ID-token (`yivi.json`). **Niet vastgesteld:** of een Yivi-OIDC-endpoint die claims zo levert. | idem | idem |
| Gebruikersnaam | Lokale Keycloak-gebruiker met attributen `inlogmiddel`, `acr`, BSN; mappers `oidc-usermodel-attribute-mapper` (`gebruikersnaam.json`). Alleen ontwikkeling en demo. | Vast `Basis` | repo |
| DigiD Machtigen | **Niet vastgesteld** in een primaire bron (niet gelezen). `NIVEAUS` is voor dit middel leeg en de BFF weigert het. | n.v.t. | n.v.t. |

### 3.2 Wat ons eigen Keycloak-image al doet

Bron: `keycloak/README.md`, `keycloak/provider/src/main/java/nl/nlportal/keycloak/`, `keycloak/realm-template/inlogmiddel/*.json`.

| Mapper | Doet | Configuratie |
|---|---|---|
| `nlportal-saml-authncontext-note-mapper` | Zet de `AuthnContextClassRef` van de gevalideerde assertie in een sessienotitie (`acr`); faalt bij nul of meer dan één `AuthnStatement`; vereist gecontroleerde handtekening. | `note` |
| `nlportal-saml-attribute-note-mapper` | Zet een SAML-attribuut (`String` of `NameID`) in een notitie; controleert de `NameQualifier` (standaard `…legacy-BSN`, fail-closed); weigert meerdere of ontbrekende waarden. | `attribute.name`, `note`, `nameid.qualifier`, `nameid.qualifier.toets`, `oin` |
| `nlportal-oidc-claim-note-mapper` | Zet een claim van het gevalideerde ID-token van de upstream-OIDC-IdP in een notitie; optionele kwalificatietoets (`qualifier.claim`, bijvoorbeeld `nin_type=BSN` bij Signicat). | `claim.name`, `note`, `qualifier.*` |
| Standaard Keycloak: `hardcoded-user-session-attribute-idp-mapper` | Zet een vaste waarde (Ver.iD: `acr`). | `attribute`, `attribute.value` |
| Client-mapper `oidc-usersessionmodel-note-mapper` (`nl-portal-backend`) | Zet de notitie als claim in ID-token, access-token of userinfo, per mapper te kiezen. | `user.session.note`, `claim.name`, `*.token.claim` |

De notitie hoort bij één login en wordt bij elke login opnieuw gezet (leeg als de bron niets heeft), zodat een waarde van een eerdere login in dezelfde SSO-sessie niet blijft staan.

### 3.3 Kan alles naar één contract?

**Interpretatie, met wat bewezen en wat niet.**

| Onderdeel van het contract | Kan met bestaande mappers | Kan niet zonder eigen provider |
|---|---|---|
| `inlogmiddel` | Ja: sessienotitie `identity_provider` (alias van de koppeling), nu al zo | n.v.t. |
| `acr` ruw | Ja: SAML-`AuthnContextClassRef` of OIDC-claim `acr` of vaste waarde | n.v.t. |
| `niveau` op eigen schaal (`basis`, `midden`, `substantieel`, `hoog`) | Alleen per koppeling met een vaste waarde, wat bij DigiD (vier niveaus uit één koppeling) niet kan | **Waardevertaling** (URN of URI naar eigen waarde): geen standaardmapper voor sessienotities gevonden. Opties: de eigen mappers een `value.map`-instelling geven (kleine uitbreiding), of de Script mapper ([Server Administration Guide](https://www.keycloak.org/docs/latest/server_admin/index.html), "Script mapper"; scripts deployen is een eigen aandachtspunt, status in 26.8 niet nagelopen) |
| `bsn` zonder `s00000000:`-prefix | Bij Toegang: ja, `ActingSubjectID`/`LegalSubjectID` bevatten het kale nummer. Bij Signicat: `nin` is kaal (of `idp_id` met strip-instelling). | Bij DigiD-SAML-rechtstreeks (`NameID` met prefix): strippen en de sectorcode toetsen. Geen standaardmapper; `SamlAttributeToSessionNoteMapper` leest nu `ActingSubjectID`, niet de `NameID`. Uitbreiding nodig als we DigiD-SAML rechtstreeks willen mappen |
| `kvk` en `legal_subject` (eHerkenning) | Het attribuut kan met de bestaande attribuutmapper gelezen worden | Het type (KvK of RSIN) zit in de `NameQualifier`; de mapper kent nu één verwacht type. Per type een eigen mapperinstantie met eigen `nameid.qualifier` werkt in principe; of het ook voor `EncryptedID` met een afwijkend type klopt, is niet getest |
| Verplicht-per-middel afdwingen | Niet in Keycloak | Een "required"-check zit niet in een standaardmapper; de eigen mappers laten de login falen bij ontbrekende bron, maar niet bij een ontbrekend ID-token-claim aan de client-kant |

**Gevolg.** "De BFF hoeft niets DigiD-specifieks meer te weten" is haalbaar voor `inlogmiddel`, `acr`, de prefixloze BSN en de KvK-claims, mits de eigen provider twee kleine uitbreidingen krijgt (waardevertaling van het niveau, en `NameID`-prefix strippen met sectorcodecontrole). Zonder die uitbreidingen blijven `NIVEAUS` en het prefix-strippen in de BFF.

### 3.4 Voorstel: uniform contract plus "verplichte claims per middel"

Uniform contract in het ID-token van `nl-portal-backend` (voorstel, **Interpretatie**):

| Claim | Betekenis | Bron in Keycloak |
|---|---|---|
| `iss`, `aud`, `azp`, `exp`, `iat`, `nonce`, `sid`, `sub`, `auth_time` | Standaard; Spring valideert de eerste vijf, de BFF `auth_time` | Keycloak zelf |
| `inlogmiddel` | `digid`, `eherkenning`, `yivi`, `gebruikersnaam` (en later `digid-machtigen`) | sessienotitie `identity_provider` |
| `acr` | Ruw niveau van de bron, voor audit | bestaande mappers |
| `niveau` | Genormaliseerd: `basis`, `midden`, `substantieel`, `hoog` | nieuw: vertaalmapper (zie 3.3) |
| `acting_subject_id` | BSN of pseudoniem van de eindgebruiker, zonder prefix | bestaande mappers, uitbreiding voor `NameID` |
| `acting_subject_type` | `bsn` of `pseudoniem` (voor eHerkenning) | nieuw, uit `NameQualifier` |
| `legal_subject_id` en `legal_subject_type` | Vertegenwoordigde (BSN, KvK of RSIN) | bestaande attribuutmapper |
| `kvk` en `vestiging` | Alleen eHerkenning | uit `legal_subject_type=kvk` of `ServiceRestriction:Vestigingsnr` |

"Verplichte claims per middel" in de BFF, ná het normaliseren (voorstel; vervangt `NIVEAUS` en de DigiD-specifieke `bsn()`):

| Middel | Verplicht | Optioneel | Weigerregel (blijft in de BFF) |
|---|---|---|---|
| `digid` | `acting_subject_id` (BSN, 9 cijfers, elfproef), `niveau` | `acr`, `legal_subject_id` | `legal_subject_id` gevuld terwijl machtigen uit staat: weigeren. Geen `kvk`. |
| `eherkenning` | `legal_subject_id` met `legal_subject_type` `kvk` of `rsin`, `niveau` | `vestiging`, `acting_subject_id` (pseudoniem) | Nu nog geweigerd (niet gebouwd). Vereist dat de eindgebruiker geen BSN draagt. |
| `yivi` | `acting_subject_id` (BSN), `niveau` (nu vast `basis` tot #529) | `acr` | Geen `kvk`, geen `legal_subject_id` |
| `gebruikersnaam` | `acting_subject_id`, `niveau=basis` | | Alleen toegestaan als de tenant het aan heeft (ontwikkeling en demo) |

Blijft ongeacht het middel: `iss` en `aud` gelijk aan de client-registratie van de tenant, `azp`, `sub` aanwezig, `inlogmiddel` bekend en aan voor de tenant, `niveau` minstens het tenantminimum, `auth_time` niet ouder dan het begin van de login, elfproef bij `bsn`.

**Niet vastgesteld.** Welke van deze claims een echte Signicat-, eHerkenning- of Ver.iD-tenant levert en onder welke naam; het geldt dus ook voor de kolom "Verplicht". De tabel is een vertrekpunt voor het prototype (#550), geen vastgestelde feiten.

## 4. Samenvatting: wat kan weg, wat blijft

### 4.1 Kan weg uit de BFF

| Onderdeel | Voorwaarde |
|---|---|
| Userinfo-aanroep (`setRetrieveUserInfo`, `TenantClientRegistraties.userInfo`, de parameter `userInfo` van `Inlogbeslisser.beslis`) | BSN-claims staan in het ID-token (2.1); het ID-token gaat de browser niet meer in (1.4, optie C of D) |
| Weigerregel `Reden.BSN_IN_ID_TOKEN` en `BSN_CLAIMS` | Wordt omgekeerd: `acting_subject_id` is dan verplicht in het ID-token. Een test in het realm houdt de mappers vast |
| Prefix-strippen (`BSN_SECTORPREFIX`, `bsn()`) | Eigen mapper strip de `NameID`-prefix en toetst de sectorcode (3.3) |
| `NIVEAUS`-tabel | Eigen mapper vertaalt het niveau (3.3). Anders blijft de tabel, nu ook met de Toegang-URI's en Signicat-waarden |
| Het bewaren van het ID-token voor `id_token_hint` | Alleen bij C of D; dan is `sid` genoeg (D) of het refresh-token (C) |
| `end_session_endpoint`-redirect met `id_token_hint` | Vervangt optie C of D |

### 4.2 Blijft

Controles op issuer, client, `auth_time`, minimumniveau, elfproef, tenant en het afwijzen van niet-ondersteunde middelen; de back-channel-logout-ontvangst (`BackchannelLogout.kt`); de versleutelde sessie; `prompt=login`; de NameQualifier-toets in Keycloak.

### 4.3 Risico's en open punten

1. **Refresh-token of admin-serviceaccount** (1.4): de keuze tussen C, D en B is er een van macht versus UX; geen van de drie is gratis.
2. **Dubbele logout** (1.5): Keycloak roept bij C en D de eigen back-channel-URL aan; testen dat dat stil verloopt.
3. **Upstream-SLO**: dat een server-naar-server logout de DigiD-sessie niet beëindigt, volgt uit de specificatie (EI, browserbinding), maar of onze aansluiting EI heeft, is niet vastgesteld. DigiD-spec v3.7 (die de ADR citeert) is niet gelezen.
4. **Signicat- en eHerkenning-claims** (3.1): `nin` zit standaard niet in het ID-token; de client bij Signicat moet dat instellen. Claimnamen voor eHerkenning via Signicat en voor Ver.iD zijn niet uit een primaire bron vastgesteld.
5. **Eigen provider groeit** (3.3): twee uitbreidingen (waardevertaling, `NameID`-prefix); elke Keycloak-bump vraagt dan ook die tests (zie `keycloak/README.md`).
6. **Logging** (2.2): tokenlogging in Spring en Keycloak niet nagelopen.
7. **BSN in token bij het gebruikersnaam-middel**: de bestaande mappers lezen een gebruikersattribuut; dat is gedeeld over gelijktijdige logins (zie de uitleg in `SessionNoteMapper`). Alleen voor ontwikkeling, maar het contract moet dat middel niet anders behandelen dan de andere.
8. **ADR 0022 moet worden aangepast** (sectie "BSN alleen via userinfo" en besluit 6) als dit wordt gebouwd; dat loopt via `domain-modeling`, niet via deze notitie.

### 4.4 Voorgestelde volgorde

1. **Beslis** de uitlogoptie (B, C of D) met de eigenaar; dat bepaalt of de client een refresh-token moet uitgeven.
2. **Prototype** de gekozen uitlogoptie tegen de Keycloak-integratietest (`keycloak/integratietest/bff-login.test.mjs` heeft het huidige pad): 204 bij logout, sessie weg, back-channel naar de BFF, geen `id_token_hint` in een redirect. Los daarvan: de bevestigingspagina bij optie B vaststellen in de test.
3. **Stop met het bewaren** van het ID-token in de sessie (alleen `sid` en eventueel het refresh-token).
4. **Zet** in het realm-template de BSN-mappers op ID-token en haal ze van userinfo; de BFF leest ze uit het ID-token; verwijder de userinfo-aanroep, de BSN-weigerregel en de bijbehorende tests.
5. **Breid** de eigen provider uit (waardevertaling van het niveau, `NameID`-prefix) en verplaats `NIVEAUS` en het prefix-strippen daarheen, met de realmtests.
6. **Voer** de tabel "verplichte claims per middel" in de BFF in; bouw eHerkenning pas ná #550 en een echte tenant.
7. **Werk** ADR 0022, arc42 8.1 en de walkthrough bij.

## Bronnen

Keycloak
- [Server Administration Guide (latest)](https://www.keycloak.org/docs/latest/server_admin/index.html): RP-initiated logout, Logout confirmation, Identity broker logout, protocol mappers (Add to ID token, userinfo), Script mapper
- [Securing Applications, OIDC layers, Logout endpoint](https://www.keycloak.org/securing-apps/oidc-layers)
- [Upgrading Guide](https://www.keycloak.org/docs/latest/upgrading/index.html): 26.8.3: lengtegrens op `state`, `ui_locales`; validatie van post-logout-URI's
- Broncode tag 26.8.2: [`LogoutEndpoint.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/endpoints/LogoutEndpoint.java), [`AuthenticationManager.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/managers/AuthenticationManager.java), [`SAMLIdentityProvider.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/saml/SAMLIdentityProvider.java), [`UserResource.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/resources/admin/UserResource.java), [`RealmAdminResource.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/resources/admin/RealmAdminResource.java), [`OIDCAdvancedConfigWrapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/OIDCAdvancedConfigWrapper.java)

Standaarden
- [OpenID Connect RP-Initiated Logout 1.0](https://openid.net/specs/openid-connect-rpinitiated-1_0.html)
- [OpenID Connect Back-Channel Logout 1.0](https://openid.net/specs/openid-connect-backchannel-1_0.html): `sid` of `sub` in het logout-token; `sid` in het ID-token als de OP het ondersteunt (§2.1, §2.4)

Inlogmiddelen
- [Koppelvlakspecificatie SAML DigiD v3.3](https://logius.nl/sites/default/files/public/bestanden/diensten/DigiD/Koppelvlakspecificatie-SAML-DigiD.pdf) (versie 3.3 van 2016-08-31 gelezen; nieuwere versies niet)
- [Stelsel Toegang SAML 1.0.0 (Logius)](https://gitdocumentatie.logius.nl/publicatie/st/saml/1.0.0/)
- [Afsprakenstelsel eToegang, identificerende kenmerken](https://afsprakenstelsel.etoegang.nl/Startpagina/as/identificerende-kenmerken) en [attribuutcatalogus](https://afsprakenstelsel.etoegang.nl/Startpagina/as/attribuutcatalogus) (de catalogus definieert `ActingSubjectID` en `LegalSubjectID` niet; de pagina's voor natuurlijke en niet-natuurlijke personen zijn niet gelezen)
- [Signicat, DigiD attribute reference](https://developer.signicat.com/identity-methods/digid/attribute-reference)
- [Signicat, levels of assurance](https://developer.signicat.com/docs/eid-hub/concepts/levels-of-assurance)
- [Yivi, blog OpenID full support](https://docs.yivi.app/blog/2026-openid-full-support)

## Niet kunnen verifiëren

- Documentatie van Ver.iD (scope `nin`, claim `nin.identifier`, niveau): niet gevonden.
- Signicat-pagina's voor eHerkenning-OIDC-claims en voor identiteitswallets: gaven een 404.
- DigiD Machtigen: geen primaire bron gelezen.
- Koppelvlakspecificatie DigiD SAML v3.7 (die de ADR citeert): niet gelezen; v3.3 wel.
- Of ons DigiD een EI-aansluiting is en of Keycloak `ForceAuthn` zet bij `prompt=login`.
- Of de bevestigingspagina bij `client_id`-only echt verschijnt in onze stack: afgeleid uit de broncode, niet gedraaid.
- Of `use.refresh.tokens=false` het refresh-token uit de codeuitwisseling weglaat: attribuut bestaat, toepassing niet nagelopen.
- Tokenlogging in Spring Security 7.1 en Keycloak-events.
- Of Keycloak bij een OIDC-broker iets naar de upstream stuurt bij logout.
