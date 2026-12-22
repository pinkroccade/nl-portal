# TOOI, UPL en Wmebv: overheidstaal voor ons domeinmodel

Geraadpleegd op: 2026-12-12. Onderzoek naar de vraag of en hoe NL Portal aansluit bij TOOI (Thesauri en Ontologieën voor Overheidsinformatie), de UPL (Uniforme Productnamenlijst) en de Wmebv (Wet modernisering elektronisch bestuurlijk verkeer), met het oog op het verankeren van domeintaal in `GLOSSARY.md`.

Lezen: **Feit** = met bron; **Interpretatie** = onze conclusie, niet door een bron gedekt. Er is niets in de code of in `GLOSSARY.md` gewijzigd.

## Samenvatting

- **TOOI** is een kennismodel (ontologie, thesauri, registers, waardelijsten) met stabiele URI's op `identifier.overheid.nl`, bedoeld als opvolger van OWMS. Het is **geen verplichte standaard**: de aanmelding voor "Pas toe of leg uit" is sinds 2024 in behandeling en het Forum Standaardisatie heeft op 2025-12-10 het besluit uitgesteld. Een eventuele verplichting richt zich naar verwachting op de URI's uit de acht registers, niet op heel TOOI.
- **UPL** is de landelijke generieke productencatalogus (circa 1.300 producten en diensten, vier releases per jaar), sinds begin 2026 beheerd binnen TOOI. Elke productnaam heeft een TOOI-identifier en o.a. de attributen dienstsoort (aanvraag, subsidie, melding, verplichting), wettelijke grondslag, SDG-relevantie en een Wmebv-attribuut.
- **Wmebv** wijzigt de Awb en is grotendeels sinds 2026-01-01 in werking. Ze legt bestuursorganen op digitale kanalen aan te wijzen, ontvangst te bevestigen en berichten (Berichtenbox) te notificeren. Twee onderdelen gaan pas per 2027-01-01 in. Ze gaat over bestuursorganen, niet over portaalleveranciers als zodanig.
- **Interpretatie, grootste kans:** `uniforme_product_naam` bestaat al in onze Open Product-koppeling (`ProductType`). Dat is de natuurlijkste haak voor UPL. De tenantsleutel is al het OIN; TOOI-gemeentecode (`gm0024`) is een aanvullende, geen vervangende sleutel.
- **Niet doen:** TOOI-codes als tenantsleutel nemen. De GLOSSARY zegt expliciet dat gemeentecode/CBS-code geen tenantsleutel is (reden: herindeling levert nieuw OIN). TOOI-registers kennen dat probleem ook (nieuwe code bij naamswijziging), dus er is geen reden dit te wijzigen.

## 1. Bronnen en wat niet geverifieerd is

