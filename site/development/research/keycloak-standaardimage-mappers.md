# Keycloak-standaardimage zonder eigen provider: welke mappers dekken het claimcontract?

Geraadpleegd op: 2026-12-17. Feitenonderzoek naar de vraag of het ongewijzigde Keycloak-image (26.8.2, geen eigen provider) het claimcontract `inlogmiddel`, `acr`, `nin`, `nin_type`, `kvk` en `legal_subject` kan leveren via userinfo, zonder het BSN als gebruikersattribuut te bewaren. Huidige situatie: [keycloak/README.md](../../../keycloak/README.md), `keycloak/realm-template/inlogmiddel/*.json` en `keycloak/provider`. Eerdere notitie: [keycloak-id-token-claimcontract-en-uitloggen.md](keycloak-id-token-claimcontract-en-uitloggen.md).

Lezen: **Feit** = met bron; **Interpretatie** = onze conclusie, niet door een bron gedekt; **Niet vastgesteld** = niet uit een primaire bron te halen. Onbekend is niet nul. Er is niets gedraaid: alles is gelezen in de broncode van tag 26.8.2 en in de documentatie. Er is niets in de code, de realm-template of de ADR gewijzigd.

## Samenvatting

- **Vraag 1.** Er zijn drie standaard-IdP-mappers die naar een sessienotitie schrijven: `hardcoded-user-session-attribute-idp-mapper` (elke IdP), `oidc-user-session-note-idp-mapper` (alleen OIDC) en een SD-JWT-mapper (experimentele feature). Voor SAML bestaat er geen standaardmapper die een attribuut of de `NameID` naar een notitie schrijft. De client-mapper `oidc-usersessionmodel-note-mapper` kan elke notitie per mapper alleen in userinfo zetten.
- **Vraag 2.** De README-stelling is uit de broncode niet te reproduceren voor de standaardmappers met `syncMode: FORCE`. Wel reproduceerbaar: bij `IMPORT` draait de mapper niet voor een bestaande gebruiker, en een claim-mapper die niets zet laat een oude waarde staan in een hergebruikte sessie. `prompt=login` zorgt ervoor dat de broker-callback en dus de mappers opnieuw draaien.
- **Vraag 3.** Nee: Keycloak neemt de `AuthnContextClassRef` van de assertion nergens over en controleert hem ook niet. Standaardalternatief: een IdP-alias per niveau met een vaste notitie. Die notitie is het gevraagde minimum, niet het bereikte niveau. DigiD ondersteunt alleen `Comparison=minimum`.
- **Vraag 4.** Geen standaardmapper strippen of vertaalt een waarde. Script-mappers bestaan alleen als protocol-mapper op de client, zijn standaard uit (preview-feature `scripts`) en voeren beheerders-JavaScript uit met toegang tot de Keycloak-sessie.
- **Vraag 5.** Ja, met `hardcoded-user-session-attribute-idp-mapper` (sessie), niet met `hardcoded-attribute-idp-mapper` (database).
- **Belangrijkste bevinding.** Keycloak zet zelf al een sessienotitie `identity_provider_identity` met de SAML-principal (standaard de `NameID`, bij DigiD `s00000000:<BSN>`). Dat levert het BSN zonder eigen code in userinfo, met de prefix. `kvk` en `legal_subject` uit SAML-attributen kunnen niet naar de sessie zonder eigen code.

## 1. Ingebouwde IdP-mappers en sessienotities

### 1.1 Wat er is

**Feit.** Registratie: [`META-INF/services/org.keycloak.broker.provider.IdentityProviderMapper` @ 26.8.2](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/resources/META-INF/services/org.keycloak.broker.provider.IdentityProviderMapper).

