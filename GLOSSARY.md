# Domeinwoordenlijst — NL Portal

Canonieke betekenis van domeintermen zoals gebruikt in code, commit messages en architectuurdocumentatie
(`site/architectuur/arc42`, `site/likec4`). Scherp een term aan zodra de term in gebruik verschuift van wat hier
staat; voeg een nieuwe term toe zodra een module ernaar vernoemd wordt (zie de
`improve-codebase-architecture`- en `domain-modeling`-skills).

- **Burger** — een natuurlijk persoon die als klant een verzoek indient of heeft ingediend en inzicht
  krijgt via NL Portal; geïdentificeerd met zijn BSN en inloggend met DigiD of een wallet (zoals Yivi).
  _Vermijd_: inwoner (als synoniem), aanvrager.
- **Inwoner** — een burger die volgens de BRP staat ingeschreven op een woonadres in de gemeente van de tenant.
  Niet elke burger is inwoner: een burger kan elders wonen en toch het portaal van deze tenant gebruiken.
  _Vermijd_: burger (als het om de woonplaats gaat), ingezetene.
- **Bedrijf** — een onderneming, stichting, vereniging of andere niet-natuurlijke partij die als klant
  diensten afneemt; geïdentificeerd met een KvK-nummer (eventueel met vestigingsnummer) en inloggend met
  eHerkenning. In het eHerkenning-afsprakenstelsel heet zij *dienstafnemer*. _Vermijd_: organisatie (als
  klantrol), ondernemer. Niet te verwarren met de overheidsorganisatie die tenant is.
- **Gebruiker** — de natuurlijk persoon die feitelijk inlogt en handelt. Handelt namens zichzelf of, als
  gemachtigde, namens een vertegenwoordigde. _Vermijd_: eindgebruiker, account.
- **Vertegenwoordigde** — de burger of het bedrijf namens wie gehandeld wordt en wiens zaken, taken en
  gegevens het portaal toont. Wie voor zichzelf inlogt, is zijn eigen vertegenwoordigde.
  _Vermijd_: aanvrager, belanghebbende, machtiginggever.
- **Gemachtigde** — een gebruiker die op grond van een machtiging of van de wet bevoegd is namens een
  vertegenwoordigde te handelen. _Vermijd_: volmachthouder, proxy.
- **Inlogmiddel** — de manier waarop een gebruiker zich bij NL Portal identificeert, zoals DigiD,
  DigiD Machtigen, Yivi, gebruikersnaam en wachtwoord (alleen buiten productie) en later eHerkenning of eIDAS.
  Per tenant in- of uitgeschakeld; een uitgeschakeld inlogmiddel kan niet worden gebruikt. _Vermijd_: IdP, loginmethode.
- **IdP-alias** — de vaste naam waaronder een inlogmiddel bij de ID-broker bekendstaat. Voor alle tenants gelijk,
  zodat een inlogmiddel overal dezelfde naam heeft.
- **Betrouwbaarheidsniveau** — de mate van zekerheid over de identiteit van de gebruiker die een
  inlogmiddel biedt (bijvoorbeeld DigiD Substantieel of Hoog). Een tenant legt een minimum vast.
  _Vermijd_: LoA (alleen als afkorting naast de term).
- **Nin en nin_type** — het nummer van de ingelogde burger zoals Keycloak het aan NL Portal doorgeeft (`nin`), samen met het soort
  nummer (`nin_type`, nu alleen `BSN`). Een `nin` kan een sectorcode voor het nummer dragen (`s00000000:` hoort bij een BSN);
  NL Portal leest het nummer pas als burgerservicenummer als de sectorcode bij het soort past en de elfproef klopt. Hoort bij het
  claimcontract tussen Keycloak en NL Portal. _Vermijd_: acting subject, BSN-claim.
- **Portaalsessie** — de sessie die de backend na een geslaagde login voor één gebruiker bij één tenant bijhoudt; de
  browser heeft alleen een verwijzend cookie, de identiteit blijft bij de backend. Eindigt door uitloggen,
  inactiviteit, een absoluut maximum of doordat de identity provider de sessie van de gebruiker beëindigt
  (back-channel logout). _Vermijd_: token, sessietoken.
