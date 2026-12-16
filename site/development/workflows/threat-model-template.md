# Threat-model werkblad (STRIDE)

Kopieer dit bestand (bijv. naar een PR-beschrijving of een issue) bij het toevoegen van een
nieuwe externe integratie of een nieuwe trust-boundary. Gebruik de trust-boundaries uit
[`site/likec4`](../../architectuur/c4-model.md) (view `index`, C1) als startpunt — elke pijl in dat diagram is een
boundary die dit werkblad verdient.

## Integratie / wijziging

- **Wat**: _naam van de nieuwe integratie of wijziging_
- **Trust-boundary**: _welke pijl in `site/likec4` view `index` is dit, of welke nieuwe pijl komt
  erbij?_
- **Data die de boundary oversteekt**: _welke velden/gegevenscategorieën (bijv. BSN, BRP-gegevens,
  documentinhoud)?_
- **Doelbinding (verplicht)**: welke persoonsgegevens gaan naar een externe partij, en klopt dat voor de gemeente van
  de tenant? Voorbeeld: in epic #616 ging het adres van een inwoner van een andere gemeente naar de Diftar van deze
  gemeente (zie #1042).
- **Foutafhandeling (verplicht)**: wordt elke fout van de koppeling in de GraphQL-foutafhandeling naar een eigen
  foutcode gemapt, zodat nooit `ONBEKENDE_FOUT` met stacktrace ontstaat?

## STRIDE

| Categorie | Vraag | Van toepassing? | Mitigatie |
|---|---|---|---|
| **S**poofing | Kan de andere partij zich voordoen als iemand anders (bijv. een vervalst OIDC-token, een nagemaakte ZGW-bron)? | | |
| **T**ampering | Kan data onderweg of bij de bron worden gemanipuleerd zonder dat NL Portal het merkt? | | |
| **R**epudiation | Kan een actie (bijv. een ingediend verzoek) achteraf worden ontkend bij gebrek aan logging? | | |
| **I**nformation disclosure | Kan deze boundary gevoelige data lekken (aan de verkeerde klant, in een log, in een foutmelding)? | | |
| **D**enial of service | Kan deze integratie NL Portal (of andandersom het externe systeem) laten vastlopen bij misbruik of overbelasting? | | |
| **E**levation of privilege | Kan een klant/ketenpartner iets zien of doen dat niet bij zijn rol hoort via deze boundary? | | |

## Besluit

- **Risiconiveau**: Laag / Midden / Hoog
- **Vervolgstap**: _nieuwe ADR nodig (`site/development/adr`)? Extra test? Alleen documenteren in
  `site/architectuur/arc42/08-dwarsdoorsnede-concepten.md`?_

## Aangenomen inbreuk (P-18)

Beantwoord per relevant scenario; schrijf "n.v.t." met een reden als het niet speelt
([ADR 0032](../adr/0032-assume-breach-als-aanvulling-op-asvs.md)).

| Scenario | Beperken: blast radius | Ontdekken: signaal zonder persoonsgegevens | Herstellen: intrekken en roteren |
|---|---|---|---|
| Overgenomen pod | | | |
| Gestolen sessie van een burger | | | |
| Gelekt tenantgeheim of -configuratie | | | |
| Besmette afhankelijkheid of image | | | |
| Overgenomen buurcomponent (Keycloak, gateway, Redis) | | | |
