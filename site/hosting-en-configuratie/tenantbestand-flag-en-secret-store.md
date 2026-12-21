---
description: Welke instelling waar hoort bij een gedeelde runtime, met de eisen per omgevingstype, de YAML-subset en de validator voor het tenantbestand.
---

# Tenantbestand, flag en secret store

> **Gebouwd, inrichting van cellen en gitops nog niet.** De runtime leest het tenantbestand, valideert het bij het opstarten en
> in CI, en bedient meerdere tenants (ADR 0021). De uitrol met cellen, gitops en External Secrets Operator is platforminrichting
> buiten deze repository. Hoe de rest van de configuratie werkt, staat in de [Deployment guide](./deployment-guide.md).

Als NL Portal als gedeelde dienst voor meerdere gemeenten (tenants) draait, staat de inrichting van een
tenant op drie verschillende plekken. Elke plek heeft een eigen soort inhoud en een eigen wijzigingsroute.
Het onderscheid is bewust: zo weet je altijd waar je een wijziging doet en wat die kost.

## De drie lagen

| | Tenantbestand | Flag | Secret store |
|---|---|---|---|
| **Wat staat erin** | Domeinen, token-issuer, URL's van koppelingen, thema, de cel waarin de tenant draait, en *verwijzingen* naar secrets (op naam) | Alleen aan of uit per module, per tenant | De secrets zelf: client secrets, API-sleutels, sleutelmateriaal |
| **Wat staat er nooit in** | Secrets en tokens | URL's, credentials, tenantconfiguratie, beveiligingsbesluiten | Niets anders dan secrets |
| **Waar leeft het** | Git, één bestand per tenant per omgeving | Het flagbestand (OpenFeature/flagd) | De secret store, ontsloten via External Secrets Operator |
| **Hoe wijzig je het** | Pull request, daarna uitrol door de gitops-tooling | Het flagbestand aanpassen | Roteren in de secret store |
| **Wanneer werkt het** | Na een rolling restart | Na een rolling restart ([ADR 0014](../development/adr/0014-feature-flags-via-openfeature.md), punt 7) | Na een rolling restart |

Een wijziging in het tenantbestand of de secrets herstart alleen de cel van die tenant, nooit de hele
dienst. Er is geen hot reload en er is geen Configuration Panel meer.

## Wat doe je waar

- **Een koppeling instellen of wijzigen** (bijvoorbeeld de URL van de Zaken API): in het tenantbestand.
  Dit kost een rolling restart van de cel.
- **Het thema, logo, de footerlinks of de domeinnaam wijzigen**: in het tenantbestand, ook via een rolling restart.
  Zie [Eigen vormgeving](../gebruik-en-inrichting/eigen-vormgeving.md) voor de ontwerpkant.
- **Een secret toevoegen of roteren** (bijvoorbeeld het client secret van een koppeling): in de secret store.
  Het tenantbestand verwijst alleen naar de naam. De nieuwe waarde komt na een rolling restart van de cel in
  gebruik.
- **Een module voor een tenant aan- of uitzetten**: met de flag van die module. Ook dit landt via een rolling restart van de eigen cel. Een module
  is alleen bruikbaar als de configuratie in het tenantbestand aanwezig is **én** de flag aanstaat. Een flag
  zonder configuratie doet niets (CI waarschuwt hiervoor).
- **Een module uitschakelen voor één tenant**: de flag van die tenant uitzetten. Dat is een rolling restart van
  alleen zijn cel; een noodrem zonder herstart bestaat niet (ADR 0014 punt 7).

## Een module uitrollen in twee stappen

1. Zet de configuratie van de module in het tenantbestand en rol uit via een rolling restart. De module blijft
   uit, want de flag staat nog uit. Zo zie je fouten voordat een burger iets merkt (een onvolledige tenant
   start niet, en de oude pods blijven draaien).
2. Zet de flag voor die tenant aan, opnieuw via een rolling restart van de cel.

## Waarom geen URL of secret in een flag

Een flag-systeem is bedoeld voor schakelaars. Een URL is zonder secret niet bruikbaar en secrets horen
nooit in een flag-systeem. Daarom bevat een flag alleen aan of uit. Ook flagwijzigingen landen via een
rolling restart van de eigen cel; er is geen uitzondering op "elke wijziging is een rolling restart". Het
flagbestand wordt wel periodiek herladen, maar het ontwerp rekent daar niet op.

## Wat al werkt: het tenantbestand voor tenantresolutie

Sinds epic #499 (stap 2) leest de runtime een map met tenantbestanden: `base.yaml` (de gedeelde basis van de
omgeving, optioneel) en per tenant `<oin>.yaml`, dat de basis overschrijft. De map staat in
`NL_PORTAL_TENANTS_DIRECTORY` en is verplicht; `docker-compose/imports/tenants` bevat de demo-tenant *De Bosrand*.

De clientsleutel van de login (`authenticatie.sleutelBestand`) staat onder de vaste sleutelmap `nl-portal.sleutelmap` (`NL_PORTAL_SLEUTELMAP`, verplicht), in een map met de OIN van de tenant als naam; het pad in het tenantbestand is relatief aan de sleutelmap. De runtime start niet als het bestand ontbreekt, geen bruikbare sleutel is (privé RSA, minstens 3072 bit, `alg: PS256`, met `kid`), na het oplossen van symlinks buiten `<sleutelmap>/<oin>/` ligt, of als twee tenants dezelfde `kid` of sleutel delen. De validator-CLI toetst het pad altijd en met `--sleutelmap=<map>` ook het bestand zelf.

