# Compliance

Deze sectie is bewust niet in de hoofdnavigatie opgenomen (ADR 0006), alleen bereikbaar via de
footer. De canonieke compliance-index (SBOM, security-scans, lifecycle) wordt hier opgenomen zodra
ticket [#41](https://github.com/pinkroccade/nl-portal/issues/41) is afgerond.

- [Gegevensverwerking en koppelingen](gegevensverwerking.md) — overzicht voor de Functionaris Gegevensbescherming: welke persoonsgegevens
  via welke koppeling stromen, wat NL Portal bewaart en waar de DPIA en het verwerkingsregister rekening mee houden.
- [Normatieve bronnen](normatieve-bronnen.md) — register van de bronnen waaraan NL Portal zich toetst
  (ASVS, RFC's, 5-lagenmodel) met een traceerbaarheidsmatrix van bron naar eis, check en bewijs.
- [ASVS 5.0-verificatierapport: gedeelde runtime met BFF](asvs-5-verificatierapport-bff.md): toetsing van de
  multitenant runtime en de BFF per ASVS-eis, RFC 10017, NL GOV en de DigiD-eisen, met status, bewijs en bevindingen.
- [Loginventaris](loginventaris.md): wat elk onderdeel logt, Redis-uitval zichtbaar en het besluit over Keycloak-gebruikersevents.
- [Verwerkingsregister](verwerkingsregister/index.md): invoer voor het verwerkingsregister en de DPIA van de gemeente, per verwerking van NL Portal.
