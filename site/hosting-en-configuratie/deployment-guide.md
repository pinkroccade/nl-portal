---
description: >-
  Configuratie bij het uitrollen van een bestaande release van de NL Portal
  images naar je eigen omgeving (Azure, AWS of een Kubernetes-cluster). Het gaat
  om de configuratie, niet om het maken van een release.
status: needs-review
---

# Deployment guide

Een versie bestaat al zodra een release is gemaakt; hoe dat gaat staat in [een release maken](../development/workflows/release.md). Deze pagina beschrijft hoe je zo'n release inricht en uitrolt.

De NL Portal images (`ghcr.io/pinkroccade/nl-portal-backend` en `ghcr.io/pinkroccade/nl-portal-frontend`) worden volledig geconfigureerd via environment variabelen. De complete, versie-specifieke referentie met inline documentatie vind je in de monorepo, in de bestanden `docker-compose/imports/backend.env` en `docker-compose/imports/frontend.env`. Raadpleeg altijd het bestand dat hoort bij de release die je deployt.

De backend variabelen volgen de Spring Boot relaxed binding naamconventie: de property `nl-portal.security.endpoints.unsecured` wordt de environment variabele `NLPORTAL_SECURITY_ENDPOINTS_UNSECURED`.

**Let op bij properties met koppeltekens in meerdere delen.** Relaxed binding accepteert twee schrijfwijzen, maar je moet er consequent één aanhouden: vervang *elk* koppelteken door een underscore, óf laat *elk* koppelteken weg. Een mengvorm wordt **stilzwijgend genegeerd** — geen foutmelding, geen waarschuwing, de property houdt gewoon zijn standaardwaarde. Voor `nl-portal.support.ping-endpoint.enabled`:

| Schrijfwijze | Environment variabele | Werkt |
| ------------ | --------------------- | ----- |
| elk koppelteken wordt `_` | `NL_PORTAL_SUPPORT_PING_ENDPOINT_ENABLED` | ja |
| elk koppelteken weggelaten | `NLPORTAL_SUPPORT_PINGENDPOINT_ENABLED` | ja |
| mengvorm | `NLPORTAL_SUPPORT_PING_ENDPOINT_ENABLED` | **nee** |

Bij properties waarvan alleen het voorste deel een koppelteken heeft — zoals `nl-portal.authentication.broker-url` — vallen beide schrijfwijzen samen en speelt dit niet. Gebruik bij voorkeur de variabelen van de app image (zoals `KEYCLOAK_BROKER_URL`), dan loop je hier niet tegenaan.

### Deployen met Helm (Kubernetes)