```yaml
oin: "00000099000000000001"   # altijd tussen aanhalingstekens
naam: Gemeente De Bosrand
gemeentecode: "0518"        # optioneel: de viercijferige CBS-code als tekst, altijd tussen aanhalingstekens (een waarde die YAML als getal leest wordt geweigerd); verplicht voor een module die erom vraagt (afval); nooit in base.yaml
omgevingstype: ontwikkeling   # productie | acceptatie | test | ontwikkeling (mag in base.yaml)
domeinen: [localhost]
thema:
    titel: Mijn De Bosrand
    logo: /api/public/tenant-assets/logo.svg      # optioneel; een bestand uit de assetmap, of een data:-URI; als theme.logo naar de frontend
    favicon: /api/public/tenant-assets/favicon.png   # optioneel; een bestand uit de assetmap of een data:-URI; als theme.favicon; zonder waarde houdt het tabblad de standaardfavicon
    stijl: ":root { --nlportal-header-bar-background-color: #03801f; }"   # optioneel; CSS met design tokens, als theme.style
    footer:                   # optioneel; vaste sleutels, alleen een URL per sleutel, als theme.footer
        privacy: https://gemeente.example/privacy
        telefoon: "tel:+31701234567"
inlogmiddelen: [gebruikersnaam]   # digid | digid-machtigen | yivi | eherkenning | gebruikersnaam (gebruikersnaam niet in productie)
minimumNiveau: substantieel   # basis | midden | substantieel | hoog (standaard substantieel)
sessie:
    inactiviteit: PT15M       # hoogstens 15 minuten
    absoluut: PT8H            # hoogstens 8 uur
```

