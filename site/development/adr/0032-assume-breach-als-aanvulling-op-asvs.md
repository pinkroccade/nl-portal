# 32. Assume breach als aanvulling op ASVS

## Status

Voorgesteld (#1239, onderdeel van epic [#1238](https://github.com/pinkroccade/nl-portal/issues/1238)). De architect
zet deze ADR op *Geaccepteerd* na beoordeling. Werkt principe P-18 uit het
[principeregister](../../architectuur/principes.md) uit ([ADR 0023](./0023-architectuurprincipes-en-toetsing.md)).

## Context

P-01 neemt OWASP ASVS 5.0 level 2 als basis. ASVS is een verzameling eisen die een inbreuk **voorkomen**. Geen enkele
verzameling voorkomt alles: een kwetsbaarheid in een afhankelijkheid, een gestolen sessie of een gelekt tenantgeheim
komt voor in elk systeem dat lang genoeg draait. NL Portal is een gedeelde runtime voor meerdere gemeenten
([ADR 0021](./0021-gedeelde-multi-tenant-runtime-met-cellen.md)) en verwerkt overheidsidentiteit en BRP-gegevens,
dus de schade van één inbreuk telt in meerdere gemeenten tegelijk. Wie alleen de code of de ASVS-matrix ziet, vraagt
zich af waarom een ontwerp ook een scenario "stel dat dit lekt" moet beantwoorden.

## Beslissing

Uitgangspunt: **ga uit van een inbreuk; beperk de schade en ontdek hem snel.** Het is een aanvulling op P-01, geen
vervanging: ASVS blijft de basis voor voorkomen. P-18 herhaalt geen ASVS-eisen; het verwijst ernaar waar een eis het
effect van een inbreuk al beperkt (bijvoorbeeld 7.3.1 en 7.3.2 voor de levensduur van een gestolen sessie).

1. **Aangenomen inbreuken.** Een ontwerp gaat minstens uit van deze vijf:
   1. Eén backend-pod is overgenomen (code-uitvoering).
   2. Eén sessie of inlog van een burger is gestolen.
   3. Eén tenantconfiguratie of tenantgeheim lekt.
   4. Een afhankelijkheid of image bevat kwaadaardige code (supply chain).
   5. Een aangrenzende component (Keycloak, cloud gateway, Redis) is overgenomen.
2. **Buiten scope, wel benoemd.** Een kwaadwillende beheerder met volledige clustertoegang en een compromis van het
   hostingplatform zelf. Daar bieden we geen maatregelen tegen; het ontwerp zegt dat dit zo is.
3. **Drie vragen per ontwerp.** Een ontwerp of wijziging aan authenticatie, autorisatie, geheimen, koppelingen of
   tenantscheiding beantwoordt per relevant scenario: *Beperken* (hoe groot is de blast radius: welke tenants,
   welke gegevens, welke rechten?), *Ontdekken* (welk signaal ziet een beheerder, zonder persoonsgegevens, P-05?) en
   *Herstellen* (hoe trekken we toegang in en rouleren we geheimen zonder herdeploy van alle tenants?).
4. **Werking bij nieuw werk en refactoring.** Het principe is actief bij nieuw werk en bij refactoring van code die
   een scenario raakt. Het is geen opdracht om bestaande code in één keer om te bouwen; gaten in bestaande code
   gaan als kleine issues in het backlog en worden opgepakt wanneer die code toch wordt aangeraakt.
5. **Toetsing is eerst een reviewpunt.** Een automatische controle komt waar een scenario zich laat vangen
   (bijvoorbeeld een ArchUnit-regel); tot dan is het een reviewpunt in `CODING_STANDARDS.md` en een vraag in de
   werkwijze rond spec en threat-model.

## Overwogen alternatieven

- **Alleen ASVS (status quo).** Voorkomen zonder beperken of ontdekken. Afgewezen: het laat de schade van een
  gedeelde runtime onbeantwoord.
- **Zero trust als uitgangspunt** (NIST SP 800-207). Een breder model voor netwerken en toegang. We nemen het
  gedeelte over dat hier past (geen impliciet vertrouwen tussen componenten) en niet de hele architectuur. Afgewezen
  als geheel: het vraagt een herinrichting die geen aanleiding heeft.
- **Eenmalige hardeningronde in plaats van een principe.** Veroudert zodra er nieuwe code bij komt. Afgewezen.
- **Volledige refactoring op basis van een analyse.** Te groot en te onzeker; een principe bij nieuw werk haalt het
  meeste rendement tegen de laagste kosten. Afgewezen.

## Gevolgen

- Principe P-18 staat in het register, met bron en reviewpunt. Een automatische toetsing is er nog niet.
- Nieuwe bron `N-NIST-SP-800-207` in het [bronnenregister](../../compliance/normatieve-bronnen.md); BIO2 (ISO/IEC
  27002:2022 5.24 t/m 5.28, 8.15 en 8.16) is al een bron.
- Het threat-model-werkblad krijgt een sectie "Aangenomen inbreuk".
- De [impactanalyse](https://github.com/pinkroccade/nl-portal/issues/1240) beschrijft per scenario wat de applicatie
  nu doet; haar bevindingen zijn input voor het backlog, niet voor een herbouw.
- Wijzigt de architect P-18 bij de beoordeling, dan volgt deze ADR.