Voor Kubernetes bestaat een eigen Helm-chart, `nl-portal`, in de map `helm/nl-portal` van de monorepo (epic [#191](https://github.com/pinkroccade/nl-portal/issues/191)).
Een tutorial, how-to's (installeren, secrets, modules, upgraden), de referentie en de uitleg staan in de sectie [Deployen op Kubernetes met Helm](./kubernetes/index.md).

### Backend: modules aanzetten

De functionele modules van de backend (onder andere Zaken API, Catalogi API, Documenten APIs, Open Object, OpenKlant 2, HaalCentraal BRP (`haalcentraal-brp`), Handelsregister (`kvk`), Berichten, Taak, OpenProduct en betalingen (`payment-direct`)) staan per tenant aan of uit met een **permission-flag** `permission.<module>.enabled` in het flagbestand (zie [Feature flags](#feature-flags)). Het meegeleverde flagbestand zet alle modules uit; per module en per tenant staan de flags, hun afhankelijkheden en de vereisten in de [feature flags-referentie](./feature-flags.md).

Een flag alleen is niet genoeg: een module is pas **bruikbaar** als de tenant ook de koppelingen en de configuratie in het tenantbestand heeft.

De virusscan zet je aan met `NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_ENABLED`; zie hieronder.

**Wanneer is ClamAV verplicht?** Alleen voor functionaliteit waarmee documenten worden geüpload, en dat is nu alleen de taakmodule (bijlagen bij een externe taak). Heeft een tenant met `modules.taak` het omgevingstype `productie` of `acceptatie`, dan weigert de backend te starten zonder virusscan (`NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_ENABLED=true` en de host in `NLPORTAL_CONFIG_VIRUSSCAN_CLAMAV_PROPERTIES_HOSTNAME`; in de Helm-chart `backend.modules.clamav`). Een upload zonder bereikbare scanner wordt daar geweigerd met een 503 (`VIRUSSCAN_NIET_BESCHIKBAAR`). Is de scan verplicht, dan telt ClamAV ook mee in de readiness-probe (`clamav`): valt hij weg, dan gaat de pod uit de Service in plaats van dat uploads pas falen (zie [Beheerpoort](./beheer-modulestatus.md#health-probes-redis-en-clamav)). Zonder taakmodule, of in de omgevingstypen `ontwikkeling` en `test`, is ClamAV optioneel.

Elke module die nog niet naar het tenantbestand is gemigreerd heeft daarnaast eigen properties die met hetzelfde patroon worden gezet: `NLPORTAL_CONFIG_<MODULE>_PROPERTIES_<PROPERTY>`. De Zaken API is gemigreerd: zij heeft geen opstartschakelaar meer (alleen de permission-flag `permission.zaken.enabled`), en haar URL, authenticatie en overige gegevens staan per tenant in het [tenantbestand](tenantbestand-flag-en-secret-store.md). Een tenant kan meer dan één zaakbron hebben (een zaaksysteem met eigen koppelingen). Elke bron staat onder `modules.zaken.bronnen`, als map met de sleutel van de bron als naam. Het geheim van een koppeling komt, net als voorheen, uit de secret store, met het OIN van de tenant in de naam (minstens 32 tekens):

```shell
# het geheim van koppelingen.zakenapi uit het tenantbestand, met het OIN van de tenant in de naam (minstens 32 tekens)
NL_PORTAL_GEHEIMEN_00000099000000000001_ZAKEN_SECRET=<secret>
```

```yaml
# <oin>.yaml in de map NL_PORTAL_TENANTS_DIRECTORY
koppelingen:
    zakenapi:
        url: https://openzaak.example.com
        auth:
            type: zgw-jwt
            clientId: nl-portal
            secret: 00000099000000000001.zaken-secret
    catalogiapi:
        url: https://openzaak.example.com
        auth:
            type: zgw-jwt
            clientId: nl-portal
            secret: 00000099000000000001.catalogiapi-secret
modules:
    zaken:
        # Bij meer dan één bron kiest `hoofdbron` de bron voor een verwijzing zonder bron. Weglaten mag alleen bij één bron.
        # hoofdbron: zaken
        bronnen:
            zaken:                                  # de sleutel: kleine letters, cijfers en streepjes, begint met een letter
                label:
                    nl: Zaken                       # verplicht; `en` is optioneel
                zgwVersie: "1.5"                    # verplicht; alleen versies uit de ondersteuningsmatrix, anders start de backend niet
                koppelingen:                        # de NAMEN van koppelingen onder `koppelingen`, geen URL of geheim
                    zaken: zakenapi                 # verplicht
                    catalogi: catalogiapi           # verplicht
                    documenten: documenten-api      # verplicht: een document-API van modules.documenten-api
                    # besluiten: besluitenapi       # optioneel: zonder deze koppeling heeft de bron geen besluiten
                uitgeslotenZaaktypen: []            # UUID's van zaaktypen die nooit uit deze bron komen
                nnpKvkQueryIdentificatoren: false   # bedrijven zoeken als niet-natuurlijk persoon (kvkNummer)
                # bronorganisatie: "051845623"      # optioneel RSIN: zaken met een andere bronorganisatie vallen weg
                # deadline en cacheTtl: optioneel; weglaten geeft de standaard (deadline: die van de koppeling, cacheTtl: 10 minuten)
```

Per bron gelden de volgende regels:

- `koppelingen` noemt alleen namen. Elke genoemde naam moet onder `koppelingen` bestaan; de URL en het geheim staan daar.
- `uitgeslotenZaaktypen` en `nnpKvkQueryIdentificatoren` horen bij die bron. Dezelfde zaaktype-UUID in een andere bron betekent niets.
- `deadline` (hoogstens 30 seconden) en `cacheTtl` (hoogstens een uur) zijn instelbaar; `cacheTtl` bepaalt hoe lang catalogusgegevens (zaaktype, statustype, resultaattype) in het geheugen van de backend blijven (standaard 10 minuten). De cache is vluchtig en per tenant en bron gescheiden; een herstart leegt hem. Het gedrag van `deadline` is nog niet in de backend aangesloten.

**Machtigingsbereik per bron.** Een bereik in `modules.machtigingsbereik.bereiken[]` geeft per bronsleutel de toegestane zaaktype-UUID's in `zaaktypenPerBron` (een map van bronsleutel naar lijst). Dat is deny-by-default: een bron zonder regel levert niets. De hoofdbron gebruikt het veld `zaaktypen`; een andere (lees)bron staat alleen in `zaaktypenPerBron`. Een sleutel die geen bron is in `modules.zaken.bronnen` weigert het opstarten; de melding noemt de OIN en het pad, niet de sleutel of een UUID.

**Let op: de omschakeling is een breuk.** `modules.zakenapi` bestaat niet meer; het blok is vervangen door `modules.zaken` met `bronnen`. Vervang het oude blok in het tenantbestand door de vorm hierboven: `uitgeslotenZaaktypen` en `nnpKvkQueryIdentificatoren` gaan naar `modules.zaken.bronnen.<sleutel>`, en `zgwVersie`, `label` en `koppelingen` komen erbij. Bij één bron mag `hoofdbron` ontbreken. De koppelingsnamen (zoals `koppelingen.zakenapi`) blijven gelijk.

De Catalogi API is ook gemigreerd en heeft per tenant alleen een koppeling (geen `modules.catalogiapi`): `koppelingen.catalogiapi` (auth-type `zgw-jwt`, geheim als `NL_PORTAL_GEHEIMEN_<OIN>_CATALOGIAPI_SECRET`). Staat de module aan en heeft geen enkele tenant die koppeling, dan weigert het opstarten.

**Let op:** de URL van de catalogi-koppeling van een bron (`koppelingen.catalogiapi`, de naam die in `modules.zaken.bronnen.<sleutel>.koppelingen.catalogi` staat) moet gelijk zijn aan de canonieke zaaktype-URL's die de zaakbron opslaat van die bron (het deel vóór `/catalogi/api/v1/zaaktypen/`). Het filter `zaaktype__not_in` voor `modules.zaken.bronnen.<sleutel>.uitgeslotenZaaktypen` bouwt zijn waarden uit die URL. Wijkt de URL af (bijvoorbeeld een interne of gateway-URL), dan filtert de zaakbron niets en corrigeert alleen de nafilter op zaaktype-UUID: een zaak van een uitgesloten zaaktype wordt dan niet getoond, maar het totaal en het aantal pagina's tellen die zaken nog wel mee. Een tenant met uitgesloten zaaktypen heeft deze koppeling ook nodig; zonder faalt de zakenlijst bij de eerste aanvraag.

De Besluiten API is ook gemigreerd en heeft per tenant alleen een koppeling (geen `modules.besluitenapi`): `koppelingen.besluitenapi` (auth-type `zgw-jwt`, geheim als `NL_PORTAL_GEHEIMEN_<OIN>_BESLUITENAPI_SECRET`). Staat de module aan en heeft geen enkele tenant die koppeling, dan weigert het opstarten. Besluiten werkt daarmee in een runtime met meer dan één tenant.

OpenKlant is ook gemigreerd: per tenant een koppeling `koppelingen.openklant` (auth-type `api-key` met `headerNaam: Authorization`, geheim als `NL_PORTAL_GEHEIMEN_<OIN>_OPENKLANT_TOKEN` met de waarde `Token <token>`) en `modules.openklant` met de optionele `digitaleAdressenReferentie` en `klantContactCodeRegister` (`zaak`, `product`). Staat de module aan en heeft geen enkele tenant die configuratie, of een tenant de configuratie zonder de koppeling, dan weigert het opstarten. OpenKlant werkt daarmee in een runtime met meer dan één tenant.

**Let op:** de zaken-functionaliteit (`permission.zaken.enabled`) vereist ook `permission.documentenapis.enabled` en per tenant de koppelingen `zakenapi`, `catalogiapi` en `objectenapi` en `modules.zaken` met minstens één zaakbron. De volledige afhankelijkheden staan in de [feature flags-referentie](./feature-flags.md#afhankelijkheden-tussen-modules).

**Ontbrekende configuratie:** een module die nog niet naar het tenantbestand is gemigreerd controleert zijn verplichte instellingen (URL, `clientId`, `secret` of token) pas bij het eerste gebruik, niet bij het opstarten. Zet je een module aan zonder die instellingen, dan start de backend gewoon op en faalt de eerste aanroep van die module met een foutmelding als `Module 'documentenapis' is not configured: setting 'url' is missing`. Controleer na het aanzetten van een module dus altijd dat een aanroep slaagt; een goede opstart bewijst nog niet dat de configuratie klopt.

Alle module properties, inclusief de optionele, zijn met inline documentatie te vinden in `docker-compose/imports/backend.env` in de monorepo.

### Backend: Keycloak-koppeling en sessies

De backend is zelf de OIDC-client (BFF, [ADR 0022](../development/adr/0022-backend-for-frontend-als-authenticatiepatroon.md)). De issuer, het
sleutelbestand en eventueel een interne route naar Keycloak staan per tenant in het tenantbestand (blok `authenticatie`); zie de
[Keycloak configuratie](./keycloak.md). De backend krijgt daarnaast:

| Variabele | Verplicht | Betekenis |
| --------- | --------- | --------- |
| `KEYCLOAK_BROKER_URL` | ja | Basis-URL van de publieke ID-broker. Elke issuer in de tenantbestanden moet eronder vallen. |
| `NL_PORTAL_SLEUTELMAP` | ja | Vaste map met per tenant een map met de OIN als naam, met daarin de private clientsleutel (`<OIN>/clientsleutel.jwk.json`, 0600, leesbaar voor de gebruiker van de backend). |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_USERNAME`, `REDIS_PASSWORD`, `REDIS_SSL` | ja | De Redis voor de portaalsessies: ACL, geen persistentie, `noeviction`, TLS standaard aan (`REDIS_SSL=false` alleen lokaal; de runtime start niet zonder TLS, zonder `REDIS_HOST` (ook niet met de lokale standaard `localhost`) en zonder `REDIS_PASSWORD` als een tenant het omgevingstype `productie` of `acceptatie` heeft; host en wachtwoord uit `spring.data.redis.url` tellen mee, en de melding noemt geen waarden), één instantie per cel. Valt Redis uit, dan moeten gebruikers opnieuw inloggen en meldt de readiness-probe de pod als niet gereed (liveness blijft `UP`, zie [Beheerpoort](./beheer-modulestatus.md#health-probes-redis-en-clamav)). |
| `NL_PORTAL_AUTHENTICATION_BFF_LOGIN_START_LIMIET_MAXIMUM`, `..._MAXIMUM_PER_TENANT`, `..._VENSTER` | nee | De limiet op login-starts (`/oauth2/authorization/**`): standaard 30 per minuut per tenant en herkomst-IP (daarboven een 429 en een securityevent met reden `limiet`) en 1500 per minuut per tenant (reden `limiet_tenant`; een vangnet tegen veel verschillende IP's, een verzoek boven de IP-limiet telt hier niet mee). Elke start maakt een sleutel in Redis; de limiet houdt een client van het volschrijven van Redis af. Het IP is het meest rechtse adres uit `X-Forwarded-For` (of `Forwarded`) dat niet van een vertrouwde proxy is (`nl-portal.tenancy.trusted-proxies`), en alleen als het verzoek van een vertrouwde proxy komt; anders is het het adres van de verbinding. IPv6 telt per /64. |
| `NL_PORTAL_AUTHENTICATION_BFF_LOGOUT_LIMIET_MAXIMUM`, `..._MAXIMUM_PER_TENANT`, `..._VENSTER` | nee | Dezelfde limiet op het back-channel-logout-endpoint (`/api/public/backchannel-logout`), geteld vóór de validatie van het token: standaard 300 per minuut per tenant en IP en 600 per minuut per tenant; daarboven een 429 en een securityevent. Zo kan een anonieme client de JWKS-ophaal en de validatie niet belasten. |

De backend leidt het token-endpoint nooit af uit een binnenkomend bericht. Heeft de backend een interne route naar Keycloak, zet dan
`authenticatie.interneBasisUrl` in het tenantbestand; de issuer blijft het publieke adres. Laat Keycloak de publieke URL in de tokens zetten,
ook bij een verzoek via het interne adres (`KC_HOSTNAME` op de publieke URL en `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`).

**Redis voor de sessies.** Geef de ACL-gebruiker van de backend alleen de commando's die Spring Session en de eenmalige opslag gebruiken (een allowlist, geen `+@all`), alleen op de sleutels `nlp:*` en `spring:session:*`, zet de `default`-gebruiker uit en bewaar het wachtwoord als SHA-256 (`#<hash>`) in de ACL-regel, niet leesbaar in een bestand: `user nlportal on #<sha256> ~nlp:* ~spring:session:* -@all +hello +auth +ping +info +client|setinfo +client|setname +set +get +getdel +del +incr +expire +pexpire +exists +rename +sadd +spop +hset +hmset +hgetall +hdel` (de compose-stack rendert dit uit `docker-compose/templates/redis/users.acl`; de integratietest `RedisSessieIT` draait de backend ertegen). Een healthcheck zet het wachtwoord in `REDISCLI_AUTH`, niet op de commandoregel. Met `maxmemory-policy noeviction` ruimt Redis niets op als hij vol zit; stel daarom een **alarm op het geheugengebruik** in: waarschuw bij meer dan 70% en alarmeer bij meer dan 85% van `maxmemory` (`used_memory` / `maxmemory` uit `INFO memory`). De backend zet die verhouding zelf als gauge klaar (`nlportal.redis.geheugen.verhouding`, met `.gebruikt` en `.maximum` in bytes; 15 seconden gecachet; zonder `maxmemory` is de verhouding niet beschikbaar en geeft de gauge NaN), dus de alarmregel kan op die gauge of op de Redis-exporter van het platform staan; de alarmregel zelf hoort bij de inrichting van het platform en staat niet in dit project. Een snelle groei duidt op een aanval op de login-start (zie de limiet hierboven) of op een te kleine `maxmemory`.

### Inlogmiddelen per omgeving

Elke omgeving gebruikt een eigen bron voor DigiD. Het tenantbestand zegt welke inlogmiddelen aan staan (`inlogmiddelen`); het Keycloak-realm krijgt per
inlogmiddel een koppeling (`keycloak/realm-template/inlogmiddel/`). Wat erachter hangt verschilt per omgeving:

| Omgeving | DigiD komt van | Opmerking |
| -------- | -------------- | --------- |
| Lokaal (`mise run dev:setup`, compose) | De DigiD-simulator: realm `digid-sim` in dezelfde Keycloak | Alleen `omgevingstype: ontwikkeling`. Testgebruikers en wachtwoorden: [README van `docker-compose/`](https://github.com/pinkroccade/nl-portal/blob/main/docker-compose/README.md#inloggen-met-digid-lokale-simulator). Gebruikersnaam en wachtwoord blijft daarnaast beschikbaar. |
| Dev en acceptatie | **DigiD-preproductie** | Geen simulator. De koppeling wijst naar de preproductie-IdP van DigiD (aansluiting via Logius) met een vastgepind `signingCertificate`; de metadata-URL is niet toegestaan en een niet-https-koppeling buiten ontwikkeling wordt geweigerd. Gebruikersnaam en wachtwoord (testinlogmiddel) mag in acceptatie wel, niet in productie. |
| Productie | DigiD (productie) | Minimaal niveau Substantieel, alleen `https`, geen testinlogmiddel. |

De simulator mag nooit buiten ontwikkeling draaien: de realm-generator (`scripts/lib/digid-sim.mjs`) weigert elk ander omgevingstype, en de mappers
eisen buiten ontwikkeling de `NameQualifier` van het BSN. De werkelijke waarden van DigiD-preproductie (`singleSignOnServiceUrl`, `idpEntityId`, certificaat, `Format` van de `NameID`)
zijn niet tegen echt verkeer geverifieerd (zie [keycloak/README.md](https://github.com/pinkroccade/nl-portal/blob/main/keycloak/README.md), ticket #550). DigiD Machtigen weigert de BFF nog.

### Open Formulieren: SSO en single logout (DigiD Eenmalig inloggen)

Open Formulieren van de gemeente logt in bij dezelfde Keycloak-realm als het portaal, zodat een burger die in het portaal is ingelogd stil is ingelogd in Open Formulieren
en andersom, en uitloggen in de één de realm-sessie en daarmee de ander beëindigt (back-channel logout). Dit zijn de [aansluitvoorwaarden DigiD Eenmalig inloggen](https://www.logius.nl/onze-dienstverlening/toegang/digid/documentatie/aansluitvoorwaarden-digid-eenmalig-inloggen);
de nummers hieronder zijn die van het document van Logius en niet door ons tegen de actuele versie gecontroleerd.

**Wat het realm doet.** Het template-fragment `keycloak/realm-template/applicatie/open-formulieren.json` voegt de client `open-formulieren` toe als de realm-generator (sub)domeinen voor Open Formulieren krijgt
(`genereerRealm({ openFormulieren: { domeinen: [...] } })`): vertrouwelijk, authorization code met PKCE S256, geen directe grants, exacte redirect-URI's per domein
(`https://<domein>/auth/oidc/callback`, met en zonder slotstreep), back-channel-logout-URL met `backchannel.logout.session.required` en geen wildcards. De client gebruikt dezelfde vaste IdP-aliassen als het portaal
(`digid`, `yivi`, ...): Open Formulieren houdt eigen keuzeknoppen en stuurt de gekozen alias als `kc_idp_hint`. De baseline-controle (`mise run keycloak:realm-baseline`, ook periodiek op de draaiende omgeving) faalt als de client
publiek is, PKCE mist, de back-channel-logout of de sessieplicht ontbreekt of een redirect-URI een wildcard heeft. Het tenantbestand-schema kent nog geen veld voor de domeinen van Open Formulieren: de
realm-generator krijgt ze als parameter en `dev:setup` geeft ze niet mee (Open Formulieren zit niet in de lokale compose).

**Instelling in Open Formulieren (door de beheerder van Open Formulieren).** Per tenant onder *OpenID Connect*, voor het inlogtype DigiD:

| Instelling | Waarde |
|---|---|
| Client-id | `open-formulieren` |
| Client-secret | Uit het secret-beheer; in Keycloak via kcc-substitutie `KEYCLOAK_OPEN_FORMULIEREN_CLIENT_SECRET`. Nooit in een bestand in Git of in een chat. |
| Issuer / OIDC-discovery | `<brokerUrl>/realms/<realm van de gemeente>` (dezelfde Keycloak en realm als het portaal) |
| Redirect-URI | `https://<domein van Open Formulieren>/auth/oidc/callback` (Open Forms 4.x; oudere versies hadden per plugin een eigen pad, zie de [documentatie van Open Forms](https://open-forms.readthedocs.io/en/stable/configuration/authentication/oidc_digid.html)) |
| PKCE | Aan, methode S256 |
| Scopes | `openid`; het BSN staat als claim `bsn` in userinfo (zet de claim-instelling van Open Formulieren daarop) |
| `kc_idp_hint` | De vaste alias van het inlogmiddel dat de knop vertegenwoordigt: `digid`, `digid-machtigen`, `yivi`, `eherkenning`, `gebruikersnaam` (alleen buiten productie) |
| Back-channel logout | Het endpoint van Open Formulieren dat het logout-token van Keycloak aanneemt (`sid` en `iss` controleren); registreer het in Keycloak als `backchannel.logout.url` |

**Niet geverifieerd:** het back-channel-logoutpad van Open Formulieren (de generator gebruikt `/auth/oidc/backchannel-logout/` als afspraak) en of Open Formulieren back-channel logout van Keycloak in het
standaardpakket ondersteunt; stem dat af met de beheerder van Open Formulieren en pas `OPEN_FORMULIEREN_BACKCHANNEL_LOGOUT_PAD` in `scripts/lib/realm.mjs` aan. Zonder werkend endpoint blijft de sessie in Open Formulieren staan en voldoet de koppeling niet aan single logout.

**Acties voor de gemeente of de hostingpartij.** Dit zijn geen codewijzigingen; zonder deze stappen mag de koppeling niet live.

| Nummer | Voorwaarde van Logius | Actie |
|---|---|---|
| T6 | Beide applicaties staan op (sub)domeinen van de gemeente | De gemeente zet het portaal en Open Formulieren op domeinen of subdomeinen van de gemeente (bijvoorbeeld `mijn.<gemeente>.nl` en `formulieren.<gemeente>.nl`) en levert die aan voor het tenantbestand en de client in Keycloak. Een domein van de leverancier is niet toegestaan. |
| T10 | SSO-idle ten hoogste 15 minuten | Al afgedwongen: de realm-generator en de baseline-controle weigeren een `ssoSessionIdleTimeout` boven 900 seconden zodra DigiD aan staat. Wijzig dit niet in de beheerconsole. |
| 4.4 | Melding van de webdiensten bij Logius | De gemeente meldt de webdiensten (het portaal en Open Formulieren, met hun domeinen) bij Logius voordat ze live gaan, en meldt wijzigingen. |
| 3.7 | Schriftelijke toestemming bij hosting door een leverancier | Laat de gemeente DigiD-gekoppelde diensten hosten door een leverancier (de hostingpartij), dan legt de gemeente de schriftelijke toestemming van Logius vast en bewaart die. |

### Sessiesleutel van de cel

De backend versleutelt de identiteit (met het BSN) in de Redis-sessie met AES-256-GCM (ADR 0022, #796). Er is één sleutel per cel: alle replica's en tenants van de cel delen hem; het sessie-ID en de OIN van de tenant
zijn aan de versleutelde waarde gebonden. De sleutel hoort in de secret store en komt als omgevingsvariabele in de backend; hij staat nooit in een tenantbestand, in values of in een image.
Buiten ontwikkeling start de backend niet zonder sleutel; een ongeldige sleutel (geen base64 of geen 32 byte) weigert het opstarten altijd. Alleen als alle tenants `ONTWIKKELING` zijn, gebruikt de backend een willekeurige sleutel per proces:
sessies overleven dan geen herstart en zijn niet te delen tussen replica's.

**Aanmaken.** Genereer 32 willekeurige bytes, base64-gecodeerd, met een tool van het platform (bijvoorbeeld `openssl rand -base64 32`), en zet de waarde in de secret store. Toon of log hem nergens.

| Vorm | Variabelen | Gebruik |
|---|---|---|
| Enkele sleutel | `NL_PORTAL_AUTHENTICATION_BFF_SESSIE_SLEUTEL=<base64, 32 byte>` | Versie 1, actief. Voldoende zolang je niet roteert. |
| Sleutelring | `NL_PORTAL_AUTHENTICATION_BFF_SESSIE_SLEUTELS_<n>_VERSIE` (1-255), `..._<n>_SLEUTEL`, `..._<n>_ACTIEF` (`true` voor precies één) | Voor rotatie. `n` telt vanaf 0. Niet samen met de enkele sleutel: beide vormen tegelijk is een opstartfout. |

In Kubernetes zet je ze als keys in het Secret van `backend.existingSecret` (zie [referentie-secret-keys](./kubernetes/referentie-secret-keys.md)); het hele Secret staat als omgeving in de container.

**Roteren, in twee uitrolrondes.** Een replica die de nieuwe versie nog niet kent, ziet een sessie met die versie als geen sessie en logt de burger uit. Daarom eerst verspreiden, dan activeren:

1. Voeg de nieuwe sleutel toe met een nieuwe versie (bijvoorbeeld 2) en `ACTIEF=false`; de oude blijft actief. Rol uit over alle replica's en wacht tot alle pods zijn vervangen. (Ga je van de enkele sleutel naar de ring, zet dan de bestaande waarde met dezelfde bytes als versie 1 in de lijst; anders vervallen de bestaande sessies.)
2. Zet versie 2 op `ACTIEF=true` en de oude op `false`; rol uit. Nieuwe sessies krijgen versie 2, bestaande sessies met versie 1 blijven leesbaar.
3. Verwijder de oude sleutel pas na de absolute sessieduur van 8 uur, bij voorkeur na minimaal 24 uur. Eerder vervallen de sessies die er nog mee zijn versleuteld.

Na een gelekte sleutel sla je de wachttijd over: verwijder de oude sleutel direct; de sessies erop vervallen en de burgers loggen opnieuw in.

**Eerste uitrol (eenmalig opnieuw inloggen).** Sessies die vóór deze wijziging in Redis zijn gezet, staan leesbaar opgeslagen en worden niet meer geaccepteerd. Burgers die op het moment van de uitrol zijn ingelogd, moeten eenmalig opnieuw inloggen.
Plan de uitrol buiten piekuren en meld het vooraf. Er is geen migratie van oude sessies.

Het frontend-image heeft geen identity-instellingen meer. De reverse proxy (nginx in het image, of de ingress) moet `/graphql`, `/api`,
`/oauth2`, `/login` en `/logout` naar de backend sturen en de `Host`-header van de browser doorgeven: de host bepaalt de tenant.

### Backend: CORS

De backend staat standaard geen cross-origin verzoeken toe. Zonder configuratie stuurt hij geen CORS-headers (`Access-Control-Allow-Origin`) mee, waardoor de browser cross-origin antwoorden blokkeert. Dat is voldoende als de frontend en de backend via dezelfde host worden bediend, bijvoorbeeld achter een reverse proxy die beide onder één origin publiceert.

Draait de frontend op een andere origin, dan sta je die expliciet toe per omgeving via `nl-portal.security.cors`:

```properties
NLPORTAL_SECURITY_CORS_0_PATH=/**
NLPORTAL_SECURITY_CORS_0_CONFIG_ALLOWEDORIGINS=https://portal.example.nl
NLPORTAL_SECURITY_CORS_0_CONFIG_ALLOWEDMETHODS=GET,POST,OPTIONS
NLPORTAL_SECURITY_CORS_0_CONFIG_ALLOWEDHEADERS=*
```

Meerdere origins zet je komma-gescheiden in `ALLOWEDORIGINS`. Gebruik `*` voor origins alleen voor lokale ontwikkeling.

**ASVS:** de aanpak volgt het streefniveau uit [security](../development/workflows/security.md) (ASVS Level 2): een deployment vertrouwt standaard geen enkele vreemde origin en origins staan alleen aan als je ze expliciet instelt. Een toetsing per ASVS-eis is nog niet uitgevoerd.

### Frontend features

De frontend haalt zijn feature-toggles en -eigenschappen op via `GET /api/public/frontend`, gevuld vanuit `nl-portal.frontend.properties` en de feature flags op de backend. Eigenschappen volgen de relaxed-binding naamconventie.

- Toggles: alle toggles (`messageCountEnabled`, `overviewIntroEnabled`, ...) komen uit feature flags `ops.frontend.*` (zie [Feature flags](#feature-flags) en de [feature flags-referentie](./feature-flags.md).
- `nl-portal.frontend.properties.*` — waarden, zoals `messageCountPollingInterval`, `overviewCurrentCasesPreviewLength`, `overviewCurrentTasksPreviewLength`, `themeClass`, de `overviewMaintenanceAlert{Title,Text}{Nl,En}` teksten en de BRP/adres-URL's.

De onderhoudsmelding op de overzichtspagina zet je aan met de flag `ops.frontend.overview-maintenance-alert` en de teksten:

```shell
NLPORTAL_FRONTEND_PROPERTIES_OVERVIEWMAINTENANCEALERTTITLENL=Onderhoud
NLPORTAL_FRONTEND_PROPERTIES_OVERVIEWMAINTENANCEALERTTEXTNL=Deze omgeving is tijdelijk in onderhoud.
```

### Feature flags

NL Portal stuurt gedrag aan met feature flags, geëvalueerd via de open standaard
[OpenFeature](https://openfeature.dev). **Je hoeft niets in te richten om te starten**: zonder aparte
instelling gebruikt NL Portal een meegeleverd flagbestand, en de standaardwaarden daarin zijn bedoeld
als veilige startpositie. Je wijzigt flags door een eigen flagbestand aan te wijzen.

**Eigen flagbestand gebruiken**

| Property | Omgevingsvariabele | Betekenis |
|---|---|---|
| `nl-portal.feature-flags.file` | `NLPORTAL_FEATUREFLAGS_FILE` | Pad naar je eigen flagbestand. Zonder deze instelling wordt het meegeleverde bestand gebruikt. |
| `nl-portal.feature-flags.poll-interval-ms` | `NLPORTAL_FEATUREFLAGS_POLLINTERVALMS` | Hoe vaak het bestand op wijzigingen wordt gecontroleerd (standaard 5000). Reken hier niet op: een flagwijziging rol je uit met een rolling update. |
| `nl-portal.feature-flags.init-timeout-ms` | `NLPORTAL_FEATUREFLAGS_INITTIMEOUTMS` | Hoe lang de flagd-provider mag doen over zijn start, in milliseconden. Zonder deze instelling geldt de standaard van de provider; verhoog hem op een trage of zwaar belaste machine. |

Het bestand heeft het [flagd-formaat](https://flagd.dev/reference/flag-definitions/). Het meegeleverde
bestand is het uitgangspunt: kopieer het uit de broncode van NL Portal
(`backend/core/src/main/resources/feature-flags/default.flagd.json`) en pas het aan. Een flag aanzetten:

```json
{
  "$schema": "https://flagd.dev/schema/v0/flags.json",
  "flags": {
    "ops.frontend.message-count": {
      "state": "ENABLED",
      "variants": { "on": true, "off": false },
      "defaultVariant": "on"
    }
  }
}
```

Op Kubernetes mount je het bestand uit een ConfigMap (zonder `subPath`) en zet je `NLPORTAL_FEATUREFLAGS_FILE` op het
gemounte pad. De Helm-chart doet dat voor je, met een checksum-annotatie en een testplan voor devops:
[feature flags per tenant in Kubernetes](./kubernetes/how-to-feature-flags.md). Een flag die ontbreekt in je bestand valt terug op de standaardwaarde in de code, en een
flag voor toegang (permission) valt bij twijfel altijd terug op uit. Een wijziging van het flagbestand rol je uit met een
rolling update (zet een checksum van de ConfigMap als annotatie op de Deployment, zodat pods herstarten);
NL Portal belooft geen live herladen.

**Evaluatiecontext en targeting**

Elke flag wordt per request geëvalueerd met een evaluatiecontext. Daarmee kun je in je flagbestand
[targetingregels](https://flagd.dev/reference/flag-definitions/#targeting-rules) schrijven op deze
attributen:

| Attribuut | Inhoud |
|---|---|
| `tenant` | De OIN van de tenant van het request, uit de tenantresolutie (de host van het request). Zonder tenant wordt er niet geëvalueerd. |
| `environment` | De omgeving (`nl-portal.feature-flags.context.environment`); ontbreekt als die niet is ingesteld. |
| `userType` | Soort ingelogde gebruiker: `bsn`, `kvk` of `uid`; ontbreekt bij een anoniem request. |

De context bevat nooit persoonsgegevens zoals BSN, KVK-nummer of naam, en geen gebruikers-id (geen `targetingKey`): flags beslissen per tenant, niet per burger ([ADR 0020](../development/adr/0020-levenscyclus-feature-flags-en-privacy-evaluatiecontext.md)).

| Property | Omgevingsvariabele | Betekenis |
|---|---|---|
| `nl-portal.feature-flags.context.environment` | `NLPORTAL_FEATUREFLAGS_CONTEXT_ENVIRONMENT` | Naam van de omgeving, bijvoorbeeld `test` of `productie`. |

Een flag die alleen voor één tenant aan staat:

```json
"ops.frontend.message-count": {
  "state": "ENABLED",
  "variants": { "on": true, "off": false },
  "defaultVariant": "off",
  "targeting": { "if": [{ "==": [{ "var": "tenant" }, "00000099000000000001"] }, "on", "off"] }
}
```

**Beschikbare flags**

Per flag naam, type, standaard en effect staan in de [feature flags-referentie](./feature-flags.md), 

Een andere OpenFeature-provider (bijvoorbeeld een flag-server) sluit je aan door in een eigen
Spring-configuratie een bean van het type `FeatureProvider` te registreren; die vervangt dan het
flagbestand.

Zie [Eigen vormgeving](../gebruik-en-inrichting/eigen-vormgeving.md) voor `themeClass` en theming.

Zie de [Keycloak configuratie](./keycloak.md) pagina voor het instellen van de bijbehorende clients in Keycloak.