- **Ketenpartner** — een organisatie die bijdraagt aan de afhandeling van een verzoek (niet de klant,
  niet NL Portal zelf).
- **Zaak** — de ZGW-eenheid die de afhandeling van één verzoek representeert (status, resultaat,
  betrokkenen, documenten). Beheerd in een zaakbron, getoond door NL Portal.
- **Verzoek** — de informatie en trigger die mogelijk leidt tot een product of dienst; wordt
  *niet* door NL Portal zelf ingediend (dat doet een formulierencomponent of vergelijkbaar), maar wel
  door NL Portal getoond. Zie `site/architectuur/patronen/verzoek.md`.
- **Externe taak** — een verzoek aan de klant/ketenpartner om (aanvullende) informatie, documenten of
  een betaling te leveren tijdens zaakafhandeling. Zie
  `site/architectuur/patronen/externe-taak.md`.
- **Besluit** — een formeel genomen beslissing binnen een zaak (ZGW Besluiten-API).
- **Common Ground** — de Nederlandse gemeentelijke architectuurbeweging waarop NL Portal is gebaseerd:
  data gescheiden van applicaties, componenten in plaats van monolieten.
- **5-lagenmodel** — het Common Ground-gelaagde model; NL Portal is laag 5 (interactielaag), zie
  `site/architectuur/arc42/04-oplossingsstrategie.md`.
- **ZGW (Zaakgericht Werken)** — de VNG-API-standaard-familie (Zaken, Catalogi, Documenten, Besluiten,
  Klantinteracties, Objecten) waarop NL Portal's backend-integraties zijn gebouwd.
- **Zaakbron** — een ZGW-systeem waaruit NL Portal zaken ontsluit, bijvoorbeeld Open Zaak of het domeingerichte
  zaaksysteem van een vergunningsysteem. Een tenant heeft een of meer zaakbronnen. Zaken uit elke bron hebben dezelfde
  vorm voor de inwoner; een zaak is alleen uniek binnen haar bron. _Vermijd_: domeinbron, tweede zaaksysteem.
- **Hoofdbron** — de zaakbron die geldt voor een verwijzing naar een zaak zonder bron, zoals een bestaande taak of
  klantcontact die alleen een zaaknummer kent. Het is een standaard voor oudere verwijzingen, geen voorrang: de
  zaakbronnen zijn voor het overige gelijkwaardig.
- **Leesbron** — een zaakbron die niet de hoofdbron is. Haar zaken verschijnen in het zakenscherm; andere onderdelen
  van NL Portal (taken, klantcontacten, producten) gebruiken haar niet.
- **Bronsleutel** — de korte, vaste naam waarmee een zaakbron binnen een tenant wordt aangeduid, bijvoorbeeld
  "vergunning". Hij is functioneel en stabiel, niet de naam van het systeem erachter, en verschilt van het bronlabel dat
  de inwoner leest. _Vermijd_: bron-id, systeemnaam.
- **Zaakreferentie** — de combinatie van een zaakbron (aangeduid met haar bronsleutel) en het zaaknummer binnen die bron; samen wijzen ze één zaak aan.
  _Vermijd_: zaak-id (zonder bron).
- **Bronlabel** — de naam die een inwoner te lezen krijgt voor een zaakbron, bijvoorbeeld "vergunningsysteem". De
  gemeente kiest hem; de naam van het systeem zelf (zoals RX-Mission) is intern en komt niet in het scherm.
- **Ontbrekende bron** — een zaakbron die bij een aanvraag niet antwoordde, waardoor het zakenoverzicht mogelijk
  onvolledig is. Een overzicht zonder ontbrekende bron geldt als volledig en krijgt geen aparte melding.
- **BRP (Basisregistratie Personen)** — de landelijke persoonsregistratie; ontsloten via Haal Centraal
  BRP.
