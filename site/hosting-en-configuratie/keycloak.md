---
description: Inrichting van de Keycloak-realm per tenant met de client nl-portal-backend, de claims per inlogmiddel, de koppeling met de backend en sleutelrotatie.
---

# Keycloak configuratie

NL Portal gebruikt Keycloak als OIDC-broker voor DigiD (en later eHerkenning en de wallet). De backend is de
backend-for-frontend (BFF, [ADR 0022](../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md)): hij is zelf de
OIDC-client, houdt de portaalsessie bij en geeft de browser alleen cookies (zie
[arc42 8.1](../architectuur/arc42/08-dwarsdoorsnede-concepten.md)). Er is geen publieke SPA-client meer, geen token exchange en geen
`nl-portal-m2m`-client.

## Eén client per realm: `nl-portal-backend`

Elke tenant heeft een eigen realm op de publieke ID-broker, gegenereerd uit het ene template onder `keycloak/realm-template/`
(`mise run dev:setup` doet dat lokaal; zie [keycloak/README.md](https://github.com/pinkroccade/nl-portal/blob/main/keycloak/README.md)).
Het realm bevat precies één client:

| Instelling | Waarde |
| --- | --- |
| Client-id | `nl-portal-backend` |
| Type | vertrouwelijk, alleen standard flow (geen direct access grants, geen service account, geen device flow) |
| Clientauthenticatie | "Signed JWT" (`private_key_jwt`), algoritme `PS256`; de publieke sleutel staat als JWKS in het realm, nooit een `client_secret` |
| PKCE | `S256` verplicht |
| Redirect-URI's | exact: `https://<domein van de tenant>/login/oauth2/code/<OIN>` per domein uit het tenantbestand |
| Back-channel logout | `https://<eerste domein van de tenant>/api/public/backchannel-logout`, met `sid` in het logout-token (`backchannel.logout.session.required`). Keycloak moet dat adres vanuit zijn netwerk kunnen bereiken (de host bepaalt de tenant); een logout die niet aankomt laat de portaalsessie staan tot de eigen timeouts. |
| Access-token | `at+jwt` (RFC 9068) aan |

De mappers zetten de gegevens van het inlogmiddel in het **ID-token** of, voor de BSN-claims, in de **userinfo** (nooit in het access-token):

| Claim | Betekenis |
| --- | --- |
| `acr` | het betrouwbaarheidsniveau van de login: de BFF verwacht `basis`, `midden`, `substantieel` of `hoog` (hoofdlettergevoelig). De realm-template normaliseert niet zelf: de Signicat-mapping is open punt #1285 en blokkeert livegang; tot dan geeft een echte `acr` `NIVEAU_ONBEKEND`. Zie [arc42 8.1](../architectuur/arc42/08-dwarsdoorsnede-concepten.md) |
| `inlogmiddel` | `digid`, `digid-machtigen`, `yivi`, `eherkenning` of (niet in productie) `gebruikersnaam` |
| `nin` | alleen in userinfo; het nummer van de ingelogde persoon, kaal of als `<sectorcode>:<nummer>` (`s00000000:` bij een BSN); de backend strip de sectorcode en toetst de elfproef |
| `nin_type` | alleen in userinfo; het soort nummer, nu `BSN`; verplicht voor elk inlogmiddel |
| `legal_subject`, `legal_subject_id` | het identificerende nummer van de vertegenwoordigde; alleen in userinfo (nooit in het ID-token, dat is `id_token_hint`); geweigerd zolang machtigen voor de tenant uit staat |

Een onbekende of lege `acr` (dus ook elke ruwe `acr` van een echte Signicat, zolang de mapping ontbreekt) wordt door de backend geweigerd, ook als Keycloak de login toestond: Keycloak laat een lager niveau door,
dus de backend toetst altijd zelf en vergelijkt het met het minimumniveau van de tenant. Het image is het standaard upstream-image
van Keycloak ([ADR 0034](../development/adr/0034-upstream-keycloak-zonder-eigen-image.md)); de claims komen uit de ingebouwde mappers
van het realm en het contract staat in [ADR 0035](../development/adr/0035-claimcontract-tussen-keycloak-en-de-bff.md).

### Claims per inlogmiddel

De client `nl-portal-backend` heeft één vaste set mappers die vier **sessienotities** (`acr`, `inlogmiddel`, `nin`, `nin_type`) omzet naar de claims
van het contract. Een koppeling hoeft dus alleen die vier notities te zetten; de mappers op de client veranderen niet per inlogmiddel. Zo voeg
je een inlogmiddel toe zonder de BFF of de clientmappers aan te raken. De tabel toont per inlogmiddel waar de waarde vandaan komt
(bron: `keycloak/realm-template/inlogmiddel/*.json`).

| Claim | Waar | DigiD (Signicat, OIDC) | Yivi (OIDC) | Gebruikersnaam en wachtwoord (niet in productie) |
| --- | --- | --- | --- | --- |
| `inlogmiddel` | ID-token | vaste waarde `digid` (mapper `hardcoded-user-session-attribute-idp-mapper`) | vaste waarde `yivi` (idem) | gebruikersattribuut `inlogmiddel` = `gebruikersnaam` (clientmapper `inlogmiddel-uit-gebruikersattribuut`) |
| `acr` | ID-token | de `acr` van Signicat, ongewijzigd (`oidc-user-session-note-idp-mapper`); vertaling naar `basis`, `midden`, `substantieel`, `hoog` ontbreekt nog (#1285) | de `acr` van de wallet, ongewijzigd | gebruikersattribuut `acr` = `basis` (clientmapper `acr-uit-gebruikersattribuut`) |
| `nin` | userinfo | de claim `nin` van Signicat (idem), kaal of als `<sectorcode>:<nummer>` | de claim `nin` van de wallet (idem) | gebruikersattribuut `bsn` (clientmapper `nin-uit-gebruikersattribuut`) |
| `nin_type` | userinfo | vaste waarde `BSN` (`hardcoded-user-session-attribute-idp-mapper`) | vaste waarde `BSN` (idem) | vaste waarde `BSN` (clientmapper `nin-type-vast`, `oidc-hardcoded-claim-mapper`) |

Wat ontbreekt of afwijkt:

- Alleen de gebruikersnaam-route schrijft de claims rechtstreeks vanaf de client, uit gebruikersattributen. Daarom moet daar elke gebruiker de
  attributen `inlogmiddel`, `acr` en `bsn` hebben, en moet het realm attributen buiten het profiel toestaan (`unmanagedAttributePolicy`).
  In een realm zonder dat inlogmiddel horen deze vier mappers er niet te staan.
- De BFF vergelijkt `inlogmiddel`, `acr` en `nin_type` **hoofdlettergevoelig** met de kleine letters (`basis`) en `BSN`. Een `acr` als `Basis` geeft
  `niveau_onbekend`, en een ontbrekende of verkeerd gespelde `inlogmiddel` geeft `inlogmiddel_onbekend`.
- `digid-machtigen` en `eherkenning` staan niet in de tabel: de BFF weigert ze nog.

De weigering staat als beveiligingsevent in het backend-log (`type=login_geweigerd ... reden=<code>`), nooit met de waarde van een claim. Welke reden bij welke
claim hoort:

| Reden | Wat is er mis |
| --- | --- |
| `inlogmiddel_onbekend` | de claim `inlogmiddel` ontbreekt in het ID-token of heeft een andere waarde dan `digid`, `digid-machtigen`, `yivi`, `eherkenning` of `gebruikersnaam` |
| `inlogmiddel_uit` | het middel staat niet in `inlogmiddelen` van de tenant |
| `niveau_ontbreekt` | `acr` ontbreekt of is leeg |
| `niveau_onbekend` | `acr` is geen van `basis`, `midden`, `substantieel`, `hoog` (of geen tekst) |
| `nin_type` | `nin_type` ontbreekt of is geen `BSN` |
| `bsn_ongeldig` | `nin` ontbreekt, heeft een verkeerde sectorcode of faalt de elfproef |
| `bsn_in_id_token` | `nin` staat in het ID-token in plaats van in de userinfo |

### Mappers in het realm

Er zijn twee soorten mappers, met een eigen taak. De mappers van een **identity provider** (de koppeling) zetten gegevens van die login in de
sessie; ze bepalen niet wat er in een token komt. De mappers op de **client** `nl-portal-backend` lezen de sessie of de gebruiker en bepalen
welke claim in welk token komt. De tabellen komen uit het realm-template (`keycloak/realm-template/realm.json` en `inlogmiddel/*.json`).

**Mappers op de client `nl-portal-backend`**

| Naam | Type | Claim | Waarde (bron) | ID-token | Userinfo | Access-token |
| --- | --- | --- | --- | --- | --- | --- |
| `audience` | `oidc-audience-mapper` | `aud` | de client zelf | nee | nee | ja |
| `acr` | `oidc-usersessionmodel-note-mapper` | `acr` | sessienotitie `acr` | ja | nee | nee |
| `inlogmiddel` | `oidc-usersessionmodel-note-mapper` | `inlogmiddel` | sessienotitie `inlogmiddel` | ja | nee | nee |
| `nin` | `oidc-usersessionmodel-note-mapper` | `nin` | sessienotitie `nin` | nee | ja | nee |
| `nin-type` | `oidc-usersessionmodel-note-mapper` | `nin_type` | sessienotitie `nin_type` | nee | ja | nee |
| `nin-verid` | `oidc-usersessionmodel-note-mapper` | `nin` | sessienotitie `nin.identifier` (alleen Yivi via Ver.iD, ontwikkeling) | nee | ja | nee |
| `inlogmiddel-uit-gebruikersattribuut` | `oidc-usermodel-attribute-mapper` | `inlogmiddel` | gebruikersattribuut `inlogmiddel` | ja | nee | nee |
| `acr-uit-gebruikersattribuut` | `oidc-usermodel-attribute-mapper` | `acr` | gebruikersattribuut `acr` | ja | nee | nee |
| `nin-uit-gebruikersattribuut` | `oidc-usermodel-attribute-mapper` | `nin` | gebruikersattribuut `bsn` | nee | ja | nee |
| `nin-type-vast` | `oidc-hardcoded-claim-mapper` | `nin_type` | vaste waarde `BSN` | nee | ja | nee |

De laatste vier komen uit `inlogmiddel/gebruikersnaam.json` en staan alleen in een realm waarvoor de tenant gebruikersnaam en wachtwoord inschakelt. De
naam zegt waar de waarde vandaan komt: `-uit-gebruikersattribuut` leest het attribuut van de gebruiker, `-vast` heeft een vaste waarde. Geen
enkele mapper zet een claim in het access-token, behalve `audience`.

**Mappers op de identity provider** (`digid`, `yivi`; `yivi-via-verid` alleen in ontwikkeling)

Deze mappers schrijven een sessienotitie of de gebruikersnaam; de kolommen voor de tokens gelden daarom niet (n.v.t.). Welke notitie in welk token
terechtkomt, bepaalt de clientmapper hierboven.

| Koppeling | Naam | Type | Notitie of claim | Waarde | ID-token | Userinfo | Access-token |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `digid`, `yivi` | `sessienotities` | `oidc-user-session-note-idp-mapper` | `acr` en `nin` | de claims `acr` en `nin` uit het ID-token van de IdP, ongewijzigd | n.v.t. | n.v.t. | n.v.t. |
| `digid`, `yivi` | `nin-type` | `hardcoded-user-session-attribute-idp-mapper` | `nin_type` | vaste waarde `BSN` | n.v.t. | n.v.t. | n.v.t. |
| `digid` | `inlogmiddel` | `hardcoded-user-session-attribute-idp-mapper` | `inlogmiddel` | vaste waarde `digid` | n.v.t. | n.v.t. | n.v.t. |
| `yivi` | `inlogmiddel` | `hardcoded-user-session-attribute-idp-mapper` | `inlogmiddel` | vaste waarde `yivi` | n.v.t. | n.v.t. | n.v.t. |
| `digid`, `yivi` | `gebruikersnaam` | `oidc-username-idp-mapper` | gebruikersnaam van de Keycloak-gebruiker | `<alias>.<UUID>` (nooit het BSN) | n.v.t. | n.v.t. | n.v.t. |
| `yivi-via-verid` | `acr` | `hardcoded-user-session-attribute-idp-mapper` | `acr` | vaste waarde `basis` | n.v.t. | n.v.t. | n.v.t. |
| `yivi-via-verid` | `acting` | `oidc-user-session-note-idp-mapper` | `nin.identifier` | de claim `nin.identifier` van Ver.iD | n.v.t. | n.v.t. | n.v.t. |

De vaste waarde staat bij de koppeling omdat één koppeling precies één inlogmiddel is. Een vaste waarde in een clientmapper zou bij elke login van de
client meekomen, ook bij een ander inlogmiddel.

### Claimcontract per versie

De claims die de BFF verwacht, veranderden tussen releases. Een realm dat voor een oudere versie is ingericht, geeft na een upgrade weigeringen.

| Backend-versie | BSN | Soort nummer | `acr` | Opmerking |
| --- | --- | --- | --- | --- |
| 0.2.0 tot en met 0.2.2 | `acting_subject_id` (userinfo), met `s00000000:` bij DigiD | niet gebruikt | per inlogmiddel een eigen waarde: DigiD de SAML-URN's, Yivi de eIDAS-URI's, gebruikersnaam `Basis` | BFF kende per inlogmiddel een eigen tabel |
| 0.2.3 | `nin` (userinfo), kaal of met sectorcode | `nin_type` = `BSN`, verplicht | `basis`, `midden`, `substantieel` of `hoog`, hoofdlettergevoelig | één contract voor elk inlogmiddel ([ADR 0035](../development/adr/0035-claimcontract-tussen-keycloak-en-de-bff.md)) |

Upgraden van 0.2.2 naar 0.2.3 vraagt dus drie wijzigingen in het realm: de claim `acting_subject_id` wordt `nin`, er komt een claim `nin_type`
met waarde `BSN` bij, en de `acr` wordt een van de vier niveaunamen in kleine letters. Zonder die wijzigingen weigert de BFF de login met
`inlogmiddel_onbekend`, `nin_type` of `niveau_onbekend`. Het realm-template van 0.2.3 bevat ze al; een realm dat met de hand is aangepast, niet.

(Bron: de `Inlogbeslisser` in de tags `0.2.2` en `0.2.3`; de rijen vermelden alleen wat daar in de code staat.)

## Koppeling met de backend

De realm-URL (issuer) en de clientsleutel staan per tenant in het tenantbestand (`authenticatie`, zie
[tenantbestand](./tenantbestand-flag-en-secret-store.md)):

```yaml
authenticatie:
    issuer: https://login.gemeente.nl/realms/<realm>
    sleutelBestand: <OIN>/clientsleutel.jwk.json   # relatief aan nl-portal.sleutelmap
    # clientId: nl-portal-backend                  # standaard
    # interneBasisUrl: http://keycloak.keycloak.svc:8080   # optioneel: interne route naar Keycloak
```

De backend zelf krijgt, naast het tenantbestand, deze instellingen (zie ook de [deployment guide](./deployment-guide.md)):

| Variabele | Betekenis |
| --- | --- |
| `KEYCLOAK_BROKER_URL` (`nl-portal.authentication.broker-url`) | Basis-URL van de publieke ID-broker. Een issuer in het tenantbestand moet eronder vallen; een andere issuer weigert het opstarten. |
| `NL_PORTAL_SLEUTELMAP` (`nl-portal.sleutelmap`) | Vaste map met per tenant een map met de OIN als naam, waarin de private clientsleutel staat. |
| `REDIS_*` | De sessieopslag (verplicht voor elke cel): host, poort, gebruiker en wachtwoord van een Redis met ACL en zonder persistentie. |

Aandachtspunten:

* **Issuer.** `issuer` moet teken voor teken gelijk zijn aan de `iss` van het ID-token, zonder slot-slash. In productie is het een
  `https`-URL zonder gebruikersnaam, query of fragment; `http` mag alleen voor een ontwikkeltenant.
* **Interne route.** Bereikt de backend Keycloak intern, zet dan `interneBasisUrl`. Het token-endpoint, de sleutelset en de
  logout-URL volgen daaruit; de issuer blijft het publieke adres. Laat Keycloak de publieke URL in de tokens zetten (`KC_HOSTNAME` op de
  publieke URL en `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`).
* **ID-token.** Het ID-token is ondertekend met RS256 (`defaultSignatureAlgorithm` van het realm, en de client-instelling `id.token.signed.response.alg`); de backend verwacht dat algoritme expliciet en wijst een token met een ander algoritme af. De `PS256` van de clientsleutel is een ander ding: dat is de handtekening van de clientassertion richting Keycloak.
* **Clientsleutel.** RSA van minimaal 3072 bit, JWK met `alg: PS256` en een `kid`; elke tenant heeft een eigen sleutel en de `kid` is uniek
  over alle tenants. Het bestand moet onder `<sleutelmap>/<OIN>/` liggen (symlinks worden opgelost; ontsnapping weigert het opstarten) en is
  alleen leesbaar voor de gebruiker van de backend (0600). Draait de container onder een andere uid dan de eigenaar van het bestand, dan
  kan hij de sleutel niet lezen en start de backend niet: geef het bestand die uid als eigenaar (in de docker-compose gebeurt dat via
  `LOCAL_UID`/`LOCAL_GID`, die `mise run dev:setup` in `docker-compose/.env` zet) of laat de secret store (ESO) het bestand met de juiste
  eigenaar mounten. Verruim de rechten niet naar 0644: bij het opstarten toetst de runtime de rechten, numeriek op uid en gid (niet op naam, want een willekeurige uid heeft geen naam). Toegestaan zijn 0600 en 0400 voor het proces als eigenaar, en 0440 met root als eigenaar en een groep waar het proces lid van is: dat geeft een Kubernetes-secretmount met `fsGroup` (Helm-chart: `tenancy.keysDefaultMode` 288 = 0440, `fsGroup` 1001). Een root-eigen 0400-bestand is onleesbaar voor een proces dat geen root is; gebruik daar dus 0440. Wereld-rechten, groep-schrijf en een vreemde groep weigert de runtime altijd. Is het bestand te ruim, dan weigert de runtime het opstarten voor een tenant buiten de omgevingstype `ontwikkeling`; in ontwikkeling is het een waarschuwing. Op Windows (geen POSIX-rechten) slaat de controle over en zegt dat in de log.
* **Rotatie.** Zie [Clientsleutel roteren](#clientsleutel-roteren).
* **Gebruikersevents blijven uit** (`eventsEnabled: false`): de events bevatten naar verwachting het BSN en het IP-adres (niet getoetst). De backend logt zelf elke
  inlogpoging als securityevent met OIN en actor, zonder BSN. Zie de [loginventaris](../compliance/loginventaris.md) voor het besluit en de voorwaarden om ze aan te zetten.

## Clientsleutel roteren

Elke tenant heeft een eigen sleutelpaar. De backend leest bij het opstarten één privésleutel (`authenticatie.sleutelBestand`); het realm
kent de publieke sleutel(s) van de client `nl-portal-backend` als JWKS en accepteert een clientassertie met een `kid` uit die set. Het
realm-template ondersteunt daarom twee publieke sleutels tegelijk (`scripts/lib/realm.mjs`: "twee tijdens rotatie"), zodat een rotatie
zonder onderbreking kan. Doe het in deze volgorde, per tenant:

1. **Maak een nieuw paar** (RSA van minimaal 3072 bit, `alg: PS256`, `kid` = JWK-thumbprint, uniek over alle tenants). In de secret store doe je dat
   bij voorkeur daar zelf; de helper die de dev-omgeving gebruikt maakt een geldig paar: `mise exec -- node --input-type=module -e "const m = await import('./scripts/lib/clientsleutel.mjs'); const k = m.maakClientSleutel(); console.log(JSON.stringify(k.publiek)); console.error(k.kid)"` (de privésleutel is `k.prive`; schrijf die nooit naar een gedeelde plek).
2. **Publiceer eerst de nieuwe publieke sleutel naast de oude** in de JWKS van de client (de realm-generator neemt een lijst), en laat keycloak-config-cli het
   realm bijwerken. Beide sleutels zijn nu geldig; er verandert nog niets voor de backend.
3. **Zet de nieuwe privésleutel in de secret store**, op hetzelfde pad (`<sleutelmap>/<OIN>/…`), met de bestandsrechten uit de aandachtspunten hierboven.
4. **Herstart de backend rollend** (Helm: verhoog `backend.secretVersion`, zie [Secrets uit Vault via ESO](./kubernetes/how-to-secrets-eso.md#na-een-rotatie)).
   Pods met de oude en de nieuwe sleutel draaien kort naast elkaar; beide worden door Keycloak geaccepteerd.
5. **Controleer** dat een login slaagt en dat er geen weigering van de clientassertie in de Keycloak-log staat.
6. **Verwijder de oude publieke sleutel** uit de JWKS (opnieuw via keycloak-config-cli) en vernietig de oude privésleutel.

Bij een vermoeden van compromittering sla je de wachttijd niet over: stap 2 tot en met 6 snel achter elkaar, en de oude publieke sleutel zo snel mogelijk verwijderen.
De opstartcontrole weigert een dubbele `kid` of dezelfde sleutel bij twee tenants. **Niet beproefd:** er is geen mise-taak voor de rotatie en de procedure is
niet doorlopen op een echte cel (de dev-omgeving genereert bij elke `mise run dev:setup` een nieuw paar). De volgorde volgt uit de code en uit ADR 0022 besluit 9.

## Keycloak upgraden

Keycloak volgt de laatste stabiele release (ADR 0022 besluit 13; minimaal 26.4). Het image is het standaard upstream-image op vaste
versie en digest (ADR 0034), zonder eigen provider. Een upgrade is dus een tagwissel plus de controles hieronder, omdat het realm op de
ingebouwde mappers leunt (ADR 0035). De procedure:

1. **Lees de release notes** van de nieuwe versie, en die van `keycloak-config-cli` (de tool die het realm laadt moet de versie ondersteunen; de huidige pin
   ondersteunt 26.8 formeel nog niet maar werkt, zie de opmerking in `docker-compose/compose.yaml`).
2. **Wijzig versie en digest samen** in de `image`-regel van `docker-compose/compose.yaml` (de enige plek; `scripts/keycloak-image-ref.mjs` leest die).
   Renovate doet dit als één PR in de groep `keycloak`.
3. **Draai de verplichte controles**: `mise run keycloak:realm-baseline`, `mise run keycloak:integration-test` (echte Keycloak met gesimuleerde DigiD en wallet)
   en `mise run keycloak:bff-login-test` (de volledige BFF-keten), en `mise run security:keycloak-vuln-scan`. Dezelfde controles draaien in de CI-job `keycloak`
   en de smoke-stack.
4. **Eerst dev, dan hoger.** Rol het nieuwe image eerst uit op de ontwikkelomgeving en doorloop een login per inlogmiddel voordat het naar een hogere
   omgeving gaat. Een Keycloak-release kan de ingebouwde mappers en daarmee het claimcontract veranderen.
5. **Breekt een release het claimcontract**, of ondersteunt de tool de versie niet, dan weigert de BFF de logins: een ontbrekend of onbekend niveau,
   een ontbrekende `nin_type` of een ongeldig BSN geeft een geweigerde login, geen verkeerd niveau. Wacht op de fix of rol de vorige versie terug.
   **Nooit het betrouwbaarheidsniveau overslaan.** Een beveiligingspatch gaat vóór de tool: zit hij alleen
   in een release die de tool niet ondersteunt, dan worden realm-wijzigingen bevroren of handmatig onder change-procedure doorgevoerd (ADR 0022 besluit 13).
6. **Keycloak-database.** Het image draait met `start` en de databaseopties als omgevingsvariabelen. Keycloak migreert zijn database volgens zijn eigen documentatie zelf bij de eerste start (niet in deze repository getoetst).
   Maak vooraf een back-up van de Keycloak-database. Hoe de platformteams dat doen, valt buiten deze repository.

## Gebruikers en externe identity providers

De BSN's en niveaus komen van de koppeling met de inlogmiddelen, niet uit gebruikersattributen die je met de hand zet. DigiD loopt via
de broker Signicat over OIDC ([ADR 0034](../development/adr/0034-upstream-keycloak-zonder-eigen-image.md)). De koppeling `digid`
(`keycloak/realm-template/inlogmiddel/digid.json`) zet met de ingebouwde mapper `oidc-user-session-note-idp-mapper` de claims `acr` en `nin`
in de sessie, en met een vaste waarde `nin_type` = `BSN`. De `acr` gaat ongewijzigd door; de vertaling van de Signicat-waarden naar de vier niveaunamen ontbreekt (#1285). De BFF toetst de kwalificatie van het BSN zelf; het realm-fragment voor Signicat is
nog niet tegen echt verkeer geverifieerd (#550). Zie [keycloak/README.md](https://github.com/pinkroccade/nl-portal/blob/main/keycloak/README.md)
voor het realm en de tests.

In de ontwikkelomgeving staat naast het testinlogmiddel een DigiD-simulator: een tweede realm `digid-sim` in dezelfde Keycloak (template
`keycloak/realm-template/ontwikkeling/digid-sim.json`, gegenereerd door `mise run dev:setup`). Die simulator gedraagt zich als DigiD via Signicat:
een OIDC-broker met een gedeeld clientgeheim (`KEYCLOAK_DIGID_CLIENT_SECRET`). De koppeling `digid` van het tenantrealm wijst ernaar. De testgebruikers
(met geldig BSN) staan in de [README van `docker-compose/`](https://github.com/pinkroccade/nl-portal/blob/main/docker-compose/README.md#inloggen-met-digid-lokale-simulator);
dev en acceptatie gebruiken DigiD-preproductie, zie de [deployment-guide](./deployment-guide.md#inlogmiddelen-per-omgeving).

In de ontwikkelomgeving staat een testgebruiker `burger` (BSN `999993847`, `inlogmiddel=gebruikersnaam`, `acr=basis`), alleen in het
ontwikkelrealm; het wachtwoordhash staat in `keycloak/realm-template/demo-gebruikers.json`. Een gebruiker `bedrijf` bestaat niet meer.

Een gewone burger heeft geen vertegenwoordigde (`legal_subject_id`). Een lege of blanco waarde telt de BFF niet als vertegenwoordiging
(ADR 0035).

### BSN in de Keycloak-database

Keycloak bewaart bij een gekoppelde (federated) identiteit het BSN in zijn database (`federated_identity`), en zolang de sessie bestaat
ook in de sessie ([ADR 0035](../development/adr/0035-claimcontract-tussen-keycloak-en-de-bff.md): of `broker_user_id` in de database terechtkomt, is niet vastgesteld). Dat was een bekend restrisico ([#797](https://github.com/pinkroccade/nl-portal/issues/797), uit het
[ASVS-verificatierapport](../compliance/asvs-5-verificatierapport-bff.md)). De maatregel is een workflow `bsn-opruimen` per realm die het burgeraccount, en daarmee
de koppeling, na de bewaartermijn verwijdert. De termijn (ISO-8601-duur, standaard `PT24H`, minimaal de
absolute sessieduur) stel je per omgeving in met `KEYCLOAK_BEWAARTERMIJN` (of per realm `KEYCLOAK_BEWAARTERMIJN_<REALM>`) bij `mise run keycloak:workflows`, niet in het tenantbestand; de effectieve maximale bewaartijd is de termijn plus het interval van de achtergrondtaak (standaard 12 uur), dus standaard tot ongeveer 36 uur.
**Productie-eis: persistente gebruikerssessies uit ([#1317](https://github.com/pinkroccade/nl-portal/issues/1317)).** Gemeten op Keycloak 26.8.2 met een DigiD-login via de OIDC-koppeling (Signicat, gesimuleerd): de koppeling bewaart de `sub` van de broker (een UUID), niet het BSN; geen enkele mapper maakt een gebruikersattribuut met het BSN aan; maar de functie `persistent-user-sessions` (standaard aan) schrijft de sessie naar de tabel `offline_user_session`, met de sessienotitie `nin` (het BSN, leesbaar) en het ID-token van de broker (met het BSN in de claim `nin`). Start Keycloak daarom in productie met `--features-disabled=persistent-user-sessions` (of `KC_FEATURES_DISABLED=persistent-user-sessions`); dat is een bouwoptie, dus start het image met `start` (dat bouwt bij het opstarten) of draai `kc.sh build` met dezelfde optie. De sessies staan dan alleen in het geheugen en het BSN staat, gemeten met de gesimuleerde DigiD-broker, nergens in de database (zonder de maatregel faalt dezelfde test op `offline_user_session`). Wat de echte Signicat-koppeling als `sub` levert, is niet vastgesteld ([#550](https://github.com/pinkroccade/nl-portal/issues/550)). Een mapperwijziging was niet nodig: het BSN gaat al alleen via de sessienotitie naar de userinfo. Het gevolg: een herstart van Keycloak beëindigt de SSO-sessies, en in een cluster delen de nodes sessies via het geheugen (Infinispan) in plaats van via de database. Dat raakt de burger weinig: de BFF houdt een eigen sessie in Redis, bewaart geen refreshtoken en beëindigt vóór elke login de Keycloak-sessie. De integratietest `keycloak/integratietest/bsn-opslag.test.mjs` doorzoekt na een login de hele database (ook de JWT's erin) op het BSN en faalt als het er staat.
**Afwijking in acceptatie:** daar mogen persistente sessies aan blijven; het BSN staat dan tot het einde van de sessie in `offline_user_session` (plus de opruimvertraging van Keycloak). Draai acceptatie bij voorkeur gelijk aan productie, zodat dezelfde configuratie getest wordt. Het BSN van de koppeling zelf (`federated_identity`) en het burgeraccount blijven onder de opruimworkflow hieronder.
Onderbouwing: [Bewaartermijn van burgeraccounts in Keycloak](../compliance/verwerkingsregister/bsn-bewaartermijn-onderbouwing.md); invoer voor het
verwerkingsregister en de DPIA van de gemeente: [BSN in Keycloak](../compliance/verwerkingsregister/bsn-in-keycloak.md).

**Uitrolstap voor de beheerder.** keycloak-config-cli 6.5.1 importeert naar verwachting geen workflows (afgeleid uit de versie, niet geprobeerd) en de Helm-chart provisioneert geen realms, dus de workflow komt niet mee met
de realm-import. Draai na elke realm-import (en na elke wijziging van de bewaartermijn) `mise run keycloak:workflows` tegen de draaiende Keycloak
(`KEYCLOAK_URL`, beheerder `admin`, wachtwoord uit `KEYCLOAK_ADMIN_PASSWORD`). Dat zet de workflow in het realm van elke tenant; herhalen is veilig: bestaat de workflow met dezelfde definitie, dan gebeurt er niets; verschilt hij, dan wordt hij bijgewerkt (PUT) zonder de ingeplande verwijderingen te wissen. Een tweede login binnen de termijn schuift de verwijdering niet op. Zonder deze stap staat het BSN onbeperkt in de database. Zonder de mise-taak kan hetzelfde via de admin-API:
`POST /admin/realms/<realm>/workflows` met `application/yaml` (de YAML komt uit `scripts/lib/workflow.mjs`). De dev-omgeving (`mise run dev:setup`) doet deze stap niet zelf.
Beperk daarnaast de toegang tot de beheerconsole en de database. Back-ups van de database vallen niet onder de opruiming.

## Referentieconfiguratie

De docker-compose-omgeving in de monorepo is een volledig werkend voorbeeld:

* `docker-compose/compose.yaml` — Keycloak, Redis (`nl-portal-sessies`) en het configuratieproces `nl-portal-keycloak-config`.
* `docker-compose/imports/tenants/` — het tenantbestand van de demo-tenant De Bosrand, met het `authenticatie`-blok.
* `keycloak/realm-template/` — het realm-template; `mise run dev:setup` genereert er per tenant een realm en een clientsleutelpaar uit.
* `keycloak/README.md` — het image, het realm en de mise-taken van Keycloak.

**Let op bij een bestaande omgeving:** keycloak-config-cli werkt het realm bij, dus een wijziging in het template of de tenantbestanden neem
je over met `mise run dev:setup` en daarna `docker compose run --rm nl-portal-keycloak-config`. Handmatige wijzigingen in een door kcc
beheerd onderdeel worden teruggezet. Voor een geheel verse omgeving: `docker compose down -v` vanuit `docker-compose/` (verwijdert de
volumes van de **hele** demo-stack); wil je alleen Keycloak resetten, verwijder dan gericht het volume van `nl-portal-keycloak-database`.
