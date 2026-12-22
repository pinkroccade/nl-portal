# Changelog

All notable changes to NL Portal are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project
adheres to [Semantic Versioning](https://semver.org/). Sections are generated from Conventional
Commits by the changelog bot (`scripts/versie-uit-tags.mjs`) (see [ADR 0004](site/development/adr/0004-changelog-release-proces.md))
at the moment a release is promoted - not maintained incrementally between releases.

## [1.0.0] - 2026-12-22

### Added

- **core**: geef de validator-jar het gecommitte schema met omschrijvingen bij --schema (#1408) (#1439) (`863e020`)
- **core**: neem standaardwaarden op in referentie, schema en docstabel (#1369) (#1423) (`86a6343`)
- **core**: configuratiereferentie uit KDoc – één bron voor docs, schema en referentie-API (epic #1354) (#1366) (`4d22ed8`)
- **tenant**: gemeentecode in het tenantbestand en gemeentecheck in de module afval (#1419) (`a717864`)
- **frontend**: pas de favicon van de tenant toe en toets hem in de e2e-suite (#1405) (`7503506`)
- **docs**: vereis een description op gebruikersdocumentatie (#1377) (#1391) (`1f7679f`)
- **docs**: genereer llms.txt en markdown per pagina voor agents (#1377) (#1388) (`f7bc224`)
- **frontend**: inlogpagina NL Design System-conform, themabaar en getest (#833) (#1378) (`029f857`)
- **core**: actieve gezondheidscontrole per bron en runbook voor beheerders (#667, #668) (#1342) (`c02cbac`)
- **frontend**: zet /toegankelijkheid in de portalcontainer en toon per kleurpaar een voorbeeld (#1339) (`a2961f6`)
- **frontend**: tenant-specifieke vormgeving via configuratie (#1322) (#1328) (`9ece256`)

### Fixed

- **ci**: haal de KSP-pluginmarker van de mirror in plaats van via Maven Central (#1413) (#1437) (`f85b53f`)
- **tenant**: verwerk de reviewpunten op de gemeentecode (#1042) (#1422) (`22da902`)
- **frontend**: zet breadcrumb vast op 5.3.2 zodat lock file maintenance de patch blijft gebruiken (#1416) (`d77c515`)
- **core**: laat de gezondheidscontrole buiten breaker en limiet om (#667) (#1382) (`5fd3b30`)
- **frontend**: meet de focusrand op /toegankelijkheid op de echte linkfocusstijl (#1337) (`da32129`)
- **e2e**: webkit-login faalt sneller en de reporter labelt de verwachte mislukking goed (#1334) (`81a607d`)
- **e2e**: wacht in de zaakbronnen-spec tot het detail getoond wordt (#1332) (`789df8b`)

## [0.2.3] - 2026-12-18

### Added

- **keycloak**: upstream Keycloak op vaste versie, zonder eigen image (#1280) (#1287) (`859bf17`)
- **zaken**: rol-nafilter voor leesbronnen (ZB-Z4) (#1261) (#1276) (`2535697`)
- **frontend**: samengestelde zakenlijst met melding bij ontbrekende bron en detail met bron (#1102) (#1264) (`f80041d`)
- **zaken**: zaakdetail met bron (#1100) (#1263) (`a31c6a3`)
- **zaken**: samenvoegen, deadlines en ontbrekendeBronnen in de zakenlijst (#1099) (#1260) (`3bab155`)
- **zaken**: ondersteuningsmatrix voor ZGW-versies en documentatie (#1098) (#1245) (`5d64298`)
- **zaken**: zaakbron-seam, zaakreferentie en modules.zaken.bronnen (#1097) (#1237) (`e21c95f`)
- **frontend**: onvolledig, uploadfouten en volledige lijsten (slice 4/4 van #1087) (#1218) (`a2b9467`)
- **flags**: flagcatalogus uit metadata in het flagd-bestand met CI-controle (#669) (#1222) (`f2cbfe7`)
- **docs**: modulemodel als gegenereerd JSON-bestand met referentielijst (#1212) (#1214) (`f65f132`)
- **frontend**: onvolledig als uitkomst van useModuleQuery en ModuleList (#1116) (#1202) (`b3ca3f5`)
- **frontend**: uploadfouten via de gedeelde foutvertaling met eigen teksten (#1190) (#1201) (`ac00332`)

### Changed

- **zaken**: catalogi-cache per tenant en bron, zaaktype en statustype eenmalig per bron (#1113) (#1258) (`33a1127`)
- **koppeling**: consistente koppelingen via KoppelingClient (slice 3/4 van #1087) (#1217) (`6e5d1c5`)
- **core**: gedeelde bronaanroep en zaakidentiteit in de frontend (slice 2/4 van #1087) (#1216) (`f76417d`)
- **core**: bewust één pagina lezen via een helper (#1191) (#1199) (`e05fcbc`)
- **koppeling**: consistente koppelingen via KoppelingClient in core (#1136) (#1168) (`04fe109`)
- **core**: maak de werkwoorden van KoppelingClient tail calls (#1129) (`e489960`)
- **frontend**: zakenlijst als één module met één lijstfragment uit codegen (#1115) (`370226d`)
- **frontend**: verwerk review op zaakidentiteit (#1114) (`2682f04`)
- **frontend**: zaakidentiteit in één module (#1114) (`afcafb1`)
- **core**: gedeelde bronaanroep voor catalogi- en besluitenclient (#1112) (`a2c1a59`)
- **zaken**: maak de toegangsbeslissing een interface met GeenToegangException (#1111) (`b4565ca`)
- **zaken**: verwijder het ongebruikte GET-zoekpad en test het echte _zoek-pad (#1110) (`c5aabae`)

### Fixed

- **zaken**: meld de inwoner als de zakenlijst afgekapt of onzeker is (#1291) (#1301) (`a9fc1b0`)
- **zaken**: bronlabel valt zonder Accept-Language terug op nl (#1271) (#1275) (`6ab98bc`)
- **zaken**: weiger gereserveerde bronsleutel `zaak` bij het laden van het tenantbestand (#1270) (#1274) (`3896e93`)
- **frontend**: copyright-kop in documententest en api-bundelbudget (#1102) (#1266) (`6469f0d`)
- **zaken**: zet de taal vast in ZaakQueryIT en werk het zaakbronnen-threat-model bij (#1265) (`66adad7`)
- **bff**: testspiegel van de zaakbron kent de eigenschap deadline (#1086) (#1259) (`9d5222e`)
- **zaken-api**: substatussen lezen alle pagina's in plaats van alleen pagina 1 (#1124) (#1235) (`647fbc7`)
- **zaken,taak**: thema-zaken en thema-taken zijn compleet of falen (#1234) (`612be40`)
- **openproduct**: een onleesbare DMN-variabele is geen lege waarde (#1131) (#1232) (`4fae270`)
- **e2e**: wacht in de verlopen-sessie-test op de verlopen-melding zelf (#1227) (#1228) (`ba94477`)
- **frontend**: toon fouten op de accountpagina per blok (#1220) (#1221) (`303d892`)
- **zaken**: één toegangsbeslissing en opschoning van het zoekpad (slice 1/4 van #1087) (#1215) (`7bf63f3`)
- **zaken-api**: meld een bronfout bij substatussen in plaats van een stille lege lijst (#1206) (#1210) (`11e5d07`)
- **frontend**: toon de thematitel van de tenant boven het kruimelpad in de mobiele weergave (#1208) (`eb9b280`)
- **openproduct**: haal volledige lijsten op in plaats van pagina 1 met pageSize 999 (#1200) (#1203) (`fac1115`)
- **core**: een ModuleFlag zonder bronnen laat de app niet starten (#1189) (#1198) (`9dbfaf8`)
- **zaken**: één toegangsbeslissing voor lijst, detail en download (#1111) (`7d86b45`)

## [0.2.2] - 2026-12-14

### Added

- **core**: laat de Redis-TLS-eis bewust uitzetten in acceptatie en productie (#1162) (`0e96565`)

### Changed

- **core**: rest-fouten als application/problem+json (#1151) (#1156) (`4d51e0a`)

### Fixed

- **taak**: vraag ClamAV alleen als de taakflag voor de tenant aanstaat (#1160) (`ddd2ba7`)
- **ci**: promote.yml zet changelog- en chart-PR in de merge queue (#1083) (`8f71c2e`)

## [0.2.1] - 2026-12-09

### Added

- **perf**: k6 logt in via de BFF-sessie in plaats van ROPC en Bearer (#578) (#1076) (`63dabc2`)
- **afval**: afvalverbruik via Diftar (#616) (#946) (`7bb4e88`)
- **docs**: genereer het ASVS-rapport uit een databestand (#1061) (#1066) (`9ebbe1c`)
- **docs**: mermaid, lokale zoekfunctie en github-link in de docs-site (#976) (`5ab50c6`)

### Changed

- **core**: verwijder vervallen-instellingen en hun guards (#983) (`b18312b`)

### Fixed

- **compose**: zet het profiel van de demo-services per service terug (#1074) (#1075) (`1f9f3b3`)
- **perf**: bouw het Keycloak-image in perf:stack-up (#1070) (#1073) (`f6e4e66`)
- **ci**: laat copyright:fix een kop toevoegen aan een kopie (#1040) (#1052) (`28c576a`)
- **ci**: behandel een kopie in copyright:check als nieuw bestand (#1040) (#1049) (`ddaa085`)
- **deps**: update all non-major dependencies (#958) (`168166a`)
- **bff**: redirect-url's van formulier en betaling alleen naar hosts uit het tenantbestand (#991) (#1029) (`25545ee`)
- **frontend**: betalen toont een foutmelding bij een mislukte betaalaanroep (#992) (#1027) (`cdfa884`)
- **frontend**: herstel pnpm codegen en genereer tegen de backend-schemabestanden (#1008) (#1011) (`af69d3b`)
- **sessie**: bff is leidend voor inactiviteit; achtergrondverkeer telt niet als activiteit (#898) (#1005) (`8608d5e`)
- **frontend**: ontbrekende runtimeconfiguratie toont een foutpagina en stopt de container (#900) (#1001) (`c526696`)
- **frontend**: nginx-cacheheaders voor index.html en assets, en permissions-policy (#899) (#1000) (`716a943`)
- **frontend**: toegankelijke naam voor de link van een url-taak (#903) (#999) (`5fedf87`)
- **frontend**: taakpagina meldt alleen afgerond bij een geladen taak (#894) (#998) (`a8d83db`)
- **frontend**: download en upload melden een verlopen sessie (#897) (#996) (`9d1d1c4`)
- **frontend**: verlopen sessie toont weer de inlogmiddelen (#892) (#995) (`1f0af8c`)
- **frontend**: volg alleen veilige externe URL's voor formulier en betaling (#896) (#993) (`c69a8cd`)
- **docs**: escape GitHub-expressies in onderzoek merge-queue (#981) (`7da8e1f`)

## [0.2.0] - 2026-12-07

### ⚠ BREAKING CHANGES

- **frontend-config**: schrap toggles.custom en properties.custom (#713) (#904) (`95cf45f`)
- **helm**: featureFlagContext.tenant uit de chart; tenant is de OIN van het request (#175) (#633) (`0a1a07e`)

### Added

- **frontend**: lazy queries en contexten via de gedeelde datalaag (#712) (#954) (`749b287`)
- **frontend**: gedeelde datalaag en fouttaxonomie met zichtbaar referentienummer (#712) (#942) (`a177982`)
- **agent**: verwijderen in het werkpakket en uitbesteden in de keten (#923) (`8d3be39`)
- **frontend-config**: modulestatus, ETag en module-bewuste frontend (#665, #666) (#921) (`7e09fc9`)
- **agent**: besteed bouwwerk uit aan T-Systems-modellen via OpenCode (#909) (#920) (`ad77bce`)
- **backend**: neem ClamAV op in de readiness-probe als de virusscan verplicht is (#887) (#890) (`faa22ef`)
- **observability**: maak fouten en storingen per OIN vindbaar (#867) (#882) (`74afd2b`)
- **form**: objecttype van formulierdefinities per tenant en altijd gecontroleerd (#865) (#873) (`0710c7f`)
- **frontend**: demothema met merkpalet (#872) (#879) (`2fb530f`)
- **machtigingsbereik**: machtigingsbereik per tenant (#845) (#876) (`0677392`)
- **frontend**: eigen inlogpagina, realmafdwinging, digid-simulator en sso met open formulieren (#485) (#832) (`4d78967`)
- **auth**: BFF-hardening, back-channel logout, Keycloak-CI en Playwright-suite (#499, wave 2) (#781) (`05a6f6d`)
- **tenancy**: tweede demo-tenant Gemeente Het Wijde Veld (#745) (`b65510e`)
- **frontend**: blokkeer kale fetch en browseropslag, maak configuratie-ophaling robuust (#717) (`af680ce`)
- **modulegate**: zet openklant en openproduct op de centrale gate (#664) (#695) (`f756fc3`)
- **docs**: bewerklink, laatst bijgewerkt en artikelstatus-badge (#694) (#697) (`575f7df`)
- **frontend**: inlogpagina met een kaart per inlogmiddel (#491) (#691) (`3d88186`)
- **auth**: yivi als ondersteund inlogmiddel in de BFF-inlogbeslisser (#677) (#688) (`9b5a5b0`)
- **keycloak**: verid als wallet-inlogmiddel in de lokale demo-setup (#676) (#678) (`a6e577a`)
- **docker-compose**: taak-demo met BRP-mock, mock Sociaal Portaal en curl-script (#652) (#653) (`36daaa5`)
- **modulegate**: zet besluiten op de centrale gate (permission.besluiten) (#643) (`31422e3`)
- **modulegate**: zet de kvk-module op de centrale gate (permission.kvk) (#641) (`53cfaaa`)
- **modulegate**: zet payment-direct op de centrale gate (permission.payment-direct) (#642) (`bc7e033`)
- **modulegate**: zet de zaken-module op de centrale gate (permission.zaken) (#640) (`d180ca5`)
- **modulegate**: zet de taakmodule op de centrale gate (permission.taak) (#521) (#639) (`6b9dce1`)
- **modulegate**: zet de brp-module op de centrale gate (permission.haalcentraal-brp) (#521) (#634) (`3270bc2`)
- **modulegate**: centrale modulegate per tenant met permission-flags en modulematrix (#632) (`2ef3ac6`)
- **helm**: flagbestand per tenant als ConfigMap met evaluatiecontext, testplan en ADR 0014 (#175) (#629) (`baf9929`)
- **docs**: Pink-huisstijl voor de VitePress-site (#625) (`dc4d771`)

### Changed

- **taak**: gebruik het centrale faalbeleid (#863) (#889) (`6ab4e24`)
- **koppelingen**: laat brp en kvk het centrale faalbeleid gebruiken (#881) (#885) (`4277524`)
- **openproduct**: gebruik het centrale faalbeleid (#864) (#884) (`e60baf7`)
- **openklant**: gebruik het centrale faalbeleid (#862) (#883) (`3c271e4`)
- **koppeling**: centraal faalbeleid en GEEN_TOEGANG in core (#861) (#880) (`7443626`)
- **modulegate**: verwijder de oude module-properties en :app-dev (#162, #163) (#831) (`890d6a0`)
- **backend**: splits common-ground-authentication in bff-authentication en machtigingsbereik (#753) (#830) (`a72f74b`)
- **openproduct**: migreer naar tenantconfiguratie en KoppelingClient (#516) (#720) (`dca05fc`)
- **openklant**: migreer naar tenantconfiguratie en KoppelingClient (#515) (#711) (`5ea0949`)
- **besluiten**: migreer naar tenantconfiguratie en KoppelingClient (#514) (#702) (`d09039a`)
- **modulegate**: verwijder het overgangsmechanisme (#700) (#701) (`0aaae5e`)
- **keycloak**: yivi als middel en Ver.iD als broker in de demo-setup (#676) (#689) (`2ab6d8e`)
- **featureflag**: geen gebruikers-id en geen HMAC in de flagcontext (#627) (`39209ec`)

### Fixed

- **scripts**: tests starten bash en sh van git for windows (#970) (#971) (`fe0f16e`)
- **ci**: maak build once op main weer groen (#967) (`2f2d24d`)
- **agent**: opdracht via stdin naar opencode en geen gerichte test die een commit vraagt (#956) (`32774cd`)
- **e2e**: toets het menu per module in plaats van taken bij elke tenant (#948) (#949) (`f185c6a`)
- **agent**: besteed uit vanaf de integratiebranch van een epic (#944) (#945) (`cee1721`)
- **worktree**: verwijder de map ook als git een junction laat staan (#924) (`61e78c4`)
- **frontend-config**: weiger vervallen custom-instellingen bij de start en rond #907 en #908 af (#713) (#917) (`dca699e`)
- **helm**: weiger een kapot flagbestand en maak de proxy-fallback zichtbaar (#630) (#916) (`18a894f`)
- **sessie**: ruim op ondanks verdwenen worktreemap of mislukte verwijdering (#913) (`99f8363`)
- **frontend**: productlinks in app gebruiken themeDetails met drie parameters (#910) (`fdee2fa`)
- **frontend**: geef de inlogpagina het thema van de tenant (#895) (#908) (`1ea8bb1`)
- **frontend**: verberg de betaalknop als de module payment-direct uit staat (#545) (#907) (`09ea296`)
- **frontend**: geef het adres van de burger door aan de login-limiet (#812) (#906) (`3376be2`)
- **taak**: uploads alleen met virusscan in productie en acceptatie (#866) (#877) (`901a464`)
- **documenten-api**: zet een vaste auteur per tenant op geüploade documenten (#848) (#875) (`fa82767`)
- **frontend**: lever het thema per tenant in plaats van runtimebreed (#716) (#868) (`99eed77`)
- **backend**: weiger opstarten zonder Redis-host en -wachtwoord in productie en acceptatie (#841) (#859) (`baca2cd`)
- **graphql**: stuur onbekende fouten niet letterlijk naar de browser (#843) (#857) (`0d35cf5`)
- **backend**: neem Redis op in de readiness-probe (#840) (#856) (`b3657d3`)
- **openklant**: de client kan een digitaal adres niet meer zelf als geverifieerd markeren (#853) (#855) (`536b3f8`)
- **keycloak**: zet legal_subject_id alleen in userinfo, niet in het ID-token (#829) (`5b8bb0b`)
- **bff**: weiger het opstarten zonder TLS naar Redis bij productie of acceptatie (#799) (#823) (`41dfd84`)
- **ci**: dien een PR in via de merge queue-mutatie in plaats van auto-merge (#792) (#827) (`39f037f`)
- **security**: beoordeel en los de hoogrisico-securityissues op (#810) (#815) (`978d9b8`)
- **keycloak**: toets de kwalificatie van het BSN bij DigiD via OIDC fail-closed (#550) (#766) (`47c1baf`)
- **ci**: breaking change onder 1.0 verhoogt de minor in plaats van de major (#748) (#749) (`a6c658f`)
- **keycloak**: maak de NameQualifier-toets van het BSN fail-closed (#550) (#751) (`d9420e6`)
- **scripts**: werk het pariteitscorpus bij na de witlijst- en tweede-tenantwijziging (#750) (#752) (`5e4a501`)
- **documenten**: witlijsten ook bij downloads toepassen en uploads begrenzen (#538) (#741) (`aea14ec`)
- **keycloak**: controleer de NameQualifier van het BSN bij DigiD-login (#742) (`b197931`)
- **security**: bouw het frontend-image op officieel nginx 1.30.8 en harden het (#737) (#746) (`4b9ee27`)
- **security**: los de image-scanbevindingen op met apk upgrade en graphql-java 25.2 (#733) (#734) (`46256aa`)
- **ci**: lees de build-provenance als SLSA v1 in de publish-stap (#731) (#732) (`f6fb826`)
- **security**: sluit valse CVE-2016-meldingen op spring-session uit (#684, #685, #686, #687) (#723) (`c73cdec`)
- **ci**: herstel de tests van pre-push-hook en frontend-diagram na #717 (#721) (`8863e50`)
- **docs**: werk het frontend-diagram bij na de inlogpagina (#491) (#696) (`f18bc0b`)
- **keycloak**: yivi via ver.id zet geen lege legal_subject_id meer (#677) (#690) (`9f70041`)
- **deps**: update all non-major dependencies (#662) (`3157227`)
- **docker-compose**: zaken openen in de demo, Open Klant en Bewoning-mock met inwonende kinderen (#658) (#659) (`bb34d46`)
