# 35. Claimcontract tussen Keycloak en de BFF

## Status

Geaccepteerd op 2026-12-18 (epic [#1280](https://github.com/pinkroccade/nl-portal/issues/1280), uit de grilling van 2026-12-17;
gebouwd in [#1294](https://github.com/pinkroccade/nl-portal/issues/1294), met #550). Vult [ADR 0034](./0034-upstream-keycloak-zonder-eigen-image.md) aan (upstream Keycloak zonder eigen image) en
verfijnt [ADR 0022](./0022-backend-for-frontend-als-authenticatiepatroon.md) en
[ADR 0024](./0024-eigen-inlogpagina-en-afdwinging-van-inlogmiddelen.md). Onderbouwing:
[`keycloak-id-token-claimcontract-en-uitloggen.md`](../research/keycloak-id-token-claimcontract-en-uitloggen.md) en
[`keycloak-standaardimage-mappers.md`](../research/keycloak-standaardimage-mappers.md).

## Context

ADR 0034 beslist dat Keycloak als upstream-image draait, zonder eigen provider. Dat laat open welke claims de BFF van Keycloak verwacht.
Nu kent de BFF per inlogmiddel eigen details: de DigiD-sectorprefix `s00000000:`, de SAML-niveau-URN's (`NIVEAUS`) en de BSN-herleiding uit
de `NameID`. De BFF is de enige OIDC-client van Keycloak; achter Keycloak staat DigiD, eHerkenning of Yivi. Bij het uitloggen gaat het
ID-token als `id_token_hint` via de browser naar Keycloak (RP-Initiated Logout). Een server-naar-server logout is geen OIDC-standaard maar
een Keycloak-uitbreiding (refresh-token of admin-API).

## Besluit

1. **Het BSN blijft uit het ID-token en komt uit de userinfo.** Het ID-token gaat als `id_token_hint` de browser in en hoort geen
   persoonsgegevens te dragen. De userinfo-aanroep blijft (één server-naar-server aanroep per login). Uitloggen blijft RP-Initiated Logout met
   `id_token_hint`. Alleen standaard OIDC: de Keycloak-admin-API en het refresh-token-logoutpad zijn afgewezen.
2. **Eén claimcontract tussen Keycloak en de BFF.** Keycloak zet de gegevens van elke koppeling om naar dit contract; de BFF kent geen
   DigiD, eHerkenning of Yivi meer, alleen het contract.

   | Claim | Waar | Betekenis |
   |---|---|---|
   | `inlogmiddel` | ID-token | `digid`, `yivi`, `gebruikersnaam`, later `eherkenning`, `digid-machtigen` |
   | `acr` | ID-token | bereikt betrouwbaarheidsniveau, al genormaliseerd door Keycloak naar `basis`, `midden`, `substantieel` of `hoog` (hoofdlettergevoelig) |
   | `nin` | userinfo | nummer van de burger; kan een `<sectorcode>:<nummer>` zijn |
   | `nin_type` | userinfo | soort nummer: `BSN` (zoals Signicat het levert), later andere soorten |
   | `kvk`, `legal_subject` | userinfo | gereserveerd; de BFF blijft ze weigeren tot eHerkenning en DigiD Machtigen gebouwd zijn (`kvk` ook in het ID-token, `legal_subject` daar als BSN-claim) |

   Elke koppeling schrijft hiervoor dezelfde sessienotities (ingebouwde mappers uit ADR 0034), die een client-mapper per claim in het ID-token of in
   de userinfo zet.
3. **Verplichte claims per inlogmiddel.** De BFF kent een tabel (`Inlogbeslisser.VERPLICHT`): welke claims een middel moet leveren. Nu levert elk ondersteund
   middel (DigiD, Yivi, gebruikersnaam) `nin`, `nin_type` (`BSN`) en `acr`. Ontbreekt er een, dan weigert de login, met een vaste reden
   (`nin_type`, `bsn_ongeldig`, `niveau_ontbreekt`); nooit met de waarde. eHerkenning en DigiD Machtigen staan niet in de tabel en
   worden vóór de tabel geweigerd.
4. **Eén generieke normalisatiefunctie in de BFF.** Is `nin` van de vorm `<sectorcode>:<nummer>`, dan haalt de functie de sectorcode eraf en
   controleert dat die bij `nin_type` past (`s00000000` hoort bij `BSN`; een andere code wordt geweigerd). Daarna volgt de elfproef. Een schoon
   `nin` (zonder sectorcode, zoals een OIDC-bron het levert) blijft zoals het is. Een onbekend of ontbrekend `nin_type`, een
   sectorcode die niet bij het type past, een lege of dubbele sectorcode en een foutieve elfproef weigeren. De BFF kent het formaat uit de
   Logius-standaard, niet het begrip "DigiD". De `acr` is geen BFF-vertaling meer: de BFF verwacht de vier niveaunamen
   (de `NIVEAUS`-tabel met SAML-URN's en eIDAS-URI's is uit de BFF); een andere waarde is onbekend (`NIVEAU_ONBEKEND`, fail closed).
   **Open punt (#1285, blokkeert livegang):** de realm-template zet die vier namen zelf niet; de mapper `sessienotitie` van `digid.json` kopieert de `acr` van Signicat ongewijzigd. Alleen de simulator levert al `basis|midden|substantieel|hoog`. De Signicat-mapping (per echte `acr`-waarde naar een niveaunaam) is pas te leggen als die waarden zijn vastgesteld; daar is geen gokvertaling voor. Tot dan geeft een echte `acr` `NIVEAU_ONBEKEND` en mislukt elke echte DigiD-login, wat veilig is maar niet bruikbaar. Dit is de invulling van de kwalificatietoets uit ADR 0034 en #550.
5. **DigiD via directe SAML valt buiten deze repo.** Een eigen jar daarvoor regelt zijn eigen `AuthnContextClassRef` en `NameQualifier`
   en moet hetzelfde contract leveren. De `NameQualifier`-toets van #550 verdwijnt uit de BFF.

## Verhouding tot ADR 0034

Voor de architect om te beoordelen; deze ADR beslist niet in plaats van 0034.

- **Claimnaam.** ADR 0034 noemde de claim `acting_subject_id`; dit contract noemt hem `nin` (met `nin_type`), omdat Signicat `nin` levert.
  Besloten: `nin` wint. De BFF leest `acting_subject_id` niet meer; in het ID-token geldt hij, net als `nin`, als `BSN_IN_ID_TOKEN`
  (vangnet tegen realm-drift). De realm-template en de simulator volgen in #1283/#1295.
- **Verouderde sessienotitie.** ADR 0034 beëindigt de Keycloak-sessie vóór elke nieuwe login. Het onderzoek vond dat `prompt=login`, dat de BFF al
  meestuurt, de broker bij elke login laat lopen. De oorzaak van het oorspronkelijke probleem (#527) is daar niet vastgesteld. Of de extra logout
  nodig is, moet de proef tegen de echte Signicat uitwijzen.
- **ID-token of userinfo.** De ingebouwde `oidc-user-session-note-idp-mapper` leest de claim van het ID-token van de broker. Bij Signicat staat "ID Token
  User data" standaard uit. Of `nin` daar dan in zit, is niet vastgesteld (#1285).

## Overwogen

- **BSN in het ID-token** met uitloggen zonder `id_token_hint`: vraagt een refresh-token (extra langlevend geheim per sessie, Keycloak-specifiek) of
  een bevestigingspagina bij elke logout. Afgewezen: niet zuiver OIDC of slechtere ervaring.
- **Uitloggen via de Keycloak-admin-API**: afgewezen, het moet OIDC zijn.
- **Alleen de BFF-sessie beëindigen**: de Keycloak-sessie blijft staan en andere clients in hetzelfde realm (bijvoorbeeld Open Formulieren) kunnen
  er nog op meeliften.
- **Script-mappers** voor prefix en niveau: preview-feature, standaard uit, en eigen code in de beheerconfiguratie.

## Consequenties

- Weg uit de BFF: de `NIVEAUS`-tabel per middel en het DigiD-specifieke prefix-strippen. Daarvoor in de plaats komen de tabel met verplichte
  claims en de generieke normalisatie. `BSN_IN_ID_TOKEN` blijft als vangnet.
- Het BSN blijft in Keycloak staan in `federated_identity` en in de sessie (`brokerUserId`); de opruimtaak `bsn-opruimen` blijft nodig. Of
  `broker_user_id` in de database terechtkomt, is niet vastgesteld.
- Standaard Keycloak controleert het DigiD-niveau niet (DigiD v3.3 §3.3.3 legt dat bij de dienstaanbieder). Dat valt onder de koppeling die
  DigiD levert; voor de eerste productie-uitrol is een akkoord van de DigiD-assessor een blokkerend criterium. DigiD v3.7 is niet gelezen.
- `GLOSSARY.md` krijgt de term `nin` (en `nin_type`); arc42 8.1 en de authenticatiedocumentatie worden bijgewerkt.
- De naam `nin` is een eigen contractnaam. Dat Signicat een claim met die naam levert, is door de eigenaar gecontroleerd en niet door ons uit een
  primaire bron vastgesteld.