- **DigiD / eHerkenning** — respectievelijk de identiteitsvoorziening voor burgers en voor
  bedrijven; gefedereerd via Keycloak in de huidige stack (zie
  `site/architectuur/arc42/08-dwarsdoorsnede-concepten.md`).
- **Machtiging** — de relatie waarin een vertegenwoordigde een gemachtigde de bevoegdheid geeft namens
  haar te handelen: een burger namens een burger, of een bedrijf namens een burger of een ander
  bedrijf. Bewindvoering en curatele zijn vormen met een wettelijke basis in plaats van een
  vrijwillige machtiging. Relevant voor onder meer Haal Centraal Bewoning-gegevens. _Vermijd_:
  vertegenwoordiging als synoniem, volmacht.
- **Machtigingsbereik** — de per tenant geconfigureerde koppeling tussen een door het inlogmiddel opgegeven machtiging en de zaak-, product- en taaktypes die een gemachtigde namens een bedrijf mag zien. NL Portal kent de machtiging zelf niet. Een bedrijf zonder machtigingsbereik ziet niets. _Vermijd_: machtigingsdienst.
- **Bereik** — wat een ingelogde gebruiker mag zien volgens het machtigingsbereik van de tenant: onbeperkt (een burger die voor zichzelf handelt, of een bedrijf met het bereik dat alles toestaat) of beperkt tot de genoemde zaak-, product- en taaktypes.
- **Geen toegang** — de ene, uniforme weigering die een inwoner krijgt voor een gegeven dat niet bestaat, niet van hem is of niet binnen
  zijn bereik valt; ze verraadt nooit welke van de drie het is. Een bron die zelf weigert is geen geen-toegang maar een niet-beschikbare
  bron (zie ADR 0030).
- **Ketenmachtiging** — een machtiging van een bedrijf aan een intermediair, die op zijn beurt een
  medewerker aanwijst die namens het bedrijf handelt.
- **Intermediair** — een tussenpartij die bij ketenmachtiging namens een bedrijf optreedt, zoals een
  boekhoudkantoor. _Vermijd_: tussenpersoon.
- **Mijn Omgeving** — de productcategorie waartoe NL Portal behoort: een persoonlijk
  overheids-portaal voor klanten.
