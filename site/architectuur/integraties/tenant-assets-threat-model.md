# Threat model tenant-assets

Threat model voor het serveren van het logo en de favicon van een tenant uit een gemounte assetmap, en de opstartcontrole
van die bestanden. Ingevuld volgens het [threat-model-werkblad](../../development/workflows/threat-model-template.md) voor
ticket [#1324](https://github.com/pinkroccade/nl-portal/issues/1324), onderdeel van epic
[#1322](https://github.com/pinkroccade/nl-portal/issues/1322).

Bronnen:

- de code op de branch `feat/tenant-logo-assets-1324`: `TenantAsset.kt`, `TenantAssetResource.kt`, `controleerAsset` in
  `TenantFileLoader.kt` en de validator-CLI (`TenantValidatorCli.kt`);
- de tests: `TenantAssetTest.kt`, `TenantAssetLoaderTest.kt` en `TenantAssetResourceTest.kt`.

De testnamen in deze notitie zijn uit de bestanden gelezen. De controles zelf zijn in deze notitie niet opnieuw in de code
nagelopen; wat niet is nagegaan, staat bij de restrisico's.

## Integratie / wijziging

- **Wat**: de backend serveert het logo en de favicon van een tenant uit de assetmap (`nl-portal.assetmap`, `NL_PORTAL_ASSETMAP`)
  via `GET /api/public/tenant-assets/{naam}`. Bij het opstarten controleert de loader elk bestand dat `thema.logo` of
  `thema.favicon` noemt. De Helm-chart is niet gewijzigd; de ConfigMap wordt met de bestaande `extraVolumes` gemount.
- **Trust-boundary**: twee nieuwe grenzen. (1) Een anonieme burger of browser → het publieke endpoint van de backend, via de
  bestaande proxy voor `/api/`. (2) Het bestandssysteem van de pod (een alleen-lezen ConfigMap-mount) → de backend. Daarnaast de
  configuratie zelf: wie de ConfigMap of het tenantbestand wijzigt, bepaalt wat er getoond wordt. In `site/likec4` is in deze
  wijziging geen pijl toegevoegd.
- **Data die de grens oversteekt**: alleen het logo en de favicon van de gemeente, die bedoeld zijn om publiek te zijn. Geen
  persoonsgegevens en geen geheimen. De tenant volgt uit de `Host`-header.
- **Doelbinding (verplicht)**: n.v.t. Er gaan geen persoonsgegevens naar een externe partij.
- **Foutafhandeling (verplicht)**: bij het opstarten geeft een ontbrekend bestand `ASSET_ONTBREEKT` en een ongeldig of te groot
  bestand `ASSET_ONGELDIG`, met de OIN en het veld maar zonder pad. Het endpoint geeft bij elke weigering een 404 zonder reden.

## Standaarden

- **ASVS 5.0**: V5 (bestandsverwerking: type, grootte, opslagpad, serveren met correcte headers), V3 (browserbeveiliging: `nosniff`, CSP) en V4 (API: alleen GET, geen verborgen functies).
- **NLGov REST API Design Rules**: `GET /api/public/tenant-assets/{naam}` is een publieke, alleen-lezen resource onder het bestaande `/api/public`-pad met standaard HTTP-statuscodes (`200`, `304`, `404`).

## STRIDE

| Categorie | Vraag | Van toepassing? | Mitigatie |
|---|---|---|---|
| **S**poofing | Kan iemand het logo van een andere gemeente voordoen? | Beperkt | De tenant volgt uit de `Host` (R6). Het restrisico van een misleidend logo door een beheerder staat bij de restrisico's. |
| **T**ampering | Kan de inhoud van een bestand onderweg of op schijf worden gewijzigd? | Ja | Alleen-lezen mount; elk verzoek leest het bestand opnieuw en controleert het (R4, R5). |
| **R**epudiation | Kan een actie achteraf worden ontkend? | Nee | Het endpoint is alleen-lezen en publiek; er is geen actie van een gebruiker. Of weigeringen gelogd worden, is niet nagegaan. |
| **I**nformation disclosure | Kan een bestand buiten het thema, of een pad, lekken? | Ja | Alleen het bestand dat het thema van de eigen tenant noemt (R1, R2, R6); foutmeldingen zonder pad (R8). |
| **D**enial of service | Kan een groot of veelvuldig verzoek de backend belasten? | Ja | Grootte-limiet van 256 KiB (R3); ETag en `304`. Een rate-limit op dit endpoint is niet nagegaan. |
| **E**levation of privilege | Kan een asset scripts uitvoeren op de portaal-origin? | Ja | Allowlist op de SVG (R5), `nosniff` en een sandbox-CSP (R4, R5). |

## Risico's, maatregelen en bewijs

Per risico: de dreiging, de maatregel en de test die hem bewijst. Testnamen zijn woordelijk uit de testbestanden.

### R1. Padtraversal en symlink naar een andere tenant

- **Dreiging**: een naam als `../` of een symlink in de assetmap laat de backend een bestand buiten de eigen map lezen, bijvoorbeeld
  het bestand van een andere tenant.
- **Maatregel**: de naam heeft een vast patroon zonder `..` en zonder padscheiders. Het echte pad, met symlinks opgelost, moet
  onder `<assetmap>/<oin>/` liggen. Een symlink binnen de eigen map mag, omdat een ConfigMap-mount die gebruikt.
- **Bewijs**: `TenantAssetTest` "een naam met padtraversal of vreemde tekens wordt geweigerd"; "een symlink naar een bestand buiten
  de map van de eigen tenant wordt geweigerd"; "een symlink binnen de eigen map wordt toegestaan, zoals de ConfigMap-mount die
  gebruikt" (de positieve kant). `TenantAssetResourceTest` "padtraversal en gecodeerde padscheiders zijn een 404".
  `TenantAssetLoaderTest` "een naam met padtraversal of een niet toegestaan type weigert ook zonder assetmap".

### R2. Willekeurige bestanden serveren

- **Dreiging**: het endpoint serveert elk bestand in de map, ook een bestand dat het thema niet noemt.
- **Maatregel**: het endpoint serveert alleen het bestand dat `thema.logo` of `thema.favicon` van de eigen tenant noemt. Elk
  ander verzoek is een 404.
- **Bewijs**: `TenantAssetResourceTest` "een bestand dat het thema niet noemt is een 404, ook als het in de map staat". `TenantAssetTest`
  "een niet toegestaan type wordt geweigerd" (parameters per type).

### R3. Te grote bestanden (DoS)

- **Dreiging**: een zeer groot bestand kost geheugen en bandbreedte bij elk verzoek.
- **Maatregel**: de grens is 256 KiB (262144 bytes). Het bestand wordt bij het opstarten en bij elk verzoek met dezelfde controle
  gelezen.
- **Bewijs**: `TenantAssetTest` "een bestand op de maximale grootte mag, één byte meer niet". `TenantAssetLoaderTest` "een te groot,
  verkeerd of onveilig bestand weigert".

### R4. Type-verwarring en content-sniffing

- **Dreiging**: een bestand met de extensie `.png` dat HTML of een script bevat, dat de browser als HTML uitvoert.
- **Maatregel**: de inhoud moet bij de extensie passen (magic bytes). Elk type krijgt zijn eigen content-type. De response heeft
  `X-Content-Type-Options: nosniff` en `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; sandbox`.
- **Bewijs**: `TenantAssetTest` "de inhoud moet bij de extensie passen". `TenantAssetResourceTest` "een tenant krijgt zijn logo met
  content-type, nosniff en een sandbox-CSP".

### R5. Scripts of externe verwijzingen in SVG (XSS, tracking)

- **Dreiging**: een SVG met een script, een `foreignObject`, een event handler, een externe afbeelding of stylesheet voert code uit
  in de portal of volgt de bezoeker naar een externe server.
- **Maatregel**: een allowlist op de elementen en attributen van de SVG. Scripts, `foreignObject`, `iframe`, `embed`, `object`,
  `on*`-attributen, `javascript:`, `@import`, CSS-escapes in stijlen en animatie van `href` zijn geweigerd. `href`, `xlink:href`
  en `url()` mogen alleen naar `#id` in hetzelfde bestand. De sandbox-CSP uit R4 is de tweede laag.
- **Bewijs**: `TenantAssetTest` "een SVG met script, externe verwijzing of ongeldige opbouw wordt geweigerd" (parameters voor elk van
  deze gevallen, waaronder `@import`, een externe `use`, een `url()` naar een externe host, `set` en `animate` op `href`). De
  positieve kant: "een SVG met alleen verwijzingen naar zichzelf, een stijlblok en een XML-declaratie wordt gelezen".

### R6. Tenantlek

- **Dreiging**: een tenant krijgt het logo of de favicon van een andere tenant, of een verzoek op een onbekende host krijgt een asset.
- **Maatregel**: de tenant volgt uit de `Host`. Het endpoint kijkt alleen in de eigen map en serveert alleen wat het eigen thema noemt.
  Een onbekende host geeft geen asset.
- **Bewijs**: `TenantAssetResourceTest` "een tenant krijgt nooit het bestand van een andere tenant"; "een onbekende host geeft geen asset".

### R7. XXE en entity-expansie

- **Dreiging**: een SVG met een `DOCTYPE` met een externe of interne entiteit leest bestanden van de server, of blaast het geheugen op
  met herhaalde entiteiten.
- **Maatregel**: een `DOCTYPE`, entiteiten en processing instructions worden geweigerd. De parser is zelf ook zo ingesteld: `disallow-doctype-decl`,
  secure processing, geen externe entiteiten of DTD, geen XInclude en een entity resolver die altijd weigert (`TenantAsset.veiligeSvg`).
- **Bewijs**: `TenantAssetTest` (dezelfde parametrische test als R5) met een `DOCTYPE` met een `ENTITY` naar een systeembestand, een
  `DOCTYPE` met een publieke DTD, en een `xml-stylesheet`-instructie.

### R8. Paden in foutmeldingen

- **Dreiging**: een melding bij het opstarten of een 404-antwoord laat de serverpaden of de bestandsnaam van een andere tenant zien.
- **Maatregel**: de opstartmelding noemt de OIN en het veld, nooit het pad. Het endpoint geeft een 404 zonder reden.
- **Bewijs**: `TenantAssetTest` "de fout noemt nooit het pad". `TenantAssetLoaderTest` "een ontbrekend bestand weigert met veld en OIN
  maar zonder pad".

## Besluit

- **Risiconiveau**: Laag. Het publieke endpoint serveert alleen wat de eigen configuratie noemt, met de controles hierboven. Het
  restrisico van een misleidend logo blijft staan bij de configuratie.
- **Vervolgstap**: geen nieuwe ADR; het uitgangspunt is [ADR 0016](../../development/adr/0016-stateless-configuratie-en-thema-via-bestanden.md)
  (thema via bestanden). Het C4-model is niet aangepast; of de assetmap daar als bron hoort, is een open punt voor
  `domain-modeling`.

## Restrisico's

1. **Misleidend logo.** Een tenantbeheerder die al schrijfrechten heeft op het tenantbestand of de ConfigMap, kan een logo plaatsen
   dat op een officieel overheidslogo lijkt (phishing-achtig). De code kan een echt logo van een nep niet onderscheiden. Beheersing
   ligt bij de configuratie-review met een tweede paar ogen (zie [how-to Tenantthema via Argo CD](../../hosting-en-configuratie/kubernetes/how-to-tenantthema-argocd.md), stap 4)
   en bij het beheer van de ConfigMap.
2. **SVG-controle is geen volledige sanitizer.** De controle is een allowlist op de DOM, geen volledige sanitizer. Daarom gelden ook de
   sandbox-CSP en `nosniff` (R4, R5) als tweede laag.
3. **Geen virusscan.** Een asset wordt niet door een virusscanner gehaald. Dat is bewust, zoals in de opdracht; de controle is
   formaat, grootte en, bij een SVG, de inhoud.
4. **Niet nagegaan.** Een rate-limit op `GET /api/public/tenant-assets/{naam}` en het loggen van weigeringen zijn in deze notitie
   niet nagegaan. Of de bestaande limieten (zoals die op login) hier gelden, is niet vastgesteld.

## Aangenomen inbreuk (P-18)

Zie [ADR 0032](../../development/adr/0032-assume-breach-als-aanvulling-op-asvs.md).

| Scenario | Beperken: blast radius | Ontdekken: signaal zonder persoonsgegevens | Herstellen: intrekken en roteren |
|---|---|---|---|
| Overgenomen pod | De assetmap bevat geen geheimen; de mount is alleen-lezen. | Niet nagegaan. | De ConfigMap herstellen; sleutels en geheimen vallen onder hun eigen runbook. |
| Gestolen sessie van een burger | n.v.t.: het endpoint is publiek en vraagt geen sessie. | n.v.t. | n.v.t. |
| Gelekt tenantgeheim of -configuratie | n.v.t.: de assets zijn publiek en bevatten geen geheim. | n.v.t. | n.v.t. |
| Besmette afhankelijkheid of image | Niet specifiek uitgewerkt in deze notitie; de algemene maatregelen staan in [security](../../development/workflows/security.md). | Niet nagegaan. | Niet nagegaan. |
| Overgenomen buurcomponent (proxy) | De sandbox-CSP en `nosniff` komen van de backend zelf, niet van de proxy. | Niet nagegaan. | Niet nagegaan. |