`thema.footer` heeft de sleutels `privacy`, `voorwaarden`, `proclaimer`, `toegankelijkheid`, `cookies`, `vacatures`, `pers`, `telefoon` en `contactformulier`.
Elke juridische link is een `https://`-URL zonder spaties; `telefoon` is een `tel:`-link. Een andere waarde weigert het laden van het tenantbestand (code `ONGELDIGE_WAARDE`, pad `thema.footer.<sleutel>`).
Een niet ingestelde sleutel wordt niet getoond. Het label komt uit de vertalingen van de frontend. Zie [Eigen vormgeving](../gebruik-en-inrichting/eigen-vormgeving.md#footerlinks) voor de volledige lijst en de respons.

### Assetmap

`nl-portal.assetmap` (`NL_PORTAL_ASSETMAP`, optioneel) is een vaste basismap met per tenant een submap met de OIN als naam, net als de sleutelmap. `thema.logo` en `thema.favicon` verwijzen naar een bestand daarin met `/api/public/tenant-assets/<bestandsnaam>`, bijvoorbeeld `<assetmap>/<oin>/logo.svg`. Een `data:`-URI of een andere waarde blijft werken zoals voorheen. Leeg betekent: geen assets.

Toegestaan zijn PNG, JPEG (`.jpg`, `.jpeg`), WebP en SVG, tot 256 KiB (262144 bytes). De bestandsnaam is `[A-Za-z0-9][A-Za-z0-9._-]*`, zonder `..` en zonder padscheiders. De inhoud moet bij de extensie passen. Het echte pad (symlinks opgelost) moet onder de map van de eigen tenant liggen; een symlink binnen die map mag, zoals een ConfigMap-mount die gebruikt.

Een SVG wordt alleen toegelaten als hij goed gevormde XML is, zonder DOCTYPE, entiteiten of processing instructions, met een SVG-wortel en alleen SVG-elementen. Scripts, `foreignObject`, `iframe`, `embed`, `object`, event handlers (`on*`), `javascript:`, `@import`, CSS-escapes in stijlen en animatie van `href` worden geweigerd. `href`, `xlink:href` en `url()` mogen alleen naar `#id` in hetzelfde bestand verwijzen.

Bij het opstarten controleert de loader elk bestand dat `thema.logo` of `thema.favicon` noemt. Een ontbrekend bestand geeft de foutcode `ASSET_ONTBREEKT`; een ongeldig of te groot bestand geeft `ASSET_ONGELDIG`. De backend start dan niet. De melding noemt de OIN en het veld, nooit het pad. Zonder assetmap (bijvoorbeeld de validator zonder `--assetmap`) toetst de loader alleen naam en type.

Het endpoint `GET /api/public/tenant-assets/{naam}` kiest de tenant uit de `Host` en serveert alleen het bestand dat het thema van die tenant noemt. Elk ander bestand, ook een bestand van een andere tenant, geeft een 404 zonder reden. Het bestand wordt per verzoek gelezen met dezelfde controle: een gewijzigde inhoud geldt direct na de synchronisatie van de ConfigMap. Een andere bestandsnaam in `thema.logo` is een wijziging in het tenantbestand en vraagt een rolling restart. De response heeft het juiste content-type, `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; sandbox`, een ETag en `Cache-Control: no-cache`. Voor de risico's en bewijzen zie het [threat model tenant-assets](../architectuur/integraties/tenant-assets-threat-model.md).

**Wat het omgevingstype verplicht.** `acceptatie` en `productie` stellen dezelfde eisen; `test` en `ontwikkeling` niet. De runtime
weigert te starten (of het tenantbestand te laden) als een tenant ze niet haalt. Een tenant in `base.yaml` telt mee voor elke tenant
die de basis erft.

| Eis | `acceptatie` | `productie` | Voorwaarde |
|---|---|---|---|
| Redis: TLS aan, geen lokale host, wachtwoord gezet (`REDIS_SSL`, `REDIS_HOST`, `REDIS_PASSWORD`) | verplicht | verplicht | altijd; de TLS-eis kan bewust uit, zie hieronder |
| ClamAV-virusscan geconfigureerd en bereikbaar | verplicht | verplicht | alleen voor een tenant met `modules.taak` **en** de flag `permission.taak.enabled` aan voor die tenant (de taakmodule is de enige die documenten uploadt); zonder die module of met de flag uit is er geen eis |
| `koppelingen.*.url` en `auth.tokenUrl` zijn https | verplicht | verplicht | altijd |
| `authenticatie.issuer` en `interneBasisUrl` zijn https | verplicht | verplicht | ook voor `test` |
| Sessiesleutel (`nl-portal.authentication.bff.sessie-sleutel`) gezet | verplicht | verplicht | ook voor `test`; alleen als alle tenants `ontwikkeling` zijn mag hij ontbreken |
| Rechtencontrole op clientsleutelbestanden | hard | hard | ook voor `test` |
| Inlogmiddel `gebruikersnaam` verboden en `minimumNiveau` minstens `substantieel` | toegestaan | verplicht | alleen `productie` |

**Redis zonder TLS toestaan.** De sessies met de identiteit lopen over de Redis-verbinding, dus TLS is standaard verplicht. Is het verkeer naar Redis binnen
het cluster op een andere manier afgeschermd (bijvoorbeeld een NetworkPolicy, een mesh met mTLS of Redis op een eigen, afgeschermd netwerk), dan kun je alleen de
TLS-eis uitzetten met `nl-portal.redis.tls-verplicht=false` (`NLPORTAL_REDIS_TLS_VERPLICHT=false`). In de chart zet je hem via `backend.extraEnv`.
Alleen een expliciet `false` telt. Een echte Redis-host en een wachtwoord blijven verplicht, en de backend logt bij elke start een waarschuwing.
Leg de maatregelen die TLS vervangen vast in je cel-documentatie: de runtime kan ze niet controleren.

Een flag werkt hier als voorwaarde: zet je `permission.taak.enabled` voor een tenant uit, dan vervalt de ClamAV-eis voor die tenant,
ook al staat `modules.taak` nog in het tenantbestand. Zet je hem later aan, dan weigert de volgende start zonder virusscan. Zonder
beschikbare flagbron telt de module als aan.

**Inlogmiddelen.** `inlogmiddelen` is de enige bron voor wat een tenant aanbiedt: de backend staat alleen deze middelen toe bij het
starten en afronden van een login, en de frontend toont alleen deze middelen. Elke waarde is ook de IdP-alias bij Keycloak, voor alle
tenants gelijk. `digid-machtigen`, `yivi` en `eherkenning` staan in het register maar de backend weigert een login ermee tot hun eigen ticket (#492, #494); `eidas` volgt met eHerkenning. Een onbekende waarde (bijvoorbeeld `wallet` of `test`, de oude namen van `yivi` en `gebruikersnaam`) weigert het opstarten.
`gebruikersnaam` (het standaardformulier van Keycloak) is niet toegestaan in productie. Met `digid` of `digid-machtigen` aan geldt
dezelfde sessiegrens als voor elke tenant: `sessie.inactiviteit` is positief en hoogstens 15 minuten (DigiD-eis T10); een langere of
nul-waarde weigert het opstarten, en de backend beëindigt de sessie na die tijd. De waarschuwing en uitlog in de browser volgen
`AUTO_IDLE_SESSION_LOGOUT` van de frontend; zet die niet uit voor een tenant met DigiD.

De tenant volgt uit de host van het request (kleine letters, zonder poort en trailing dot, exact tegen
`domeinen`). `Forwarded` en `X-Forwarded-Host` tellen alleen van de adressen in `NL_PORTAL_TRUSTED_PROXIES` (de
ingress); van elk ander adres telt alleen de `Host`-header. Een onbekende host krijgt een kale 404.

Het adres van de nginx-sidecar van de frontend (`127.0.0.1`/`::1`) hoort **nooit** in `NL_PORTAL_TRUSTED_PROXIES`: de sidecar
stuurt de `Host`-header van de browser door en overschrijft `X-Forwarded-Host` met diezelfde waarde en `Forwarded` met een lege
waarde, maar vertrouwt de ingress ervoor niet. Zet alleen het adres of blok van de ingress zelf in de lijst. De sidecar meldt
`Strict-Transport-Security` alleen als de ingress `X-Forwarded-Proto: https` meegeeft. De CSP heeft bewust geen `form-action`:
Chromium toetst die ook op de redirect na de uitlog-POST naar Keycloak, en de broker-URL is in de sidecar niet bekend.

Koppelingen en modulegegevens staan in hetzelfde bestand. Geheimen staan er nooit zelf in, alleen als naam van een geheim in de secret store:

```yaml
koppelingen:
    zaken:                    # de modulenaam, of een eigen naam voor een tweede koppeling van dezelfde module
        url: https://zaken.example.nl
        leverancier: Open Zaak
        auth:
            type: zgw-jwt     # api-key | bearer | zgw-jwt | oauth2-client-credentials | oauth2-private-key-jwt | gcs-v1-hmac | geen
            clientId: bosrand # per tenant, nooit uit base.yaml
            secret: 00000099000000000001.zaken-secret   # naam van het geheim, altijd met de eigen OIN vooraan; de waarde staat in de secret store
modules:
    brp:                      # de configuratie die de module bijdraagt (TenantModuleConfiguratie)
        velden: [naam, geboortedatum]
```

De KvK-module (`kvk`) heeft geen eigen moduleconfiguratie: de bron staat onder `koppelingen.kvk` (`url` en een `api-key` met `headerNaam: X-API-KEY` en het geheim `<oin>.kvk-sleutel`; een bron achter de cloud gateway zonder sleutel gebruikt `auth.type: geen`). Een tenant zonder `koppelingen.kvk` krijgt op elke KvK-aanroep een fout (`MODULE_NIET_GECONFIGUREERD`), nooit een leeg antwoord; alleen een fout van de bron geeft `null`. De module staat aan met de flag `permission.kvk.enabled` en is bruikbaar voor een tenant met `koppelingen.kvk` (er is geen `modules.kvk`); de oude properties `...kvk.properties.*` (`url`, `apiKey`, `ssl`) zijn vervallen en weigeren het opstarten zolang ze nog gezet zijn (ook als omgevingsvariabele); de melding verwijst naar `koppelingen.kvk`. Een KvK- of vestigingsnummer dat niet 8 respectievelijk 12 cijfers is gaat niet naar de bron en geeft `null`; uitgaande clientcertificaten (`ssl`) vervallen omdat de cloud gateway ze beheert.

De BRP-module (`haalcentraal-brp`) is zo gemigreerd: de bron staat onder `koppelingen.brp` (personen) en, voor het aantal bewoners, `koppelingen.brp-bewoning`
(optioneel), met `auth.type: geen`: de bron zit achter de cloud gateway, die per gemeente zelf authenticeert, dus er is geen sleutel en geen geheim. Een leverancier die wel een sleutel vraagt, gebruikt `api-key`. `modules.brp` bevat de doelbinding van de gemeente; de velden staan in de [veldreferentie](./tenantbestand-referentie.md). Het veld `velden`
vraagt standaard 24 velden op. De vaste headers in `aanvullendeHeaders` zijn geen geheimen en zijn niet erfbaar uit `base.yaml`; een headernaam die op een geheim lijkt,
of gelijk is aan de auth-header van de koppeling, weigert het opstarten. `modules.brp` zonder `koppelingen.brp` weigert het opstarten. De module staat aan met de flag `permission.haalcentraal-brp.enabled`; de oude properties `...haalcentraal-brp.properties.*` (URL's, `apiKey`, `ssl`, `brpFields`, `allowedCitiesForBewoning`) zijn vervallen en weigeren het opstarten zolang ze nog gezet zijn (ook als omgevingsvariabele). Een bearer-token van de
inwoner gaat niet meer naar de BRP; uitgaande clientcertificaten (`ssl`) vervallen omdat de cloud gateway de PKIoverheid-certificaten per gemeente beheert.

De afvalmodule (`afval`) leest het afvalverbruik bij de afvalinzamelaar via `koppelingen.afval` en het woonadres uit de BRP; ze staat aan met de flag
`permission.afval.enabled` en heeft de BRP-module nodig. De instellingen van de module, waaronder `modules.afval.contactUrl`, staan op
[Afval (Diftar)](../architectuur/integraties/afval.md#featuretoggles-en-configuratie).

De runtime weigert te starten bij een koppeling zonder verplichte velden voor haar `auth.type` (de melding noemt de OIN), een geheim dat geen naam
is (de waarde zelf wordt nooit getoond), een geheim dat niet in de secret store staat, en een `modules.<naam>` zonder bijbehorende module. Credentials en
geheimverwijzingen mogen niet in `base.yaml` staan. Geheimen lost de runtime op uit de omgeving: de naam `00000099000000000001.zaken-secret` is de omgevingsvariabele
`NL_PORTAL_GEHEIMEN_00000099000000000001_ZAKEN_SECRET` (of de property `nl-portal.geheimen.00000099000000000001.zaken-secret`).
Elke geheimverwijzing begint met de OIN van het eigen bestand (gevolgd door `.`, `-` of `_`), en een `privateKeyBestand` staat in een map met de eigen
OIN (`/run/secrets/<oin>/client.pem`, zonder `..` en zonder andere OIN-map): een verwijzing naar de naamruimte van een andere tenant weigert het opstarten
(`GEHEIM_VAN_ANDERE_TENANT`), ook in de validator-CLI. Zo kan een gekopieerd tenantbestand nooit stil de geheimen van een andere gemeente gebruiken. De
meldingen noemen het veld en de OIN, nooit de naam of waarde van een geheim. Voor `modules.<naam>` geldt hetzelfde, en elk geheim daarin moet bij het opstarten
in de secret store staan. `url` en `tokenUrl` zijn in een productieomgeving alleen `https`. Let op: de controle "is dit een naam" is een heuristiek (een
geheim van alleen kleine letters en cijfers past in het patroon); de OIN-prefix en de Git-review zijn de echte bewaking. De validator-CLI kent de modules die op het
klassenpad staan: `java -cp nl-portal-tenant-validator.jar:<module-jars> nl.nlportal.core.tenancy.TenantValidatorCli <map>`.

### Objecten API (`objectenapi`)

De Objecten API (Open Object) is gemigreerd naar een tenantkoppeling `koppelingen.objectenapi`; er is geen `modules.objectenapi`, want er zijn geen per-gemeente-instellingen. Taken, berichten, producten en betalingen lezen en schrijven objecten via de koppeling van de eigen tenant.
De Objecten API kent alleen `Authorization: Token <token>`, dus de koppeling gebruikt `api-key` met `headerNaam: Authorization`; de waarde van het geheim is `Token <token>`. Een URL die de bron teruggeeft (`getObjectByUrl`) wordt alleen gevolgd als hij onder de basis-URL van dezelfde koppeling valt (HostBinding), zodat het token nooit naar een andere host gaat.

**Isolatie tussen tenants.** Dat het token alleen naar de eigen koppeling gaat, scheidt de objecten van twee tenants niet als ze dezelfde Objecten API gebruiken. Geef daarom elke tenant een eigen Objecten API-instantie, of een token dat alleen de objecttypen van die tenant ziet (Open Object-autorisatie per objecttype). Wijzen twee tenants naar dezelfde instantie met een token dat elkaars objecttypen mag lezen of schrijven, dan zijn taken en berichten van de ene tenant via de andere op te halen op UUID en kan de betaalwebhook van de ene tenant een taak van de andere afronden. Leg dit vast als livegangpunt (T26, naast #537).

**Bufferlimiet.** Elke koppeling leest een antwoord tot 16 MB in het geheugen (zoals de oude clients); een groter antwoord is een fout. `spring.codec.max-in-memory-size` geldt niet voor koppelingen.

```yaml
koppelingen:
    objectenapi:
        url: https://objecten.bosrand.example
        auth:
            type: api-key
            headerNaam: Authorization
            waarde: 00000099000000000001.objectenapi-token   # geheim met de waarde "Token <token>"
```

### Zaken (`zaken`)

De zakenmodule leest zaken uit een of meer **zaakbronnen** (ZGW-zaaksystemen, bijvoorbeeld Open Zaak en het zaaksysteem van een
vergunningsysteem). Elke zaakbron staat onder `modules.zaken.bronnen`, als map met de sleutel van de bron als naam. Een zaakbron heeft
eigen koppelingen (URL en authenticatie onder `koppelingen`, nooit in de bron zelf), een eigen ZGW-versie en een eigen label voor de inwoner.
Het blok `modules.zakenapi` bestaat niet meer; zie de breuk hieronder.

```yaml
koppelingen:
    zakenapi:                     # de koppelingen (URL, auth en geheim) staan hier, zoals voorheen
        url: https://openzaak.example.nl
        auth:
            type: zgw-jwt
            clientId: bosrand
            secret: 00000099000000000001.zakenapi-secret
    catalogiapi:
        # ...
    documenten-api:
        # ...
    zaken-vergunningen:           # een tweede bron heeft ook eigen koppelingen
        url: https://vergunningen.example.nl
        auth:
            type: geen
modules:
    zaken:
        hoofdbron: zaken          # verplicht bij meer dan één bron
        bronnen:
            zaken:                # de sleutel: kleine letters, cijfers en streepjes, begint met een letter, hoogstens 40 tekens; `zaak` is gereserveerd
                label:
                    nl: Zaken
                zgwVersie: "1.5"
                koppelingen:
                    zaken: zakenapi
                    catalogi: catalogiapi
                    documenten: documenten-api
                nnpKvkQueryIdentificatoren: false
            vergunningen:
                label:
                    nl: Vergunningen
                    en: Permits
                zgwVersie: "1.5"
                koppelingen:
                    zaken: zaken-vergunningen
                    catalogi: catalogi-vergunningen
                    documenten: documenten-vergunningen
                deadline: PT5S
```

**Velden per bron**

De velden van een zaakbron (of ze verplicht zijn, of ze een standaard hebben, en wat ze betekenen) staan in de
[veldreferentie](./tenantbestand-referentie.md) onder `modules.zaken.bronnen.<sleutel>`. Hieronder staat het gedrag en de grenzen
die de referentie niet toont:

- De namen onder `koppelingen.zaken`, `koppelingen.catalogi` en `koppelingen.documenten` moeten bestaan onder `koppelingen` en niet leeg zijn.
- `zgwVersie` mag alleen een versie uit de [ondersteuningsmatrix](../architectuur/integraties/ondersteunde-zgw-versies.md) zijn.
- `uitgeslotenZaaktypen` bevat zaaktype-UUID's in kleine letters. Dezelfde UUID in een andere bron betekent niets.
- `deadline` is hoogstens `PT30S`. Antwoordt de bron later, dan is zij een ontbrekende bron (zie hieronder).
- `cacheTtl` is hoogstens `PT1H`. De cache is vluchtig (in het geheugen) en per tenant en bron gescheiden. Hij bewaart
  catalogusgegevens: zaaktype, statustype en resultaattype.

**Gereserveerde sleutel.** De sleutel staat in de route `/zaken/<sleutel>/<uuid>`. De sleutel `zaak` is gereserveerd: `/zaken/zaak/<uuid>`
is de route van de hoofdbron, dus een bron met die sleutel zou ermee botsen. Het laden van het tenantbestand weigert zo'n sleutel, net
als een sleutel die niet aan het formaat voldoet. Kies een functionele naam, bijvoorbeeld `vergunningen`.

Een onbekende eigenschap in een bron, ook een credential, weigert het laden. De koppelingsnamen zelf staan dus alleen onder
`koppelingen`; de bron noemt ze alleen.

**Hoofdbron.** `hoofdbron` (op `modules.zaken`) is de sleutel van de bron die geldt voor een verwijzing zonder bron, zoals een taak die
alleen een zaaknummer kent, en voor het veld `zaaktypen` in het machtigingsbereik. Bij één bron mag hij ontbreken. Bij meer bronnen is de
keuze uitdrukkelijk: de volgorde in het bestand beslist niet. `bronnen` en `hoofdbron` komen nooit uit `base.yaml`.

**Limieten van de lijst.** `maxPaginagrootte` (standaard 50, 1 tot en met 200) en `maxAantal` (standaard 500, 1 tot en met 2000) op `modules.zaken` begrenzen `pageSize` en `page × pageSize` van de samengestelde zakenlijst; elke bron leest voor één pagina hoogstens `maxAantal` zaken. De standaardwaarden zijn beginwaarden zonder meting tegen een echte bron. Een waarde buiten het bereik weigert het opstarten. Ze komen nooit uit `base.yaml`.

**Machtigingsbereik per bron.** Een bereik in `modules.machtigingsbereik.bereiken[]` geeft per leesbron de toegestane zaaktype-UUID's in
`zaaktypenPerBron` (een map van bronsleutel naar lijst). De hoofdbron gebruikt het veld `zaaktypen`; een leesbron staat alleen in
`zaaktypenPerBron`. Dat is deny-by-default: een bron zonder regel levert niets.

**Ontbrekende bronnen.** Een zaakbron die niet antwoordt, is data en geen GraphQL-fout. De zakenlijst (`getZaken`) geeft dan de zaken van
de bronnen die wel antwoordden, en in `ontbrekendeBronnen` per ontbrekende bron:

- `bronlabel`: het label van de bron, in de taal van de aanvraag;
- `correlatieId`: een referentie voor de helpdesk, die ook in de logregel van de mislukte aanroep staat;
- `reden`: `NIET_BEREIKBAAR` (netwerk, storing, onbruikbaar antwoord, volle bulkhead of open breaker), `TE_TRAAG` (antwoord na de
  deadline van de bron), `GEWEIGERD` (401 of 403, of een URL buiten de koppeling van de bron) of `TE_GROOT` (meer zaken of pagina's dan het
  overzicht aankan).

`ontbrekendeBronnen` leeg betekent dat de lijst volledig is. Niet leeg betekent dat de lijst mogelijk onvolledig is, en dan is een lege
`content` nooit "geen zaken". Een ontbrekende bron toont nooit de sleutel, de koppelingsnaam, een URL of een foutdetail van de bron. Falen
alle bronnen, dan volgt de fout van de eerste bron (de hoofdbron eerst), dus het bestaande `KOPPELING_FOUT` met een correlatieId.

**Opstartweigeringen.** Deze controles staan in de code (`ZakenTenantConfiguratie` en `controleerZaaktypenPerBron`). De meldingen noemen
het pad en de OIN, nooit de waarde van een veld of een geheim:

- een `zgwVersie` die geen versie is, of een versie die niet in de matrix staat (de melding noemt de ondersteunde versies);
- een `zaaktypenPerBron`-sleutel die geen leesbron is: de hoofdbron (die gebruikt `zaaktypen`) of een sleutel die niet in `bronnen` staat;
- bij meer dan één bron een ontbrekende of onbekende `hoofdbron`;
- geen bronnen, een ongeldige sleutel, een ontbrekend `label` voor `nl`, een taal anders dan `nl` of `en` in `label`;
- een koppelingsnaam die niet bestaat onder `koppelingen`, of een lege koppelingsnaam;
- een ongeldige `maxPaginagrootte` of `maxAantal`, `deadline`, `cacheTtl`, `uitgeslotenZaaktypen`-UUID of `bronorganisatie`;
- een onbekende eigenschap in een bron.

**Breuk: `modules.zakenapi` is vervallen.** Er is geen compatibiliteitslaag. Een tenant met `modules.zakenapi` start niet tot het blok is
vervangen door `modules.zaken` met `bronnen`:

- `uitgeslotenZaaktypen` en `nnpKvkQueryIdentificatoren` gaan naar `modules.zaken.bronnen.<sleutel>`;
- `zgwVersie`, `label` en `koppelingen` komen erbij;
- een tenant met één bron heeft geen `hoofdbron` nodig;
- de koppelingsnamen (zoals `koppelingen.zakenapi`) blijven gelijk.

De voorbeelden en de inrichtingsregels, waaronder de koppeling van de catalogi en de uitgesloten zaaktypen, staan in de
[deployment guide](./deployment-guide.md#zaken-en-zaakbronnen).

### Taken (`taak`)

De taakmodule is gemigreerd naar `modules.taak` (T18 #517). Per gemeente staan daar twee objecttypen, `modules.taak.objectTypeUrl` en `modules.taak.formulierObjectTypeUrl` ([veldreferentie](./tenantbestand-referentie.md)). Beide zijn verplicht en moeten een absolute http(s)-URL zijn. De taken lopen via de koppeling `objectenapi` van dezelfde tenant. Zonder die koppeling weigert het laden van het tenantbestand `modules.taak`.

```yaml
modules:
    taak:
        objectTypeUrl: https://objecten.bosrand.example/api/v2/objecttypes/b4a617af-6969-45e8-9afd-d51e170716d5
        formulierObjectTypeUrl: https://objecten.bosrand.example/api/v2/objecttypes/4b5f4fba-0746-11ed-b939-0242ac120002
```

Het objecttype van formulierdefinities (#865, uit #846) is per tenant en wordt altijd gecontroleerd: `getFormDefinitionByTaskId` haalt de formulierdefinitie op en weigert een object dat niet van `modules.taak.formulierObjectTypeUrl` van de eigen tenant is. De controle valt nooit weg; de fout die de browser krijgt (`Could not retrieve form definition`) bevat geen object-ID en geen URL. De formulierdefinitie staat in dezelfde Objecten API als de taak, dus per tenant in de koppeling `objectenapi`. Het objecttype staat bij de taken en niet in een eigen module omdat alleen de taakmodule formulierdefinities gebruikt; `:form` is een bibliotheek zonder eigen module of permission-flag.

Detail, afronden en het uploaden van een document bij een taak lezen `modules.taak` per aanroep: heeft de tenant die niet, dan falen ze gesloten (`MODULE_NIET_GECONFIGUREERD`, geen verzoek naar de bron). Ze toetsen ook het objecttype: een object met een ander type dan `modules.taak.objectTypeUrl` van de eigen tenant geeft hetzelfde antwoord als een onbekende UUID (404), vóór de eigenaarcontrole, en wordt niet afgerond of beschreven. Zo leest en schrijft een inwoner niet via tenant A een taak van tenant B als beide dezelfde Objecten API gebruiken.

### Berichten (`berichten`)

Berichten leest en schrijft in de Objecten API van de eigen tenant (de koppeling `koppelingen.objectenapi`) en haalt bijlagen via `modules.documenten-api`. De enige instelling per gemeente is `modules.berichten.berichtObjectTypeUrl` ([veldreferentie](./tenantbestand-referentie.md)). Een tenant met `modules.berichten` maar zonder `koppelingen.objectenapi` weigert het opstarten (met de OIN in de melding); een tenant zonder `modules.berichten` krijgt bij elke berichtenaanvraag de foutcode `MODULE_NIET_GECONFIGUREERD` (GraphQL en REST, met `correlatieId`), ook bij het openen van één bericht en het downloaden van een bijlage. Een object met een ander objecttype dan `berichtObjectTypeUrl` van de eigen tenant geldt als niet gevonden en wordt nooit herschreven.

```yaml
modules:
    berichten:
        berichtObjectTypeUrl: https://objecten.bosrand.example/api/v2/objecttypes/<uuid>
```

### Betalen via Worldline Direct (`payment-direct`)

Een tenant die betaalt via Worldline Direct heeft een koppeling `payment-direct` en een sectie `modules.payment-direct`. De koppeling ondertekent elk
uitgaand verzoek zelf (`type: gcs-v1-hmac`, `clientId` is het API-sleutel-ID, `secret` verwijst naar het API-geheim); de module bewaart geen sleutel.
Een profiel dat een eigen API-sleutel heeft, noemt een eigen koppeling in `koppeling` (standaard `payment-direct`).

```yaml
koppelingen:
    payment-direct:
        url: https://payment.direct.ecom.preprod.worldline-solutions.com
        auth:
            type: gcs-v1-hmac
            clientId: <API-sleutel-ID>
            secret: 00000099000000000001.payment-direct-api-geheim
modules:
    payment-direct:
        webhookUrl: https://bosrand.example/api/public/payment/direct/postsale   # optioneel
        customTemplateUrl: <hosted checkout-variant>                             # optioneel
        redirectHosts: [payment.direct.ecom.preprod.worldline-solutions.com]       # verplicht, minstens een
        toonResultaatPagina: false
        profielen:
            belastingzaken:       # naam van het profiel, ook te vinden op pspId
                pspId: TAX
                taal: nl_NL
                valuta: EUR
                returnUrl: https://bosrand.example/terug
                koppeling: payment-direct          # optioneel
                webhookSleutelId: <sleutel-ID van de webhook>    # samen met webhookGeheim
                webhookGeheim: 00000099000000000001.payment-direct-webhook-geheim
                creditcardAan: false
                aantalPogingen: 1
```

De `redirectUrl` die `doDirectPayment` aan de browser teruggeeft, gaat alleen door als hij `https` is, geen gebruikersinformatie bevat en een host heeft uit `redirectHosts`
(de gehoste betaalpagina van de provider, niet zijn API-host; bij een poort in de URL moet de lijst de poort noemen). Een item is een hostnaam in kleine letters, optioneel met
`:poort`, zonder schema, pad of jokerteken; een lege lijst of een ongeldig item weigert het opstarten, zonder de waarde in de melding. Een URL buiten de lijst geeft de
foutcode `KOPPELING_FOUT` met een referentie en bereikt de frontend niet (ASVS 3.7.2); in een tenant met omgevingstype `ontwikkeling` mag ook `http` naar `localhost`.

De postsale-webhook (`POST /api/public/payment/direct/postsale`) is publiek en anoniem; de handtekening (`X-GCS-Signature`, `X-GCS-KeyId`) is de enige
controle. De tenant volgt uit het hostdomein waarop de webhook binnenkomt en moet gelijk zijn aan de tenant van de `keyId`: alleen de `webhookSleutelId`'s uit het
eigen tenantbestand gelden, een sleutel van een andere tenant is onbekend en geeft `Request is not valid`. De webhook is een benoemde uitzondering op de CSRF- en
Origin-regel van de BFF. Een `webhookSleutelId` staat bij een tenant bij hoogstens een profiel en bij hoogstens een tenant: staat hij bij twee tenants (een gekopieerd
sleutelpaar), dan weigert de applicatie het opstarten, met de OIN's maar zonder sleutel of geheim in de melding (ADR 0021 besluit 5).

De handtekening van uitgaande verzoeken (`gcs-v1-hmac`) volgt de Worldline-SDK: methode, content-type, datum (`Tue, 03 Nov 2026 10:00:00 GMT`), de
`X-GCS-*`-headers van het verzoek, en het pad met de gedecodeerde query. Een `Date` die een module zelf meegeeft, wordt vervangen.

Eisen aan de omgeving (ook als acceptatiecriterium voor de ingress in #191):

- **De ingress overschrijft of verwijdert zowel `Forwarded` als `X-Forwarded-Host`** die de client meestuurt.
  Gangbare ingress-controllers overschrijven alleen `X-Forwarded-Host` en laten een `Forwarded` van de client staan.
  De runtime geeft 404 als beide headers er zijn en een andere host noemen, en bij een `Forwarded` zonder `host=`,
  maar dat is een vangnet en geen vervanging.
- **`server.forward-headers-strategy` staat op `none`** (de app levert dat zo mee). Spring Boot zet de eigen
  forwarded-verwerking op Kubernetes aan als de waarde ontbreekt; die volgt de headers van elk adres. De runtime
  start niet met `native`, met `framework`, met een `ForwardedHeaderTransformer`, of op Kubernetes zonder expliciete
  waarde (`ForwardedHeadersGuard`). `NL_PORTAL_TRUSTED_PROXIES` weigert een blok dat alle adressen vertrouwt (`/0`).
- **Domeinen staan als ASCII**: een internationale domeinnaam staat als A-label (`xn--...`) in het tenantbestand;
  een host met Unicode-tekens matcht nooit en krijgt 404.
- **De managementpoort is alleen intern bereikbaar** (Service en NetworkPolicy, #191); hij luistert op alle interfaces.
- Er is geen `base.yaml` én `base.yml` tegelijk: dat weigert het opstarten.

Het JSON-schema staat in `backend/schema/tenant.schema.json` en wordt uit de Kotlin-typen gegenereerd
(`mise run backend:tenant-schema`). De validator draait bij opstarten en als CLI voor CI:
`mise run backend:tenant-validator` bouwt `backend/core/build/libs/nl-portal-tenant-validator.jar`, en
`java -jar nl-portal-tenant-validator.jar <map>` geeft exitcode 0 bij een geldige map.

## Het toegestane YAML-subset

Twee lezers lezen het tenantbestand: de Kotlin-`TenantFileLoader` (runtime en validator-CLI, volledige YAML 1.1 via
SnakeYAML) en `scripts/lib/tenantbestand.mjs` (de dev-scripts, zoals `mise run dev:setup`, zonder JVM of
YAML-dependency). Dit is de ene plek waar het subset staat dat beide hetzelfde lezen. Schrijf tenantbestanden
binnen dit subset; dan geven beide lezers dezelfde waarden.

- **Map:** `sleutel: waarde` met sleutels van letters, cijfers, `_`, `.` en `-`, ingesprongen met spaties (nooit een tab).
  Een lege waarde (`sleutel:`) is `null`; `{}` is een lege map, ook als hele bestand. Een dubbele sleutel is een fout.
- **Lijst:** blok (`- waarde`) of op één regel (`[a, b]`, `[]`); een lijst van mappen (`- naam: x`) niet.
- **Waarde:** gewone tekst, `true`, `false`, een geheel getal, of gequote tekst. Een gequote tekst kent geen escapes:
  `''` in enkele aanhalingstekens, en geen backslash in dubbele.
- **Tussen aanhalingstekens** zet je alles wat YAML 1.1 anders leest dan tekst: `yes`, `no`, `on`, `off`, `null`, `~`, getallen met
  voorloopnul, komma of plusteken, `0x1F`, `1:30`, datums, en waarden die `: ` bevatten of met `@`, een backtick of `%` beginnen. Een OIN
  staat altijd gequote. De scriptlezer weigert zulke ongequote waarden; de Kotlin-lezer zou ze stil als boolean, getal of datum lezen.
- **Commentaar** (`# ...`) mag op een eigen regel en achter een waarde, niet binnen aanhalingstekens.
- **Niet toegestaan** (de scriptlezer weigert het, de Kotlin-lezer kan het nog lezen): ankers en aliassen, tags, blokscalars (`|`, `>`),
  een gevulde `{a: b}`, meerdere documenten (`---`), een lijst op het niveau van de sleutel, en gequote sleutels.
- **Samenvoegen met `base.yaml`:** mappen diep, al het andere, ook lijsten, vervangt de basis.

De pariteit is afgedwongen door een gedeeld corpus in `backend/core/src/test/resources/tenantbestand-pariteit`:
`geldig/` (yaml met het verwachte resultaat in json), `geweigerd/` (beide lezers weigeren, met in een json ernaast de foutcode en, waar
beide lezers dezelfde regel melden, die regel), `scriptsweigeren/` (alleen de scriptlezer weigert), `samenvoegen/` (basis, tenantbestand en
verwachte samenvoeging, voor `voegSamen` in Kotlin en `voegTenantSamen` in de scripts) en `echt/` (de demo- en testtenantbestanden van de repo,
met het verwachte resultaat). De berichttekst vergelijken de lezers niet: die verschilt per lezer. `TenantFileParityTest`
(Kotlin) en `scripts/lib/tenantbestand-pariteit.test.mjs` (Node) lezen dezelfde bestanden; een nieuw tenantbestand in de repo
moet in `echt/bestanden.json` staan, anders faalt de Kotlin-test. De scripts gebruiken bewust niet de validator-CLI: die toetst
regels maar geeft geen waarden terug, en een JVM-opstart past niet bij een snel dev-script. De validatie van schema en regels blijft
die van de Kotlin-lezer.

## Validator en controles

De validator is dezelfde code als de opstartvalidatie (`TenantFileLoader`), als losse CLI. Bouw hem met `mise run backend:tenant-validator` en draai hem op een map met tenantbestanden:

```shell
java -jar backend/core/build/libs/nl-portal-tenant-validator.jar <map met tenantbestanden> [--sleutelmap=<map>] [--assetmap=<map>]
java -jar backend/core/build/libs/nl-portal-tenant-validator.jar --schema   # JSON-schema op stdout
```

Exitcode 0 is geldig, 1 ongeldig (de meldingen noemen de OIN en het veld, nooit een geheim) en 2 verkeerd gebruik. Met `--sleutelmap` controleert hij ook dat het sleutelbestand van elke tenant bestaat, onder de eigen OIN-map ligt en een bruikbare sleutel is; zonder die optie toetst hij alleen het pad. Met `--assetmap=<map>` controleert hij ook de logo- en faviconbestanden van elke tenant (zie [Assetmap](#assetmap)); zonder die optie alleen naam en type. De validator kent alleen de modules op zijn klassenpad: voor `modules.<naam>` zet je de module-jars erbij met `java -cp` (zie hierboven). Het JSON-schema `backend/schema/tenant.schema.json` wordt gegenereerd met `mise run backend:tenant-schema`. Het gecommitte schema bevat per eigenschap een `description` uit de KDoc (via `referentie.json`); de validator-jar bakt datzelfde bestand mee, dus `--schema` geeft het gecommitte schema, omschrijvingen en standaardwaarden inbegrepen (#1408). Staan er modules op het klassenpad (`java -cp`), dan kent het meegebakken schema ze niet en genereert `--schema` een vers schema zonder omschrijvingen. De jar leest `referentie.json` niet; hij bevat alleen het kant-en-klare schema. Na een KDoc-wijziging werkt `backend:tenant-schema` eerst `referentie.json` bij (`backend:referentie`) en daarna het schema; commit beide.

- **In CI:** elk tenantbestand wordt tegen een schema gevalideerd (onder andere gequote OIN's), domeinen en
  `keyId`'s moeten over alle tenants uniek zijn, en een overzicht voegt tenantbestanden en flags samen tot een
  modulematrix.
- **Bij opstarten:** de runtime weigert te starten bij een incomplete tenant, een dubbel domein of dubbele
  `keyId`, of een token-issuer die niet bij de publieke ID-broker hoort.

## Zie ook

- [ADR 0021](../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md), de beslissing en de afweging.
- [ADR 0016](../development/adr/0016-stateless-configuratie-en-thema-via-bestanden.md), configuratie via bestanden.
- [Deployment guide](./deployment-guide.md#feature-flags), hoe flags vandaag werken.
