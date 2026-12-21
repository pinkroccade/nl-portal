# Afval (Diftar)

De module `afval` toont een ingelogde inwoner het afvalverbruik op het eigen woonadres in één belastingjaar: de ledigingen van de
minicontainer en de stortingen in verzamelcontainers. De module leest alleen. Deze pagina beschrijft wat de code doet, voor de
informatieadviseur die de keten moet beoordelen. Het woonadres komt uit Haal Centraal BRP, het verbruik uit de Diftar Ledigingen API
(bij de eerste gemeente de implementatie van Ecologium). De risicoanalyse staat in het [threat model afval](./afval-threat-model.md); de
verwerking voor het register staat in [Afval: verwerkingsregister](../../compliance/verwerkingsregister/afval.md). Het ticket is
[#936](https://github.com/pinkroccade/nl-portal/issues/936), onderdeel van epic [#616](https://github.com/pinkroccade/nl-portal/issues/616).
De termen volgen het [glossarium](../../development/glossarium.md).

::: warning Wat deze pagina niet doet
Alles hieronder is gelezen in de broncode van de module `afval`. Er is niet getoetst tegen een echte
Diftar-API, een echte BRP of een echte cloud gateway. Wat niet is vastgesteld, staat in [Wat niet is vastgesteld](#wat-niet-is-vastgesteld).
:::

## Doel en gegevens per bron

| Bron | Wat de module opvraagt | Wat er terugkomt en wordt gebruikt |
|---|---|---|
| Browser → backend | Het belastingjaar (`afvalVerbruik(belastingjaar)`). Het adres is nooit een argument. | Het afvalverbruik met het gebruikte woonadres (straat, huisnummer, huisletter, toevoeging, postcode, woonplaats), de inschrijfdatum, hoe nauwkeurig die is en of ze onvolledig is. `afvalBelastingjaren` geeft eerste en laatste belastingjaar; `afvalContactUrl` geeft de contactlink van de gemeente. |
| Backend → Haal Centraal BRP | Het BSN van de ingelogde burger, velden `verblijfplaats` en `gemeenteVanInschrijving` van `/personen`. | Type verblijfplaats, functie adres, adresvelden, `adresseerbaarObjectIdentificatie` (verblijfsobject), `datumVan` (aanvang adreshouding, de inschrijfdatum) en de code van de gemeente van inschrijving (alleen voor de gemeentecheck; ze gaat niet naar de browser of naar Diftar). |
| Backend → Diftar | Postcode, huisnummer, huisletter, huisnummertoevoeging, of alleen de verblijfsobject-identificatie (nooit beide), plus `vanaf`, `totEnMet` en `pageSize=200`. Nooit het BSN. | Per lediging datum en tijd, fractiecode, omschrijving en gewicht; per storting datum en tijd, fractiecode, omschrijving, volume en verzamelcontainer (titel en id). |

De module bewaart niets: er is geen opslag en geen cache in `afval`, en de service houdt geen BRP- of Diftar-gegevens in een veld. Ze logt
vrijwel niets (alleen drie waarschuwingen over een afwijking, zonder persoonsgegevens): adres, BSN en inschrijfdatum zijn persoonsgegevens. De `toString` van `AfvalAdres`, `Woonadres`, `Adresvelden`, `Verblijfsobject` en van
elke vorm van `AanvangAdreshouding` noemt geen waarde; die van `AfvalVerbruik` noemt alleen het belastingjaar, de aantallen en de vlag
`inschrijfdatumOnvolledig`. Of de BRP-module of de koppelingslaag zelf iets bewaart of logt, is hier niet onderzocht.

## De keten

```mermaid
flowchart LR
    B["Browser<br/>(inwoner)"] -->|"GraphQL, sessiecookie"| BFF["NL Portal backend<br/>(BFF, module afval)"]
    BFF -->|"BSN, veld verblijfplaats"| GW1["Cloud gateway<br/>(mTLS per gemeente)"]
    GW1 --> BRP["Haal Centraal BRP"]
    BFF -->|"adres of verblijfsobject,<br/>vanaf, totEnMet (geen BSN)"| GW2["Cloud gateway<br/>(mTLS per gemeente)"]
    GW2 --> DIF["Diftar Ledigingen API"]
    TB["Tenantbestand<br/>koppelingen.afval, koppelingen.brp"] -.->|"basis-URL en authenticatie"| BFF
```

De browser praat alleen met de backend; de DigiD-sessie leeft in de BFF (de backend), en de browser heeft alleen de sessiecookie. De backend roept BRP en Diftar aan via de koppeling uit het tenantbestand: `koppelingen.afval` voor
Diftar en de BRP-koppeling van de module `brp`. De tenant volgt uit het request; zonder tenant of zonder die koppeling faalt de aanroep
gesloten. Uitgaand verkeer loopt via de cloud gateway, die per gemeente de mTLS naar de bron afhandelt
([ADR 0021](../../development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md)); de app zelf gebruikt geen clientcertificaten. De gateway
zelf is niet in deze repository getoetst.

## Authenticatie van de koppeling

De koppeling `koppelingen.afval` kiest een `auth.type` in het tenantbestand. Voor Diftar gaat het om drie gevallen, plus `geen` voor de lokale
ontwikkeltenant:

- **`oauth2-private-key-jwt`**: client credentials met `private_key_jwt`. Per tokenaanvraag maakt de backend een kortlevende, ondertekende
  `client_assertion` met een unieke `jti`. Het tenantbestand bevat alleen het pad naar het sleutelbestand; de sleutel zelf staat in een bestand dat
  de secret store aanlevert. Dit is het doel volgens de Diftar-API ([ADR 0001 in diftar-api](https://github.com/pinkroccade/diftar-api/blob/main/docs/adr/0001-client-credentials-security.md)).
- **`api-key`**: een sleutel in een header. Het tenantbestand bevat alleen een `GeheimVerwijzing`, de naam van het geheim in de secret store. Dit is
  de huidige situatie bij de eerste gemeente (Ecologium); de overgang naar `oauth2-private-key-jwt` is een open punt
  ([#938](https://github.com/pinkroccade/nl-portal/issues/938)).
- **`geen`**: alleen de lokale ontwikkeltenant met de Diftar-mock. In productie authenticeert de cloud gateway per gemeente.

De scopes voor Diftar zijn `diftar.ledigingen.lezen` en `diftar.stortingen.lezen`. Credentials gaan alleen naar een URL onder de basis-URL van
de koppeling; een `next`-link naar een andere host krijgt geen credentials. De koppelingslaag logt geen headers en geen bodies, en
`TenantKoppelingAuth.toString` toont geen geheim. Zie ook [R10 in het threat model](./afval-threat-model.md#r10-geheim-of-sleutel-van-de-koppeling).

## Een bevraging

```mermaid
sequenceDiagram
    actor I as Inwoner (browser)
    participant B as Backend (AfvalQuery, AfvalService)
    participant R as Haal Centraal BRP
    participant D as Diftar

    I->>B: afvalVerbruik(belastingjaar)
    B->>B: modulegate en vertegenwoordigde, inlogmiddel en machtiging controleren
    B->>R: POST /personen (BSN, fields: verblijfplaats, gemeenteVanInschrijving)
    R-->>B: verblijfplaats met woonadres en datumVan, en de gemeente van inschrijving
    B->>B: gemeente van inschrijving vergelijken met de gemeentecode van de tenant
    B->>B: woonadres, inschrijfdatum en belastingjaar controleren
    B->>B: toggle ops.afval.zoeken-op-verblijfsobject evalueren
    par ledigingen
        B->>D: GET /ledigingen (adres, vanaf, totEnMet, pageSize)
        D-->>B: pagina's tot de laatste (maximaal 10)
    and stortingen
        B->>D: GET /stortingen (adres, vanaf, totEnMet, pageSize)
        D-->>B: pagina's tot de laatste (maximaal 10)
    end
    B->>B: nafilter op de periode (Europe/Amsterdam)
    B-->>I: afvalverbruik, adres en inschrijfdatum
```

## Adres en periode

```mermaid
flowchart TD
    S([afvalVerbruik of afvalBelastingjaren]) --> V{"Vertegenwoordigde is een burger?"}
    V -- nee --> E1["AFVAL_ALLEEN_VOOR_BURGER"]
    V -- ja --> M{"Inlogmiddel DIGID, YIVI of GEBRUIKERSNAAM<br/>en geen machtigingsbereik (ook geen lege lijst)?"}
    M -- nee --> E2["AFVAL_NIET_BIJ_MACHTIGING"]
    M -- ja --> W{"BRP geeft precies één persoon met type Adres,<br/>functieAdres W, postcode en huisnummer?"}
    W -- nee --> E3["AFVAL_GEEN_ADRES"]
    W -- ja --> G{"Gemeente van inschrijving (BRP) is gelijk aan<br/>de gemeentecode van de tenant?"}
    G -- nee --> E3
    G -- ja --> D{"Aanvang adreshouding bekend?"}
    D -- nee --> E4["AFVAL_INSCHRIJFDATUM_ONTBREEKT"]
    D -- ja --> R["Datum afronden naar boven:<br/>maand naar laatste dag, jaar naar 31 december"]
    R --> J["eerste = max(huidig jaar − 2, jaar van de inschrijfdatum)<br/>laatste = huidig jaar"]
    J --> L{"eerste later dan laatste?"}
    L -- ja --> E5["AFVAL_PERIODE_ONGELDIG"]
    L -- nee --> Q{"Gevraagd belastingjaar tussen eerste en laatste?"}
    Q -- nee --> E5
    Q -- ja --> T{"Toggle zoeken-op-verblijfsobject aan?"}
    T -- nee --> A1["Zoek op postcode, huisnummer, huisletter, toevoeging"]
    T -- ja --> I{"Verblijfsobject-id aanwezig?"}
    I -- nee --> E3
    I -- ja --> A2["Zoek op verblijfsobject-id"]
    A1 --> P["Periode: de latere van 1 januari en de inschrijfdatum, tot en met 31 december"]
    A2 --> P
```

`afvalBelastingjaren` doorloopt dezelfde stappen tot en met de berekening van `eerste` en `laatste` en roept Diftar niet aan.

## Beveiliging

De Diftar-API controleert niet voor wie ze antwoordt: wie een geldige koppeling heeft, krijgt de gegevens van elk adres. De regel "alleen het
eigen woonadres, alleen sinds de inschrijfdatum" bestaat daarom alleen in de `AfvalService`.

- **Het adres komt uit de BRP**, in hetzelfde request, uit de verblijfplaats van de ingelogde burger. De publieke functies van de service nemen alleen de
  `PortalAuthentication` en het belastingjaar aan; er is geen adresparameter.
- **Woonadres**: alleen een verblijfplaats van het type `Adres` met `functieAdres` `W` en een ingevulde postcode en huisnummer telt (toelatingslijst).
  Een briefadres, buitenlands adres, onbekende verblijfplaats of een antwoord zonder of met meer dan één persoon geeft `AFVAL_GEEN_ADRES`.
- **Gemeente (doelbinding)**: de gemeente van inschrijving uit de BRP (`gemeenteVanInschrijving.code`) moet gelijk zijn aan de `gemeentecode` van de tenant,
  vóór elke call naar Diftar. Zo gaan postcode en huisnummer van een burger ingeschreven in een andere gemeente nooit naar de Diftar van deze gemeente.
  Bij een afwijking volgt `AFVAL_GEEN_ADRES`. Ontbreekt de gemeente in het BRP-antwoord of de gemeentecode van de tenant, dan is het antwoord hetzelfde
  (fail-closed). De tenantvalidatie weigert bovendien een tenant met de koppeling `afval` (of het blok `modules.afval`) zonder `gemeentecode`.
  Zie [R17 in het threat model](./afval-threat-model.md#r17-een-burger-ingeschreven-in-een-andere-gemeente).
- **Periode**: de aanvraag begint niet vóór de inschrijfdatum, zodat een nieuwe bewoner geen verbruik van vorige bewoners ziet. Items buiten de periode
  (in Europe/Amsterdam) worden uit het antwoord gefilterd.
- **Geen BSN naar Diftar.** Het BSN gaat alleen naar de BRP.
- **Modulegate**: de endpoints zijn bij de centrale gate geregistreerd (`@ModuleEndpoint("afval")`). De module is bruikbaar als
  `permission.afval.enabled` voor de tenant aan staat en de tenant `koppelingen.afval` heeft; de BRP-module is een harde afhankelijkheid.
  `modules.afval` is optioneel.
- **Fouten bevatten geen persoonsgegevens.** De meldingen van `AfvalFout` noemen nooit een adres, BSN, belastingjaar of datum, en de uitzondering heeft
  bewust geen `cause`.
- **Koppelingen**: host-binding van de `next`-links, een limiet op gelijktijdige aanroepen, een circuit breaker
  en een timeout (standaard 30 seconden) per tenant en koppeling zitten in `core/koppeling`. Het maximum van 10 pagina's per aanroep zit in de `DiftarClient` en wordt `AFVAL_PERIODE_ONGELDIG`. Een fout van de bron wordt nooit een lege lijst.
- **Geen clientcertificaten in de app**; zie [De keten](#de-keten).

## Featuretoggles en configuratie

| Sleutel | Soort | Standaard | Werking |
|---|---|---|---|
| `permission.afval.enabled` | permission | uit | Zet de module aan voor een tenant; vereist `permission.haalcentraal-brp.enabled`. |
| `ops.afval.zoeken-op-verblijfsobject` | ops | uit | Uit: Diftar zoekt op de adresvelden van het woonadres. Aan: alleen op de verblijfsobject-identificatie. Er is geen terugval: ontbreekt de identificatie, dan volgt `AFVAL_GEEN_ADRES`. Kan de toggle niet worden geëvalueerd, dan staat ze uit. |
| `koppelingen.afval` (tenantbestand) | koppeling | n.v.t. | Basis-URL en authenticatie van Diftar; zie [Authenticatie van de koppeling](#authenticatie-van-de-koppeling). |
| `gemeentecode` (tenantbestand, op tenantniveau naast `oin`) | instelling | geen | De viercijferige CBS-code van de gemeente, als tekst tussen aanhalingstekens (bijvoorbeeld `"0518"`). De loader weigert alles wat YAML niet als tekst leest (`0517` is een octaal getal, `518` een getal, ook een boolean, lijst of map) en alles dat geen vier cijfers is. Optioneel voor de tenant, maar verplicht zodra afval voor de tenant aan kan: heeft de tenant de koppeling `afval` of het blok `modules.afval` zonder gemeentecode, dan weigert de validatie het tenantbestand. Komt nooit uit `base.yaml`. Het is geen tenantsleutel; dat blijft het OIN. |
| `modules.afval.contactUrl` (tenantbestand) | instelling | geen | Optioneel. Een absolute https-URL met host en zonder gebruikersgegevens; anders weigert de validatie het tenantbestand. `afvalContactUrl` geeft `null` zonder deze sleutel. |

De toggle wordt één keer per aanroep geëvalueerd, met de context van de tenant van het request. Zie [Feature flags](../../hosting-en-configuratie/feature-flags.md).

## Foutgedrag

Een weigering van de service (de codes hieronder met `AFVAL_*`) gaat met een vaste melding en code naar de browser, zonder `correlatieId`. De
service logt een weigering niet, behalve die om de gemeente: die staat als één WARN-regel in de log, zonder BSN, postcode of gemeentecode. Een fout van een bron gaat via de algemene foutafhandeling met de code `KOPPELING_FOUT` en een `correlatieId`
(zie [generieke foutafhandeling](../arc42/08-dwarsdoorsnede-concepten.md#83-generieke-foutafhandeling)). De foutafhandeling logt een
`KoppelingException` zelf niet. De log komt van `KoppelingClient` in `core/koppeling`, en wat daar gelogd wordt hangt af van de soort fout:

- Een HTTP-fout van de bron, een time-out, een netwerkfout of een onbruikbaar antwoord wordt op WARN gelogd met `referentie <correlatieId>`, dus met
  dezelfde referentie die de browser krijgt. De logregel noemt de koppeling, de soort en bij een HTTP-fout de statuscode, nooit de inhoud van de fout.
  Een 404 op de eerste pagina krijgt de browser als `AFVAL_ADRES_ONBEKEND` (zonder `correlatieId`); de WARN-regel van de koppeling staat er wel.
- Een geweigerde URL (host-binding) wordt op WARN gelogd, zonder referentie.
- Niet gelogd: de limiet op gelijktijdige aanroepen, de circuit breaker en een leeg antwoord. Voor die fouten krijgt de browser een `correlatieId`
  die niet in de log staat.

| Code | Wanneer |
|---|---|
| `AFVAL_ALLEEN_VOOR_BURGER` | De vertegenwoordigde is geen burger (bijvoorbeeld een bedrijf). |
| `AFVAL_NIET_BIJ_MACHTIGING` | Het inlogmiddel is geen DIGID, YIVI of GEBRUIKERSNAAM, of er is een machtigingsbereik. |
| `AFVAL_GEEN_ADRES` | Geen woonadres volgens de toelatingslijst; de gemeente van inschrijving is niet bekend of is niet de gemeente van de tenant; of de toggle staat aan en er is geen verblijfsobject-id. |
| `AFVAL_INSCHRIJFDATUM_ONTBREEKT` | De aanvang adreshouding is onbekend of onbruikbaar. |
| `AFVAL_PERIODE_ONGELDIG` | Het belastingjaar valt buiten `eerste` tot en met `laatste`, de inschrijving valt in een later jaar, of Diftar geeft meer dan 10 pagina's. |
| `AFVAL_ADRES_ONBEKEND` | Diftar geeft een 404 op de eerste pagina van de ledigingen of de stortingen (beide aanroepen lopen eerst): het adres is daar niet bekend. Dat is een weigering, geen lege lijst. |
| `KOPPELING_FOUT` | BRP of Diftar is onbereikbaar, geeft een andere fout dan een 404 (voor Diftar), time-out, een onbruikbaar antwoord, of de limiet of circuit breaker houdt de aanroep tegen. Met `correlatieId`. |

Een 404 op een vervolgpagina van Diftar is `KOPPELING_FOUT`. Daarnaast kent de algemene foutafhandeling codes die vóór of naast de service kunnen optreden: `UNAUTHENTICATED` (geen sessie), `MODULE_NOT_AVAILABLE` (de gate: flag, koppeling of BRP-afhankelijkheid ontbreekt), `TENANT_ONTBREEKT`, `MODULE_NIET_GECONFIGUREERD` en `ONBEKENDE_FOUT`. Een BRP-huisnummer kleiner dan 1 laat bij zoeken op adresvelden de constructie van `Adresvelden` falen en geeft naar verwachting `ONBEKENDE_FOUT`; de BRP-controle op "huisnummer aanwezig" dekt dat niet. Voor de BRP geeft alleen het ontbreken van een
woonadres `AFVAL_GEEN_ADRES`; een bronfout van de BRP is `KOPPELING_FOUT`.

## Machtiging

Alleen een burger die voor zichzelf handelt krijgt afvalverbruik. De service staat alleen toe: vertegenwoordigde is een burger, inlogmiddel is
DIGID, YIVI of GEBRUIKERSNAAM, en er is geen machtigingsbereik (fail closed: elke waarde ongelijk aan `null` weigert, ook een lege lijst). Wie namens een ander is ingelogd, krijgt
`AFVAL_NIET_BIJ_MACHTIGING`; een bedrijf krijgt `AFVAL_ALLEEN_VOOR_BURGER`. Er gaat in beide gevallen geen aanvraag naar de BRP of Diftar.
Er is in v1 geen verwerkingslog van inzage. Afval als gemachtigde ([#939](https://github.com/pinkroccade/nl-portal/issues/939)) is later
toe te staan, en pas nadat de generieke verwerkingslog van inzage er is ([#940](https://github.com/pinkroccade/nl-portal/issues/940); zie
[R15 in het threat model](./afval-threat-model.md#r15-herleidbaarheid-van-inzage)).

## Onvolledige inschrijfdatum

De BRP kent de aanvang adreshouding soms alleen als jaar en maand of als jaar. De BRP-module rondt niets af; de `AfvalService` rondt naar boven af
(laatste dag van de maand, of 31 december) en nooit naar beneden, zodat het verbruik nooit eerder begint dan de inschrijving. `AfvalVerbruik` geeft de
nauwkeurigheid (`DAG`, `MAAND`, `JAAR`) en `inschrijfdatumOnvolledig`. Die vlag is `true` als de datum is afgerond én de periode van het gevraagde
belastingjaar met die afgeronde datum begint; in een later belastingjaar is het overzicht niet beperkt door de afronding. Het tonen van de melding aan de
inwoner (en de link naar `contactUrl`) hoort bij de frontend, ticket [#933](https://github.com/pinkroccade/nl-portal/issues/933); dat is hier niet gecontroleerd.

## Wat niet is vastgesteld

- Het gedrag tegen een echte Diftar-API, een echte BRP en de echte cloud gateway; er is getoetst met mocks en testdoubles (de Diftar-mock staat in de compose-voorbeelden).
- Hoe Diftar adressen matcht op huisletter en huisnummertoevoeging ([threat model R14](./afval-threat-model.md#r14-adresmatch-bij-de-bron)).
- Of de BRP-autorisatie van de gemeente dit doel dekt: dat legt de gemeente zelf vast (zie het verwerkingsregister).
- Bewaring en logging in de BRP-module, de koppelingslaag, de cloud gateway en bij Diftar. Concreet: of de observatie van uitgaande aanroepen de volledige URL (met postcode, huisnummer of verblijfsobject-id in de query) vastlegt, en of die traces worden geëxporteerd.
- `afvalContactUrl` heeft geen burger- of machtigingscontrole (alleen de modulegate): ook een bedrijf krijgt de link. Het is een tenantinstelling, geen persoonsgegeven.
- Of de frontend de module voor een bedrijf verbergt en hoe de melding bij een onvolledige inschrijfdatum luidt (#933).
- De verwerkingslog van inzage (#940) en een limiet op het aantal velden of aliassen per GraphQL-request.