| Bron | Gebruikt voor | Status van raadpleging |
|---|---|---|
| [standaarden.overheid.nl/tooi](https://standaarden.overheid.nl/tooi) | Wat is TOOI, modules, versies | Gelezen |
| [TOOI-FAQ](https://standaarden.overheid.nl/tooi/faq) | OWMS-opvolging, status gebruik | Gelezen |
| [TOOI-registers 1.0.4](https://standaarden.overheid.nl/tooi/doc/tooi-registers/) | Registers, URI-patroon, codes, herindelingen | Gelezen |
| [Gemeente gm0024 (voorbeeld)](https://standaarden.overheid.nl/resolve/tooi/id/gemeente/gm0024) | Voorbeeldresource | Gelezen |
| [Forum Standaardisatie: TOOI](https://www.forumstandaardisatie.nl/open-standaarden/tooi) | Pas toe of leg uit-status | Gelezen (pagina laatst bijgewerkt 2026-01-09) |
| [standaarden.overheid.nl/upl](https://standaarden.overheid.nl/upl) en [wijzigingshistorie](https://standaarden.overheid.nl/upl/wijzigingshistorie) | UPL-structuur en releases | Gelezen |
| [Digitale Overheid: Wmebv](https://www.digitaleoverheid.nl/overzicht-van-alle-onderwerpen/wetgeving/wet-modernisering-elektronisch-bestuurlijk-verkeer-wmebv/) | Inhoud en datums Wmebv (pagina laatst gewijzigd 2026-04-30) | Gelezen |
| [Stb. 2023, 368](https://zoek.officielebekendmakingen.nl/stb-2023-368.html), [Stb. 2024, 321](https://zoek.officielebekendmakingen.nl/stb-2024-321.html), [Stb. 2025, 408](https://zoek.officielebekendmakingen.nl/stb-2025-408.html) | Inwerkingtredingsbesluiten | Stb. 2023, 368 gelezen; 2024, 321 en 2025, 408 alleen via zoekresultaat |
| [Stcrt. 2025, 44250](https://zoek.officielebekendmakingen.nl/stcrt-2025-44250.html) | Voorbeeld aanwijzingsbesluit kanalen (BZK) | Gelezen |

**Niet kunnen verifiëren:**

- De geconsolideerde wettekst op wetten.overheid.nl (Awb en Wmebv): de site gaf een beveiligingscontrole-foutpagina. Artikelnummers hieronder komen daarom uit de samenvatting van Digitale Overheid en uit het aanwijzingsbesluit, niet uit de wettekst. Alleen Awb 2:1 lid 1 (zorgplicht), 2:10 (notificatie-inhoud) en 2:13 lid 1 en 2 (kanalen aanwijzen) zijn zo gedekt. Nummers voor ontvangstbevestiging en webformulier-afschrift zijn **niet** geverifieerd.
- Staatscourant 34567 en 43761 (welke organen uitstel hebben voor 2:13 lid 1): niet gelezen.
- De pagina "Van OWMS naar TOOI", het TOOI-beheerplan, de TOOI 1.4.0 RC-documentatie en de UPL-dataset zelf (UPL-actueel): niet gelezen. Dus ook niet gecontroleerd of een UPL-productnaam een stabiele URI heeft die buiten TOOI-identifier om bruikbaar is.
- Of het Forum na 2026-01-09 een besluit heeft genomen: niet gevonden; laatste stand is uitstel.
- Of Open Product `uniforme_product_naam` valideert tegen de UPL: niet onderzocht in de upstream-code.
- Wettelijke duiding (wat dit juridisch voor NL Portal als SaaS-dienst betekent): geen juridisch oordeel, wel een vraag voor compliance.

## 2. Wat zijn TOOI, UPL en Wmebv

### TOOI

Feiten:

- Kennismodel met vier modules: ontologie (RDF), thesaurus, register en waardelijst (versioneerde selectie uit thesaurus of register). Documentatie noemt TOOI-1.3.4 (aangemeld bij het Forum) en TOOI-1.4.0 als release candidate. [tooi](https://standaarden.overheid.nl/tooi)
- TOOI is de beoogde opvolger van OWMS, met nieuwe URI-strategie; gebruik is niet verplicht. [faq](https://standaarden.overheid.nl/tooi/faq)
- Forum Standaardisatie: versie 1.3.4, beheerd door KOOP, status "in behandeling", aangemeld 2024-03-01, forumadvies 2025-12-10 met uitgestelde besluitvorming; het advies moet worden gericht op de URI's uit de acht registers. [forumstandaardisatie.nl](https://www.forumstandaardisatie.nl/open-standaarden/tooi)
- Acht registers: Caribische openbare lichamen, Gemeenten, Ministeries, Provincies, Samenwerkingsorganisaties, Waterschappen, Zbo's, Overige overheidsorganisaties. URI-patroon `https://identifier.overheid.nl/tooi/id/{prefix}/{organisatiecode}`, bv. `.../gemeente/gm0024`. Gemeentecodes komen uit de BRP (RvIG). Bij een naamswijziging van een gemeente volgt een nieuwe code en URI; de oude gemeente eindigt, de nieuwe volgt op. Registers zijn niet versioned; waardelijsten worden periodiek gegenereerd (volledig en per peildatum). [tooi-registers](https://standaarden.overheid.nl/tooi/doc/tooi-registers/)
- De pagina's die ik las noemen het OIN niet. Een resource als `gm0024` toont geen OIN. [gm0024](https://standaarden.overheid.nl/resolve/tooi/id/gemeente/gm0024)

### UPL

Feiten:

- Generieke dienstencatalogus van de overheid: circa 1.300 unieke producten en diensten; bestaat sinds 2009; sinds begin 2026 beheerd in TOOI; Logius beheert en publiceert; vier updates per jaar. [upl](https://standaarden.overheid.nl/upl)
- Per productnaam: unieke TOOI-identifier, wettelijke grondslag, autonomie/medebewind, dienstsoort (aanvraag, subsidie, melding, verplichting), overheidslagen, doelgroep, begin- en einddatum (met opvolger), synoniemen, TOP/TBA-thema, en nalevingsattributen voor Wmebv (digitaal kanaal of persoonlijk) en SDG. [upl](https://standaarden.overheid.nl/upl)
- Organisatiespecifieke diensten (circa 55.000, Samenwerkende Catalogi) verwijzen via het label "uniforme productnaam" naar de generieke. [upl](https://standaarden.overheid.nl/upl)
- Recente releases: 2026-10-06 (zeven nieuwe namen, één Wmebv-wijziging), 2026-06-18, 2026-04-15, 2025-11-17. [wijzigingshistorie](https://standaarden.overheid.nl/upl/wijzigingshistorie)
- "Pas toe of leg uit"-status van de UPL: niet vermeld op de gelezen pagina's. Niet vastgesteld.

### Wmebv

Feiten (Digitale Overheid, [bron](https://www.digitaleoverheid.nl/overzicht-van-alle-onderwerpen/wetgeving/wet-modernisering-elektronisch-bestuurlijk-verkeer-wmebv/)):

- Wijzigt de Awb. Burgers en bedrijven mogen formele berichten elektronisch indienen via door het bestuursorgaan aangewezen kanalen; verplichte ontvangstbevestiging; recht op afschrift van webformuliergegevens; geen verplichte niet-noodzakelijke gegevens in een webformulier; verlengde termijn bij storing.
- Berichtenbox: notificatie bij een nieuw bericht wordt wettelijk verplicht; de notificatie moet aard, rechtsgevolg en een eventuele termijn vermelden (art. 2:10); bewijslast van verzending ligt bij het bestuursorgaan; burger heeft recht op afschrift van loggegevens; papier blijft mogelijk.
- Datums: Tweede Kamer 2022-04-19, Eerste Kamer 2023-05-09, Staatsblad 2023-06-07; zorgplicht (Awb 2:1 lid 1) 2024-01-01; grootste deel 2026-01-01; uitzonderingen (art. 2:10 voor alle organen, art. 2:13 lid 1 voor enkele organen) lopen tot 2027-01-01.
- Aanwijzing van kanalen gebeurt per orgaan, op grond van Awb 2:13 lid 2, bij besluit. Het BZK-besluit noemt processen met een omschrijving (geen UPL-code of TOOI-identifier) en kanaaltypen webformulier, e-mail, portaal en papierformulier. [Stcrt. 2025, 44250](https://zoek.officielebekendmakingen.nl/stcrt-2025-44250.html)
- Een zoekresultaat over Stb. 2024, 321 suggereert een afwijkende formulering van de uitzondering (2:10 lid 2); de twee bronnen zijn niet naast elkaar gelegd.

## 3. Mapping GLOSSARY-term en TOOI/UPL/Wmebv

Alles in deze sectie is **interpretatie** tenzij een feit-bron staat.

| GLOSSARY-term | Overheidsbegrip | Oordeel | Toelichting |
|---|---|---|---|
| Tenant | Organisatie uit een TOOI-register (gemeente, waterschap, provincie, samenwerkingsorganisatie) | Gelijk, met afwijkende sleutel | Onze tenant is een organisatie in TOOI-zin; sleutel is OIN, TOOI gebruikt `organisatiecode`. Geen OIN in TOOI-registers volgens de gelezen pagina's; koppeling OIN en TOOI-code ontbreekt dus aan de TOOI-kant. |
| OIN | `organisatiecode` (bv. `gm0024`) | Afwijkend, complementair | Andere identifier voor dezelfde organisatie. GLOSSARY zegt "vermijd gemeentecode als tenantsleutel": blijft kloppen. |
| Ketenpartner | Samenwerkingsorganisatie, Overige overheidsorganisatie | Gedeeltelijk gelijk | Ketenpartners kunnen ook private partijen zijn; TOOI dekt alleen overheidsorganisaties. |
| Verzoek | UPL-dienstsoort "aanvraag", "melding", "subsidie"; in de Awb een "bericht" of "aanvraag" | Afwijkend | In NL Portal is een verzoek de trigger die leidt tot een product; UPL beschrijft het product zelf (de dienst). Zie sectie 4. |
| Zaak | Geen TOOI/UPL-begrip | Ontbreekt aan overheidskant | ZGW-begrip; UPL-productnaam kan wel gelden als classificatie van het zaaktype. |
| Product (in Open Product, niet in GLOSSARY) | UPL-productnaam | Ontbreekt in GLOSSARY | Open Product kent `uniforme_product_naam` op ProductType. GLOSSARY heeft geen "Product", "Producttype" of "Uniforme productnaam". |
| Externe taak | Geen begrip | Eigen | Wmebv gaat niet over taken richting burger; wel de notificatie-eisen als een taak via Berichtenbox loopt. |
| Berichten (module `berichten`, niet in GLOSSARY) | Berichtenbox (Wmebv Awb 2:10) | Afwijkend, risico op verwarring | Onze module toont berichten uit het Objecten-API (zie sectie 5), niet de landelijke Berichtenbox van MijnOverheid. Beide heten "berichten". |
| Machtiging, Machtigingsbereik | Geen UPL-begrip; DigiD Machtigen/eHerkenning-afsprakenstelsel | Eigen | UPL-attribuut "kan door vertegenwoordigers worden gedaan" raakt aan de lijn tussen Machtiging en dienst. |
| Inlogmiddel, Betrouwbaarheidsniveau | DigiD/eHerkenning/eIDAS | Gelijk (extern begrip) | Niet in TOOI of UPL; Wmebv bepaalt dit niet (identificatie is in de gelezen bronnen niet behandeld). |
| Mijn Omgeving | Portaal als kanaaltype in Awb 2:13-aanwijzing | Gelijk in beperkte zin | Een aanwijzingsbesluit kan een portaal als kanaal aanwijzen. Of "Mijn Omgeving" daaronder valt is aan de gemeente. |
| Burger, Bedrijf | Burger en bedrijf als UPL-doelgroep | Gelijk | Bewust gekozen termen; "ingezetene" en "ondernemer" komen in UPL-doelgroepen voor, in GLOSSARY vermeden. Niet nagelezen of exacte UPL-doelgroepwaarden afwijken. |
| Gebruiker, Vertegenwoordigde, Gemachtigde | Awb: belanghebbende, gemachtigde | Gedeeltelijk afwijkend | GLOSSARY vermijdt "belanghebbende" voor Vertegenwoordigde; dat is juridisch een ander begrip (bezwaar). Doelbewust, wel vastleggen. |
| Besluit | Awb besluit | Gelijk | Zelfde begrip (Awb 1:3), niet nagelezen. |
| Feature flag, Module, Cel, Base-chart e.d. | Geen | Eigen, niet overheidstaal | Technisch; geen mapping nodig. |
| Gemeente, UPL-productnaam, Peildatum, Dienstsoort | TOOI/UPL | Ontbreekt in GLOSSARY | Kandidaten, zie sectie 7. |

## 4. Overlap en conflicten in taal

1. **"Verzoek" tegen "aanvraag/product".** In de GLOSSARY is een verzoek de *informatie en trigger*, niet het product. UPL en Awb noemen de *dienst* (de aanvraag voor een product). Wie "aanvraagproces" zegt, bedoelt in UPL-termen een dienst met dienstsoort "aanvraag". Aanbeveling: UPL-term "productnaam/dienst" apart houden van onze "verzoek", en "aanvraagproces" alleen gebruiken als verwijzing naar de UPL-dienst.
2. **"Bericht" is dubbel.** Wmebv-bericht aan het orgaan (formeel bericht) en bericht van het orgaan (Berichtenbox) zijn juridische begrippen; onze `berichten`-module is een Objecten-API-gebaseerde portaalfunctie. Zonder definitie wordt "Berichtenbox" in verkoopgesprekken ten onrechte als Wmebv-conform opgevat.
3. **"Organisatie".** GLOSSARY vermijdt "organisatie" voor klanten, maar TOOI gebruikt "organisatie" als overkoepelende term voor gemeenten enz. Houd "tenant" voor de afnemer en "organisatie" alleen in TOOI-context.
4. **Sleutel.** Tenant = OIN, bestaande TOOI-aanduiding = `organisatiecode`. Beide kunnen over tijd veranderen (herindeling). Wijs niet één aan als enige; beschrijf OIN als tenantsleutel en TOOI-code als externe referentie.
5. **"Kanaal".** Wmebv-kanaal (door een orgaan aangewezen weg naar het orgaan) tegen onze "koppeling" (techniek). Voorkom dat "kanaal" in code een ander ding gaat betekenen.

## 5. Raakvlakken met de codebase

| Onderwerp | Waar | Wat het nu is |
|---|---|---|
| OIN-type | `backend/core/src/main/kotlin/nl/nlportal/core/tenancy/TenantModel.kt` (`Oin`, 20 cijfers) | Tenantsleutel. NB: de gestelde vraag noemde een `Oin` in `payment-direct`; die staat daar **niet**. Het type zit in `core.tenancy`; `payment-direct` heeft geen eigen OIN-type (grep). |
| Tenantbestand | `backend/core/.../tenancy/TenantFileLoader.kt`, `TenantDirectory.kt`; voorbeeld `backend/app/src/test/resources/tenants/00000099000000000001.yaml` | Velden `oin`, `naam`, `domeinen`, `thema`, `authenticatie`, `koppelingen`. Geen TOOI-code of CBS-code veld. |
| Productaanbod | `backend/zgw/openproduct/.../client/domain/ProductType.kt` (`uniformeProductNaam`, JSON `uniforme_product_naam`), `Product.kt`, `Thema.kt`; GraphQL-schema `backend/zgw/openproduct/src/main/resources/graphql/schemas.graphqls` | Het veld bestaat al en is in het GraphQL-schema aanwezig. UPL-validatie of weergave: niet gevonden. |
| Machtigingsbereik | `backend/machtigingsbereik/.../Bereik.kt`, `Machtigingsbereik.kt` | Zaak-, taak- en producttypen als UUID's. Geen UPL-relatie. |
| Zaken en catalogi | `backend/zgw/zaken-api`, `backend/zgw/catalogi-api` | Zaaktypen uit het ZGW-catalogus; ZGW-catalogi kennen geen UPL-veld in onze code (niet onderzocht in de ZGW-standaard). |
| Berichten | `backend/zgw/berichten/.../domain/Bericht.kt`, `BerichtenModule.kt` | Bericht met onderwerp, tekst, handelingsperspectief en einddatum handelingstermijn, uit het Objecten-API. Niet gekoppeld aan MijnOverheid-Berichtenbox. |
| Taken | `backend/zgw/taak` | Externe taak; geen Wmebv-koppeling. |
| Formulieren | `backend/form` | Aanwezig; inhoud niet onderzocht voor dit rapport. |
| Inlogmiddelen | `TenantModel.kt` (`Inlogmiddel`, `Betrouwbaarheidsniveau`), `backend/bff-authentication/.../TenantClientRegistraties.kt` | DigiD, DigiD Machtigen, Yivi, eHerkenning, gebruikersnaam. |
| Documentatie | `GLOSSARY.md`, `site/development/glossarium.md` (bevat GLOSSARY via include), `site/architectuur/patronen/verzoek.md`, `site/development/adr/0021-gedeelde-multi-tenant-runtime-met-cellen.md` | `Wmebv`, `Awb`, `TOOI` en `UPL` komen nergens in de site of code voor (grep, 2026-12-12). |

## 6. Waar het bruikbaar is

1. **Productnaam als sleutel voor aanvraagtypen (kans, middel).** Open Product-producttypen dragen al een `uniforme_product_naam`. Als beheerders dit vullen met de UPL-productnaam, kan NL Portal producten en zaaktypen tenant-overstijgend classificeren en filteren, en kan het machtigingsbereik later op UPL-niveau redeneren in plaats van op UUID's per tenant. Voorwaarde: afspraak met Open Product-beheerders dat het veld UPL-conform is; nu is het een vrije string (**interpretatie**, niet geverifieerd bij upstream).
2. **TOOI-gemeentecode als aanvullende, niet-sleutel-identifier (kans, klein).** Optionele metadata in het tenantbestand (bv. `tooi`-URI) maakt koppeling met landelijke registers en open data mogelijk zonder het OIN-model aan te raken. Aanname: OIN-naar-TOOI-mapping is handmatig vast te leggen; automatische koppeling is niet vastgesteld (zie sectie 8).
3. **Wmebv-kanaaleisen als referentie voor wat een portaal moet kunnen tonen (kans, afhankelijk van gemeente).** Het orgaan (gemeente) is verantwoordelijk; NL Portal levert hooguit een kanaal. Wat het portaal zou moeten ondersteunen als de gemeente het aanwijst: ontvangstbevestiging, afschrift van ingediende gegevens, geen onnodige velden. Voor het portaal zelf geldt dit voornamelijk waar het zelf indient; volgens `verzoek.md` en GLOSSARY dient NL Portal zelf niet in, dus de raakvlakken zitten bij Open Formulieren en bij weergave van ontvangstbevestigingen.
4. **Berichtenbox-notificatie (risico en kans).** Als een gemeente berichten via Berichtenbox stuurt en via NL Portal toont, zijn de notificatie-eisen (art. 2:10, uitgesteld tot 2027-01-01) relevant voor wat NL Portal laat zien (aard, rechtsgevolg, termijn). Onze `Bericht` heeft al `einddatumHandelingstermijn` en `handelingsperspectief`, wat inhoudelijk aansluit (**interpretatie**).
5. **GLOSSARY als brug.** Sinds begin 2026 beheert Logius de UPL in TOOI; verwijzen naar die termen in de GLOSSARY maakt overleg met gemeenten en leveranciers korter.

## 7. Aanbevelingen (niet doorgevoerd)

Kandidaat-issues:

1. **Onderzoek of Open Product `uniforme_product_naam` kan worden gebonden aan de UPL** (validatie, keuzelijst, weergave in de GraphQL). Eerst bij Open Product navragen.
2. **Optioneel veld `tooi` of `gemeentecode` in het tenantbestand** met schema- en laadtest; geen wijziging van de tenantsleutel.
3. **GLOSSARY-uitbreiding** (via `domain-modeling`): Producttype, Uniforme productnaam (UPL), Waardelijst; scherp "Verzoek" aan t.o.v. UPL-dienstsoort; een regel "Bericht (module `berichten`) is niet de landelijke Berichtenbox"; verwijs naar TOOI-organisatiecode als externe referentie van Tenant.
4. **Wmebv-checklist voor portaalfuncties** (met compliance): per Awb-artikel welke verantwoordelijkheid bij gemeente, bij Open Formulieren en bij NL Portal ligt. Eerst de wettekst verifiëren (zie sectie 1).

ADR-kandidaten (alleen als het besluit hard terug te draaien, verrassend en een echte afweging is):

- "Tenantsleutel blijft OIN; TOOI-code is metadata" (vastleggen waarom niet overstappen).

Open vragen:

- Wat doet het Forum Standaardisatie na het uitstel van 2025-12-10 met TOOI? Wordt TOOI "Pas toe of leg uit", dan wordt gebruik van de registers-URI's voor overheidsorganisaties mogelijk verplicht voor onze gemeentelijke afnemers (**interpretatie**; niet vastgesteld).
- Is er een openbare mapping van OIN naar TOOI-code? Niet gevonden; de registerdocumentatie noemt het OIN niet.
- Hoe noemt UPL de relatie tussen een productnaam en een zaaktype of formulier (aanvraagproces)? De UPL zelf noemt een dienstsoort "aanvraag"; een ZGW-koppeling is niet gelezen.
- Welke gemeenten hebben uitstel voor Awb 2:13 lid 1 (Stcrt. 34567 en 43761 niet gelezen) en wat betekent dat voor onze afnemers?
- Blijft de Wmebv-uitzondering voor 2:10 lid 2 per 2027-01-01 gelijk (Stb. 2024, 321 en 2025, 408)? Alleen via zoekresultaat gezien.
- Juridisch oordeel van compliance over de rol van NL Portal als SaaS-leverancier: de bronnen noemen portaalleveranciers niet.