- **Feature flag** — een schakelaar die het gedrag van NL Portal stuurt vanuit externe
  configuratie in plaats van uit de code. Vier typen: *ops* (runtime-gedrag), *permission* (toegang;
  bij twijfel geweigerd), *experiment* en *release* (kortlevend). NL Portal werkt ook zonder
  aparte flag-voorziening (zie issue #143).
- **Bouwsteen** — een herbruikbaar onderdeel van de architectuur in TOGAF-termen: een *architecture building block* (ABB,
  oplossingsonafhankelijk, bijvoorbeeld "Zaakgericht werken"), een *solution building block* (SBB, de concrete module,
  het frontendpakket of de chart die een ABB realiseert) of een *information building block* (IBB, een domeinterm uit dit
  glossarium met het informatiemodel van de bron). Zie arc42 hoofdstuk 5.7. _Vermijd_: component (te onbepaald).
- **Module** — een afgebakend, aan of uit te zetten onderdeel van NL Portal dat een koppeling of
  functie levert, bijvoorbeeld Open Product of Zaken. Een module staat per tenant aan of uit.
- **Bruikbare module** — een module die een tenant kan gebruiken: de tenant heeft de configuratie die de
  module nodig heeft én de toegangsschakelaar (permission-flag) van de module staat voor die tenant aan,
  net als die van elke module waar hij van afhangt. Een schakelaar zonder configuratie betekent uit;
  configuratie zonder schakelaar is toegestaan (nog niet opengesteld).
- **Modulematrix** — het overzicht voor beheerders van alle modules over alle tenants: geconfigureerd,
  schakelaar en bruikbaar.
- **Harde afhankelijkheid** — een andere module of externe API zonder welke een module zinloos is.
  Staat de module aan terwijl een harde afhankelijkheid uit staat, dan is dat een configuratiefout die
  bij het opstarten wordt gemeld.
- **Optionele afhankelijkheid** — een andere module of externe API die een module extra functies geeft,
  maar waarzonder de module nog werkt. Zonder de afhankelijkheid ontbreken alleen die functies.
- **Uitbreiding** — een voor de gebruiker zichtbare functie van een module die alleen bestaat als een
  optionele afhankelijkheid beschikbaar is, bijvoorbeeld de zaken bij een product. Een uitbreiding heeft
  een eigen feature flag en wordt uitgeleverd uitgeschakeld.
- **Omgevingsconfiguratie** — de set config-files die één deployment aan één gemeente bindt: thema,
  koppelingen en teksten. Wijzigen betekent een nieuwe uitrol, geen aanpassing in een draaiende
  omgeving. _Avoid_: configuration panel, instellingenbeheer.
- **Thema** — het uiterlijk van één gemeente in NL Portal: logo, stijl, favicon en paginatitel, zodat de
  portal herkenbaar is als die van de gemeente. _Avoid_: skin, branding.
- **Persistente state** — gegevens die bewaard blijven na een herstart en waarvoor een back-up of herstel
  nodig is: applicatieconfiguratie en gebruikersdata. _Avoid_: state (zonder bijvoeglijk
  naamwoord).
- **Vluchtige state** — gegevens die verloren mogen gaan zonder dataverlies, zoals een sessie of cache;
  uitval betekent hooguit opnieuw inloggen of een tragere respons. Geen back-up of herstel nodig.
  _Avoid_: state (zonder bijvoeglijk naamwoord).
- **Normatieve bron** — een extern of intern document (bijvoorbeeld OWASP ASVS 5.0, een RFC of het
  5-lagenmodel) waaraan NL Portal zich bewust toetst en waarvan per eis vastligt hoe die wordt afgedwongen
  of waarom niet. _Avoid_: standaard, richtlijn.

- **Tenant** — één overheidsorganisatie (meestal een gemeente; ook een gemeenschappelijke regeling,
  waterschap of provincie) als afnemer van de NL Portal-SaaS-dienst, met precies één portaal voor
  haar burgers en organisaties. Gegevens en configuratie van tenants zijn logisch van elkaar
  gescheiden. _Vermijd_: klant (dat is de burger of het bedrijf), organisatie, instantie.
- **OIN (Organisatie-identificatienummer)** — het twintigcijferige nummer uit het OIN-register van
  Logius dat een tenant uniek identificeert. Bij een herindeling ontstaat een nieuwe organisatie met
  een nieuw OIN, en dus een nieuwe tenant. _Vermijd_: gemeentecode of CBS-code als tenantsleutel.
- **Gemeentecode** — de viercijferige CBS-code die een gemeente aanduidt. Een tenant die een gemeente is, heeft er
  één, naast de OIN; de gemeentecode is geen tenantsleutel. De BRP noemt haar bij de gemeente van inschrijving.
  _Vermijd_: gemeentenummer, CBS-nummer.
- **Cel** — een groep tenants die dezelfde NL Portal-runtime delen, afgeschermd van andere cellen; ook
  de eenheid waarin een release stapsgewijs wordt uitgerold. Een cel met één tenant is een eigen instantie
  voor die tenant. _Avoid_: cluster, shard, pool.
- **Tenantbestand** — de niet-geheime inrichting van één tenant in één omgeving: domeinen, koppelingen,
  thema en cel, met verwijzingen naar geheimen. Onderdeel van de omgevingsconfiguratie van die tenant.
- **Publieke ID-broker** — de Keycloak waarmee burgers en organisaties inloggen; federeert naar DigiD,
  wallets en (alleen in acceptatie) lokale accounts. Elke gemeente heeft er een eigen realm, genoemd naar de
  gemeente en niet naar een applicatie.
- **Private ID-broker** — de Keycloak voor beheertoegang; federeert naar de Entra ID van Pink of van
  de gemeente. Nooit bedoeld voor burgers of organisaties.
- **Base-chart** — de Helm-chart van de afnemer (bij Pink: DevOps) die het clusterbeleid regelt, zoals routing, NetworkPolicy en
  secrets uit Vault, en de NL Portal-chart als dependency opneemt. _Vermijd_: parent-chart, umbrella-chart.
- **Child-chart** — de NL Portal-chart: beschrijft alleen de applicatie en laat het clusterbeleid aan de base-chart.
  _Vermijd_: subchart (een meegebundelde afhankelijkheid).

Zie ook `site/architectuur/arc42/12-glossarium.md` voor architectuurspecifieke
afkortingen (C1/C2/C3, ADR, SBOM, ...), en de `/codebase-design`-skill voor de architectuurvocabulaire
(module, interface, seam, ...) die in de architectuurreview wordt gebruikt.
- **Beheerpoort** — het afgeschermde beheerdeel van NL Portal, apart van wat burgers en organisaties
  bereiken. Alleen voor beheerders; toont onder meer de modulestatus.
- **Modulestatus** — de laatst waargenomen werking van een module en de bijbehorende API's: werkend,
  verstoord, niet geconfigureerd of nog niet gebruikt. Afgeleid van echt verkeer en alleen zichtbaar
  voor beheerders.
- **Koppelingsfout** — een melding aan de gebruiker dat een bronsysteem achter een module tijdelijk niet werkt of
  niet goed is ingesteld, met een referentienummer. Anders dan een module die niet bij de gemeente hoort.
- **Referentienummer** — het nummer dat de gebruiker bij een fout ziet en aan de helpdesk kan doorgeven, zodat de
  beheerder de fout in het logboek terugvindt. Bevat geen gegevens over de gebruiker.
- **Diftar** — de manier waarop een gemeente afvalstoffenheffing berekent naar de hoeveelheid afval die een
  huishouden laat inzamelen (gedifferentieerd tarief). _Vermijd_: diftarief, DIFTAR (in hoofdletters).
- **Afvalverbruik** — de ledigingen en stortingen op het woonadres van een burger in één belastingjaar, met per
  fractie een totaal. Alleen ter inzage: NL Portal berekent er geen heffing mee. _Vermijd_: afvalgegevens,
  afvalhistorie.
- **Belastingjaar** — het kalenderjaar (1 januari tot en met 31 december) waarover de gemeente de
  afvalstoffenheffing heft. _Vermijd_: jaar, heffingsperiode.
- **Woonadres** — het adres waar een burger volgens de BRP woont. Een briefadres, een verblijf in het buitenland of
  een onbekende verblijfplaats is geen woonadres. _Vermijd_: verblijfadres, huisadres, adres (zonder meer).
- **Inschrijfdatum** — de datum waarop een burger volgens de BRP op zijn huidige woonadres is gaan wonen; in de BRP
  heet dit de datum aanvang adreshouding. Wat vóór die datum op het adres gebeurde, hoort niet bij het
  afvalverbruik van die burger. _Vermijd_: verhuisdatum, woonduur.
- **Verblijfsobject** — het kleinste gebruiksdeel van een gebouw met een eigen functie (bijvoorbeeld een woning),
  zoals de BAG het registreert. Elke lediging en storting hoort bij precies één verblijfsobject.
  _Vermijd_: adresseerbaar object (ruimer begrip: ook standplaats en ligplaats), pand.
- **Fractie** — de soort afval die apart wordt ingezameld, zoals rest, GFT of PMD. _Vermijd_: afvalstroom. In de inwonerstaal (B1) heet een fractie "afvalsoort"; "fractie" blijft de term in het domein.
- **Lediging** — het eenmalig legen van de minicontainer van een verblijfsobject. _Vermijd_: dump, aanbieding.
- **Storting** — het eenmalig deponeren van afval in een verzamelcontainer met de afvalpas van een verblijfsobject.
  _Vermijd_: inworp.
- **Verwerkingsregister** — het register van verwerkingen van persoonsgegevens dat de gemeente als
  verwerkingsverantwoordelijke bijhoudt (artikel 30 AVG). Niet te verwarren met een log van afzonderlijke
  handelingen. _Vermijd_: verwerkingenoverzicht, privacyregister.