| Soort | Klassen (pakket `org.keycloak.broker...`) | Schrijft naar |
|---|---|---|
| Alle IdP's | `provider.HardcodedAttributeMapper`, `HardcodedRoleMapper`, `HardcodedGroupMapper` | gebruikersattribuut, rol, groep (database) |
| Alle IdP's | `provider.HardcodedUserSessionAttributeMapper` (id `hardcoded-user-session-attribute-idp-mapper`) | **sessienotitie** |
| OIDC | `oidc.mappers.UserAttributeMapper`, `UsernameTemplateMapper`, `ClaimToRoleMapper`, `AdvancedClaimToRoleMapper`, `AdvancedClaimToGroupMapper`, `ExternalKeycloakRoleToRoleMapper` | gebruiker, rol, groep |
| OIDC | `oidc.mappers.ClaimToUserSessionNoteMapper` (id `oidc-user-session-note-idp-mapper`) | **sessienotitie** |
| SAML | `saml.mappers.UserAttributeMapper` (`saml-user-attribute-idp-mapper`), `XPathAttributeMapper`, `UsernameTemplateMapper` (`saml-username-idp-mapper`), `AttributeToRoleMapper`, `AdvancedAttributeToRoleMapper`, `AdvancedAttributeToGroupMapper` | gebruiker, gebruikersnaam, rol, groep |
| OID4VP (feature `oid4vc-vp`, experimenteel) | `oid4vp.mappers.OID4VPSdJwtUserAttributeMapper`, `OID4VPSdJwtUserSessionAttributeMapper` | gebruiker; **sessienotitie** |
| Sociale providers | Facebook, GitHub, Google, enzovoort | gebruiker |

De ids van de overige mappers zijn niet nagelopen. Bronnen: de klassen onder [`services/src/main/java/org/keycloak/broker/`](https://github.com/keycloak/keycloak/tree/26.8.2/services/src/main/java/org/keycloak/broker); [`HardcodedUserSessionAttributeMapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/provider/HardcodedUserSessionAttributeMapper.java); [`ClaimToUserSessionNoteMapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/oidc/mappers/ClaimToUserSessionNoteMapper.java); [`Profile.java`](https://github.com/keycloak/keycloak/blob/26.8.2/common/src/main/java/org/keycloak/common/Profile.java) (`OID4VC_VP` is `EXPERIMENTAL`).

**Feit.** Alle SAML-mappers (hierboven) lezen een attribuut of de `NameID` en schrijven naar gebruiker, gebruikersnaam, rol of groep. Geen enkele schrijft naar een sessienotitie.

### 1.2 Gedrag van de twee bruikbare sessienotitie-mappers

- `hardcoded-user-session-attribute-idp-mapper`: configuratie `attribute` (notitienaam) en `attribute.value`. Zet bij elke login `context.setSessionNote(attribute, value)`, in `preprocessFederatedIdentity`, `importNewUser` en `updateBrokeredUser`. Leest niets uit de assertion of het ID-token.
- `oidc-user-session-note-idp-mapper`: configuratie `claims` (kaart van claimnaam naar verwachte waarde) en `are.claim.values.regex`. Zet de notitie **alleen als de claimwaarde een `String` is en overeenkomt**, onder de naam van de **claim zelf**. Met regex komt de volledige waarde overeen (`String.matches`, zie [`RegexUtils.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/utils/RegexUtils.java)), dus `.*` kopieert elke tekstwaarde. De claim wordt gezocht in access token, ID-token en userinfo van de broker ([`AbstractClaimMapper.getClaimValue`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/oidc/mappers/AbstractClaimMapper.java)); een andere notitienaam dan de claimnaam kan niet. Implementeert alleen `importNewUser` en `updateBrokeredUser`, niet `preprocessFederatedIdentity`. Een claim die niet overeenkomt of ontbreekt: geen notitie en geen wissing.
- Hoe het `claims`-veld in `realm.json` gecodeerd moet worden (MAP_TYPE): niet vastgesteld.

### 1.3 Notities die Keycloak zelf zet

**Feit.** `IdentityBrokerService.finishBrokerAuthentication` zet bij elke brokerlogin `authSession.setUserSessionNote(Details.IDENTITY_PROVIDER, alias)` en `...(Details.IDENTITY_PROVIDER_USERNAME, context.getUsername())`. Die constante is `identity_provider_identity` ([`Details.java`](https://github.com/keycloak/keycloak/blob/26.8.2/server-spi/src/main/java/org/keycloak/events/Details.java)). In `SAMLEndpoint` is `context.getUsername()` de principal: standaard de `NameID`, of een attribuut bij `principalType` `ATTRIBUTE` of `FRIENDLY_ATTRIBUTE` (`getPrincipal`, `identity.setUsername(principal)`). Bronnen: [`IdentityBrokerService.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/resources/IdentityBrokerService.java) (regels rond 1089), [`SAMLEndpoint.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/saml/SAMLEndpoint.java) (regels 654 tot 668 en 1030 tot 1045).

**Interpretatie.** Met een client-mapper op `identity_provider` en `identity_provider_identity` levert standaard-Keycloak dus zowel de alias (dus het inlogmiddel) als de principal (bij DigiD het BSN met prefix) in userinfo.

### 1.4 Client-mapper: notitie naar userinfo

**Feit.** `UserSessionNoteMapper` (id `oidc-usersessionmodel-note-mapper`, weergavenaam "User Session Note") implementeert `OIDCAccessTokenMapper`, `OIDCIDTokenMapper`, `UserInfoTokenMapper` en `TokenIntrospectionTokenMapper`. Per mapper staan "Add to ID token" (`id.token.claim`), "Add to access token" (`access.token.claim`) en "Add to userinfo" (`userinfo.token.claim`) los van elkaar; een ontbrekende notitie geeft geen claim. Bronnen: [`UserSessionNoteMapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/mappers/UserSessionNoteMapper.java), [`OIDCAttributeMapperHelper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/mappers/OIDCAttributeMapperHelper.java) (regels 63 tot 72), [Server Administration Guide, "OIDC user session note mappers"](https://github.com/keycloak/keycloak/blob/26.8.2/docs/documentation/server_admin/topics/clients/con-protocol-mappers.adoc).

**Antwoord.** Ja: de notitie komt alleen in userinfo met `userinfo.token.claim: true`, `id.token.claim: false`, `access.token.claim: false`. Dit is wat de huidige realm-template al doet voor het BSN.

## 2. Het README-probleem: notitie bij een latere login niet opnieuw gezet

Het citaat: [keycloak/README.md](../../../keycloak/README.md), regel 9 en 10. De README onderbouwt het niet. Hieronder de route in de broncode.

### 2.1 Wanneer draait een IdP-mapper?

**Feit.** In `IdentityBrokerService.authenticated(...)` ([bron](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/services/resources/IdentityBrokerService.java), regels 732 tot 737 en 748 tot 840):

1. Bij elke brokerlogin, voor de gebruikerslookup: `preprocessFederatedIdentity` van alle mappers van de alias.
2. Bestaande gebruiker: `updateFederatedIdentity`, die per mapper `IdentityProviderMapperSyncModeDelegate.delegateUpdateBrokeredUser` aanroept. Die roept `updateBrokeredUser` alleen aan bij effectieve sync mode `FORCE`, `updateBrokeredUserLegacy` bij `LEGACY` en **niets** bij `IMPORT` ([`IdentityProviderMapperSyncModeDelegate.java`](https://github.com/keycloak/keycloak/blob/26.8.2/server-spi-private/src/main/java/org/keycloak/broker/provider/IdentityProviderMapperSyncModeDelegate.java)). De effectieve modus is die van de mapper, of van de IdP bij `INHERIT`.
3. Nieuwe gebruiker: `AuthenticationProcessor.resetFlow` wist de sessienotities en authnotities (`clearUserSessionNotes`), de context wordt geserialiseerd en na de first-broker-login-flow roept `afterFirstBrokerLogin` `importNewUser` van de mappers aan. Een mapper die alleen `preprocessFederatedIdentity` implementeert, raakt zijn notitie dus kwijt voor een nieuwe gebruiker ([`AuthenticationProcessor.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/authentication/AuthenticationProcessor.java), `resetFlow`).
4. `context.setSessionNote` schrijft in de authenticatiesessie zodra die aan de context hangt (`SAMLEndpoint` doet dat, regel 666; bij deserialisatie ook). `TokenManager.attachAuthenticationSession` kopieert die notities naar de gebruikerssessie, ook als die al bestond ([`TokenManager.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/TokenManager.java), regel 556 tot 560). **Er wordt nooit een notitie verwijderd.**

### 2.2 Wanneer gebeurt er geen brokerlogin (SSO-hergebruik)?

**Feit.** `CookieAuthenticator` ([bron](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/authentication/authenticators/browser/CookieAuthenticator.java)) hecht bij een geldig SSO-cookie de bestaande gebruikerssessie aan (`attachUserSession`, `SSO_AUTH`) en slaat de broker over: geen mapper draait, de notities van de vorige login blijven. Dat verandert alleen als `requireReauthentication` waar is: `prompt=login`, een verstreken `max_age` of een kc_action ([`OIDCLoginProtocol.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/OIDCLoginProtocol.java)). Dan zet de authenticator `FORCED_REAUTHENTICATION`, laat de flow door naar de IdP en zet de SAML-aanvraag op `ForceAuthn=true` (`SAMLIdentityProvider.java`, regels 172 tot 174: `protocol.requireReauthentication(...)`). Daarmee is ook de eerdere open vraag over `ForceAuthn` bij `prompt=login` beantwoord, voor de SAML-koppeling en de code van 26.8.2.

### 2.3 Conclusie

- **Verhelpt `prompt=login` het?** Ja voor het geval "mapper draait niet omdat de broker is overgeslagen": met `prompt=login` loopt elke login door de broker en draaien de mappers.
- **Wat blijft over (Feit, uit de code).** (a) Mapper met effectieve sync mode `IMPORT` voor een bestaande gebruiker: geen notitie. (b) `oidc-user-session-note-idp-mapper` zet niets als de claim ontbreekt, en de notitie van een eerdere login in dezelfde gehergebruikte gebruikerssessie blijft staan. (c) Een andere persoon die op dezelfde browser inlogt terwijl de oude Keycloak-sessie nog bestaat: `AuthenticationProcessor.attachSession` geeft `DIFFERENT_USER_AUTHENTICATED` (foutpagina); niet gedraaid.
- **Interpretatie.** Met `syncMode: FORCE` op de mapper (zoals de huidige template al doet) en `prompt=login` is de README-stelling voor `hardcoded-user-session-attribute-idp-mapper` niet te reproduceren: die zet de notitie in drie haken en dus bij elke login. Voor de OIDC-claim-mapper geldt (b). De README zegt "niet altijd" zonder scenario; of het een andere oorzaak had, is **niet vastgesteld** (geen reproductie gedraaid).

## 3. De `AuthnContextClassRef` van een SAML-broker

### 3.1 Keycloak

**Feit.**

- `SAMLEndpoint` zet de `AuthnStatement` van de assertion alleen in `context.getContextData()` onder `SAML_AUTHN_STATEMENT` (regels 708 tot 712). Geen standaardmapper leest dat veld (de SAML-mappers staan in 1.1), en in `SAMLEndpoint.java` is geen vergelijking tussen gevraagd en geleverd niveau gevonden.
- De uitgaande `RequestedAuthnContext` komt uit de IdP-configuratie `authnContextClassRefs`, `authnContextDeclRefs` en `authnContextComparisonType` (standaard `exact`; keuzes `Exact`, `Minimum`, `Maximum`, `Better`) en is statisch per alias ([`SAMLIdentityProvider.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/saml/SAMLIdentityProvider.java), regels 155 tot 163; [`SAMLIdentityProviderConfig.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/saml/SAMLIdentityProviderConfig.java), regel 357; [Server Administration Guide, "Requesting specific AuthnContexts"](https://github.com/keycloak/keycloak/blob/26.8.2/docs/documentation/server_admin/topics/identity-broker/saml.adoc)). Dat de OIDC-parameter `acr_values` hier doorwerkt, is in `SAMLIdentityProvider.java` niet gevonden.
- De ingebouwde `oidc-acr-mapper` zet de **in Keycloak bereikte LoA** om naar `acr` via de realm- of clientkaart ACR naar LoA ([`AcrProtocolMapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/mappers/AcrProtocolMapper.java); [ACR to LoA mapping](https://github.com/keycloak/keycloak/blob/26.8.2/docs/documentation/server_admin/topics/login-settings/acr-to-loa-mapping.adoc)). De LoA wordt gezet door "Condition - Level of Authentication" in een flow (`ConditionalLoaAuthenticator.onParentFlowSuccess`). Zonder LoA geeft de mapper `1` (of `0` bij SSO-hergebruik). Dat de LoA-voorwaarde bruikbaar is in een post-broker-login-flow per alias: **niet vastgesteld**.

**Antwoord.** Nee, niet standaard. Standaardalternatieven:

1. **Alias per niveau** (bijvoorbeeld `digid-basis`, `digid-midden`, ...), elk met een vaste `authnContextClassRefs`-waarde en `Minimum`, plus `hardcoded-user-session-attribute-idp-mapper` met `attribute=acr`. De BFF kiest de alias met `kc_idp_hint`. De notitie is dan het **gevraagde minimum**, niet het bereikte niveau (zie 3.2).
2. **LoA-route** met een flow-conditie per alias en `oidc-acr-mapper`: niet vastgesteld (zie boven).
3. Een tweede alias per niveau betekent een eigen SAML-endpoint per alias (`.../broker/{alias}/endpoint`); of DigiD meerdere AssertionConsumerService-URL's per aansluiting accepteert: **niet vastgesteld**.

### 3.2 DigiD

**Feit** ([Koppelvlakspecificatie DigiD SAML Authenticatie, versie 3.3, 31 augustus 2016](https://logius.nl/sites/default/files/public/bestanden/diensten/DigiD/Koppelvlakspecificatie-SAML-DigiD.pdf), gelezen; nieuwere versies niet):

- AuthnRequest: "Comparison = minimum" met één `AuthnContextClassRef` "het door de dienstaanbieder vereiste minimale betrouwbaarheidsniveau" (tabel van het AuthnRequest-element, p. 16 tot 17). Er staat nergens `exact`; de voorbeeldberichten gebruiken `minimum`.
- Waarden: Basis `urn:oasis:names:tc:SAML:2.0:ac:classes:PasswordProtectedTransport`, Midden `...:MobileTwoFactorContract`, Substantieel `...:Smartcard`, Hoog `...:SmartcardPKI` (p. 17).
- Assertion: de `AuthnContextClassRef` bevat het niveau waarmee de gebruiker is ingelogd, "gelijk of groter" dan het gevraagde minimum (p. 18 tot 19). Het niveau is een SAML-sessieattribuut, geen gebruikersattribuut.
- De dienstaanbieder moet controleren dat het niveau in de assertion voldoet aan het gevraagde minimum; zo niet, dan breekt de inlogpoging af (§3.3.3, p. 18; de nummering in de tekstlaag van de PDF is niet betrouwbaar).
- `NameID`: sectorcode en sectoraal nummer als `s00000000:12345678`; de dienstaanbieder moet de sectorcode controleren (§3.4, §5.7).

**Interpretatie.**
- DigiD ondersteunt `minimum` en geen `exact` (voor zover v3.3 dat zegt; of v3.7 anders is, is niet vastgesteld).
- Met alias per niveau is de vaste notitie dus een **ondergrens**: de burger kan met een hoger niveau zijn ingelogd. Het bereikte niveau staat alleen in de assertion en is zonder eigen code niet in het token te krijgen.
- Keycloak voert de controle van §3.3.3 niet uit (zie 3.1). Bij een hardcoded notitie vertrouwt de keten dan op DigiD dat het minimum klopt; de BFF kan het niet nalopen.

## 4. Strippen, vertalen, scripts

**Feit.**

- Er is geen standaard-IdP-mapper of -client-mapper die een prefix verwijdert of een waarde vertaalt. `saml-username-idp-mapper` kent alleen de sjabloonvariabelen `ALIAS`, `UUID`, `NAMEID` en `ATTRIBUTE.<naam>` en de transformaties `uppercase`, `lowercase` en `localpart` (tekst vóór de laatste `@`) ([`UsernameTemplateMapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/saml/mappers/UsernameTemplateMapper.java)). Het doel (`LOCAL`, `BROKER_ID`, `BROKER_USERNAME`) bepaalt waar de uitkomst heen gaat; `BROKER_USERNAME` is de waarde die later als `identity_provider_identity` in de notitie belandt. Een prefix `s00000000:` wegsnijden of niveau-URN's vertalen kan dat niet.
- `oidc-user-session-note-idp-mapper` met regex filtert alleen (kopieert de hele waarde of niets); geen capture-groepen.
- Script-mapper: alleen als OIDC-**protocol**-mapper op de client (`oidc-script-based-protocol-mapper`, ook voor userinfo). Er is geen script-IdP-mapper in de lijst van 1.1. Hij is alleen beschikbaar met `Profile.Feature.SCRIPTS` (`isSupported`) en dat is een preview-feature, standaard uit: "Preview features are disabled by default and are not recommended for use in production" ([Keycloak, Enabling and disabling features](https://www.keycloak.org/server/features)). Het script staat als tekst in de mapperconfiguratie (`config.script`) en wordt bij elke tokenuitgifte uitgevoerd met de bindings `user`, `realm`, `token`, `userSession` en `keycloakSession` ([`ScriptBasedOIDCProtocolMapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/protocol/oidc/mappers/ScriptBasedOIDCProtocolMapper.java), `evaluateScript`). De documentatie noemt gedeployde scripts in een JAR met `META-INF/keycloak-scripts.json` en het vlaggetje `--features=scripts` ([Server Developer Guide, JavaScript providers](https://www.keycloak.org/docs/latest/server_development/index.html)); een beveiligingswaarschuwing stond in de gelezen sectie niet.

**Interpretatie.** Het script draait in het serverproces met toegang tot `keycloakSession`, en de code staat in realmconfiguratie die iedere beheerder met schrijfrechten op clients kan wijzigen: dat is code-uitvoering op de server door configuratiebeheerders, en de feature is preview. Voor het BSN-pad is dat geen aanvaardbare route; bovendien is een script "eigen code", wat de opdracht uitsluit.

**Wat kan niet zonder eigen code** (samengevat):

| Wens | Standaard mogelijk? |
|---|---|
| Prefix `s00000000:` van de `NameID` weghalen in Keycloak | Nee (de BFF kan het strippen) |
| `AuthnContextClassRef` uit de assertion als `acr` | Nee |
| Waardevertaling niveau-URN naar genormaliseerd `acr` in Keycloak | Nee; wel per alias een vaste, al genormaliseerde waarde |
| SAML-attribuut (`kvk`, `legal_subject`) naar sessienotitie | Nee |
| SAML-attribuut naar gebruikersattribuut | Ja (`saml-user-attribute-idp-mapper`), maar dat staat in de database |
| OIDC-claim naar sessienotitie | Ja, onder de claimnaam |

## 5. Vaste waarden per alias, alleen in de sessie

**Feit.** `hardcoded-attribute-idp-mapper` (`HardcodedAttributeMapper`) roept `context.setUserAttribute` en `user.setSingleAttribute` aan: dat gaat naar de database. `hardcoded-user-session-attribute-idp-mapper` roept alleen `context.setSessionNote` aan, werkt bij elke IdP (`ANY_PROVIDER`), en draait in `preprocessFederatedIdentity`, `importNewUser` en `updateBrokeredUser`, dus bij elke login en ongeacht de sync mode. Bronnen: [`HardcodedAttributeMapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/provider/HardcodedAttributeMapper.java), [`HardcodedUserSessionAttributeMapper.java`](https://github.com/keycloak/keycloak/blob/26.8.2/services/src/main/java/org/keycloak/broker/provider/HardcodedUserSessionAttributeMapper.java).

**Antwoord.** Ja: per alias één mapper voor `inlogmiddel` en één voor `nin_type` met de sessie-variant. Ze lezen niets uit de assertion, dus ze brengen geen valse waarde door een niet-gecontroleerde assertion.

## 6. Wat dit betekent voor het claimcontract (Interpretatie)

| Claim | DigiD (SAML) | OIDC-koppeling (Signicat, Ver.iD, Yivi) |
|---|---|---|
| `inlogmiddel` | notitie `identity_provider` (alias) of een hardcoded sessienotitie per alias | idem |
| `nin_type` | hardcoded sessienotitie per alias (`bsn`) | hardcoded per alias, of `nin_type` als claim via de OIDC-claim-mapper (regex `.*`) |
| `nin` | notitie `identity_provider_identity` = `NameID` mét `s00000000:`; de BFF moet de prefix strippen en de sectorcode controleren | claim `nin` via `oidc-user-session-note-idp-mapper`, regex `.*` |
| `acr` | per alias een vaste notitie = gevraagd minimum (geen bereikt niveau) | claim `acr` via de claim-mapper, als de provider hem levert; vertaling naar ons schema in de BFF |
| `kvk` | SAML-attribuut: alleen naar gebruikersattribuut (database) | claim via de claim-mapper |
| `legal_subject` | SAML-attribuut: alleen naar gebruikersattribuut (database); kan een BSN van de vertegenwoordigde zijn | claim via de claim-mapper |

Gevolgen:

- Het BSN als gebruikersattribuut is te vermijden voor DigiD via `identity_provider_identity`, maar het BSN staat dan nog steeds in `federated_identity` (id en gebruikersnaam: `new FederatedIdentityModel(alias, context.getId(), context.getUsername(), ...)`, `IdentityBrokerService.java`) en in `brokerUserId = alias + "." + principal` van de gebruikerssessie (`SAMLEndpoint.java`, regel 722). De feature `PERSISTENT_USER_SESSIONS` staat standaard aan (`Profile.java`, `Type.DEFAULT`); of `broker_user_id` daardoor in onze database terechtkomt, is **niet vastgesteld**. Het opruimen na de bewaartermijn (`bsn-opruimen.test.mjs`) blijft dus nodig en geldt ook voor sessierijen.
- `legal_subject` als BSN van een vertegenwoordigde en `acr` als bereikt niveau zijn de twee claims die zonder eigen code niet zijn te dekken. Opties zijn: de claim laten vervallen voor SAML, het BSN van de vertegenwoordigde accepteren als gebruikersattribuut, of de assertion zelf in de BFF laten verwerken (valt buiten de huidige architectuur).
- De vertrouwensgrens die de eigen mappers bewaakten (handtekeningcontrole als voorwaarde voor het uitlezen van de assertion) vervalt voor de hardcoded mappers, maar blijft nodig voor `identity_provider_identity`: de principal komt uit een assertion en is alleen te vertrouwen met `validateSignature`, `wantAssertionsSigned` en een vastgepind `signingCertificate`. De standaard-SAML-broker dwingt geen van drie af; de realmtest moet het blijven doen.

## Bronnen

Keycloak, broncode tag 26.8.2 (github.com/keycloak/keycloak)
- `services/src/main/java/org/keycloak/broker/provider/HardcodedUserSessionAttributeMapper.java`, `HardcodedAttributeMapper.java`
- `services/src/main/java/org/keycloak/broker/oidc/mappers/ClaimToUserSessionNoteMapper.java`, `AbstractClaimMapper.java`
- `services/src/main/java/org/keycloak/broker/saml/mappers/` (`UserAttributeMapper`, `UsernameTemplateMapper`, `XPathAttributeMapper`)
- `services/src/main/java/org/keycloak/broker/saml/SAMLEndpoint.java`, `SAMLIdentityProvider.java`, `SAMLIdentityProviderConfig.java`
- `services/src/main/java/org/keycloak/services/resources/IdentityBrokerService.java`
- `server-spi-private/src/main/java/org/keycloak/broker/provider/IdentityProviderMapperSyncModeDelegate.java`, `BrokeredIdentityContext.java`
- `services/src/main/java/org/keycloak/authentication/AuthenticationProcessor.java`, `authenticators/browser/CookieAuthenticator.java`
- `services/src/main/java/org/keycloak/protocol/oidc/TokenManager.java`, `OIDCLoginProtocol.java`
- `services/src/main/java/org/keycloak/protocol/oidc/mappers/UserSessionNoteMapper.java`, `AcrProtocolMapper.java`, `ScriptBasedOIDCProtocolMapper.java`, `OIDCAttributeMapperHelper.java`
- `services/src/main/java/org/keycloak/authentication/authenticators/conditional/ConditionalLoaAuthenticator.java`
- `common/src/main/java/org/keycloak/common/Profile.java`

Keycloak, documentatie
- [Server Administration Guide, bronbestanden @ 26.8.2](https://github.com/keycloak/keycloak/tree/26.8.2/docs/documentation/server_admin/topics): `identity-broker/mappers.adoc` (sync modes), `identity-broker/saml.adoc` ("Requesting specific AuthnContexts"), `login-settings/acr-to-loa-mapping.adoc`, `clients/con-protocol-mappers.adoc`
- [Enabling and disabling features](https://www.keycloak.org/server/features)
- [Server Developer Guide, JavaScript providers](https://www.keycloak.org/docs/latest/server_development/index.html) (versie "latest", niet vastgepind op 26.8.2)

Logius
- [Koppelvlakspecificatie DigiD SAML Authenticatie v3.3](https://logius.nl/sites/default/files/public/bestanden/diensten/DigiD/Koppelvlakspecificatie-SAML-DigiD.pdf)

## Niet kunnen verifiëren

- Of het README-probleem (geen nieuwe notitie bij een latere login in dezelfde sessie) een andere oorzaak had dan sync mode `IMPORT` of een afwezige claim: niets gedraaid.
- Of de call `addSessionNotesToUserSession` (`BrokeredIdentityContext.java`, regel 205) ergens in 26.8.2 wordt gebruikt: geen aanroeper gevonden in de gelezen bestanden; de rest van de repo is niet doorzocht.
- Of een LoA-voorwaarde in een post-broker-login-flow per alias het `acr` kan zetten.
- Of DigiD meerdere ACS-URL's per aansluiting toelaat (nodig voor een alias per niveau).
- Of koppelvlak v3.7 (door de ADR geciteerd) `exact` ondersteunt: alleen v3.3 gelezen.
- De JSON-codering van het `claims`-veld van `oidc-user-session-note-idp-mapper` in een realm-import.
- Ids van de IdP-mappers die niet in 1.1 met id staan.
- Of de persistente gebruikerssessies `broker_user_id` in onze database opslaan.
- Of `principalType: ATTRIBUTE` bij ons DigiD-pad zinvol is: DigiD v3.3 levert het BSN alleen in de `NameID`; voor Stelsel Toegang is het attribuut niet nagelopen.
- Hoe `UsernameTemplateMapper` met `BROKER_USERNAME` zich verhoudt tot de notitie `identity_provider_identity` in een echte run.
