---
description: Hoe je met witlijsten bepaalt welke documenten een inwoner te zien krijgt en welke uploads zijn toegestaan, per tenant in het tenantbestand.
---

# Document filtering

Het is mogelijk om te bepalen welke Documenten een gebruiker te zien krijgt. Documenten worden gefilterd voor dat ze geretourneerd worden. Dezelfde witlijsten gelden bij het downloaden van een document (zaken, berichten en elke andere afnemer van de documenten-API): een document buiten de witlijsten geeft bij een download dezelfde weigering als een document dat niet bestaat, ook als de aanvrager de URL of het id kent.

## Configuratie

Deze functionaliteit maakt gebruik van twee witlijsten in de moduleconfiguratie van de tenant, in het tenantbestand onder
`modules.documenten-api`. Beide hebben hun eigen [opties en standaardwaarden](#opties); de standaardwaarden gelden als een
witlijst niet is ingesteld. Elke tenant heeft zijn eigen witlijsten.

1. `modules.documenten-api.statusWitlijst`
2. `modules.documenten-api.vertrouwelijkheidsaanduidingWitlijst`

### Opties

De volgende opties zijn van toepassing bij de whitelists en zijn gebaseerd op de 
[enkelvoudiginformatieobject](https://openzaak.ritense.opengem.nl/documenten/api/v1/schema/#tag/enkelvoudiginformatieobjecten)
Documenten API specificatie.

| Status           | Standaardwaarde |
|------------------|:---------------:|
| ter_vaststelling |                 |
| in_bewerking     |                 |
| definitief       |        X        |
| gearchiveerd     |        X        |

| Vertrouwelijkheidaanduiding | Standaardwaarde |
|-----------------------------|:---------------:|
| openbaar                    |        X        |
| beperkt_openbaar            |        X        |
| intern                      |        X        |
| zaakvertrouwelijk           |        X        |
| vertrouwelijk               |                 |
| confidentieel               |                 |
| geheim                      |                 |
| zeer_geheim                 |                 |

### Uploads

Ook uploads worden per tenant begrensd, onder `modules.documenten-api`:

- `maximaleUploadgrootteBytes`: de grootste toegestane upload in bytes. Standaard 10485760 (10 MiB). Een grotere upload geeft HTTP 413 met de code `BESTAND_TE_GROOT`; de inwoner leest: "Dit bestand is te groot. Kies een kleiner bestand." Waarde nul of lager weigert het opstarten.
- `toegestaneMimeTypes`: de toegestane mimetypes, vastgesteld op de inhoud van het bestand. Weglaten geeft een standaardlijst (pdf, png, jpeg, platte tekst en gangbare Word- en Excel-formaten). Een lege lijst weigert het opstarten van de tenant: niets toegestaan is een vergissing, geen instelling. Een upload van een ander type geeft HTTP 400 met de code `MIME_TYPE_NIET_TOEGESTAAN`; de inwoner leest: "Dit type bestand kan niet worden geüpload. Kies een ander bestandstype."
- Virusscan: vindt ClamAV een virus in een upload, dan geeft de backend HTTP 400 met de code `VIRUS_GEVONDEN`. De inwoner leest: "Dit bestand kan niet worden verwerkt omdat onze antivirusscanner het als verdacht signaleert. Probeer een ander bestand." De naam van het virus staat niet in het antwoord en komt niet bij de inwoner. Zonder bereikbare scanner volgt HTTP 503 met `VIRUSSCAN_NIET_BESCHIKBAAR`; de inwoner leest: "Het bestand kan nu niet worden gecontroleerd. Probeer het later opnieuw." Bij een 403 `GEEN_TOEGANG` leest de inwoner de gedeelde tekst "U heeft geen toegang tot deze gegevens of dit document." De teksten staan in de vertaalbestanden van de frontend (`fout.<uitkomst>`, nl-NL en en-GB).
- `auteur`: de auteur die elk geüpload document in de Documenten-API krijgt, voor alle uploads van de tenant gelijk. Optioneel; weglaten geeft `Aanvrager via NL Portal`. Hoogstens 200 tekens (de grens van de Documenten-API); een lege of te lange waarde weigert het opstarten. Het portaal zet nooit het BSN of een andere identificatie van de inwoner in dit veld: de koppeling met de inwoner loopt via de zaak of taak, niet via de auteur. Een upload zonder ingelogde gebruiker bestaat niet en valt dus ook niet terug op een andere auteur.

### Voorbeeld

Het volgende stuk tenantbestand legt de standaardwitlijsten vast. Wees terughoudend met uitbreiden: neem `geheim` en `zeer_geheim` niet op, tenzij de gemeente dat bewust wil. De
documenten-API zelf (URL en authenticatie) staat als koppeling onder `koppelingen`; `documentApis` noemt die koppelingen bij naam
en `standaardDocumentApi` kiest de koppeling voor uploads.

```yaml
koppelingen:
    documenten-api:
        url: https://open-zaak.example.nl/documenten/api/v1
        auth:
            type: zgw-jwt
            clientId: nl-portal
            secret: 00000099000000000001.documenten-api-secret
modules:
    documenten-api:
        standaardDocumentApi: documenten-api
        documentApis:
            documenten-api:
                rsin: "051845623"
                documentTypeUrl: https://open-zaak.example.nl/catalogi/api/v1/informatieobjecttypen/36e40d95-e411-4884-b08f-e5864ec8167f
        auteur: Aanvrager via NL Portal
        vertrouwelijkheidsaanduidingWitlijst: [openbaar, beperkt_openbaar, intern, zaakvertrouwelijk]
        statusWitlijst: [definitief, gearchiveerd]
```

Een document-URL uit een bron (bijvoorbeeld een bijlage van een bericht) hoort bij de document-API waarvan de basis-URL een exact
voorvoegsel van de URL is (schema, host, poort en pad op segmentgrens). Valt de URL onder geen enkele of onder meer dan een document-API van de
tenant, dan weigert de module hem. Gebruik dus verschillende basis-URL's voor verschillende document-API's van een tenant. De
Documenten API staat per tenant aan via `permission.documentenapis.enabled` en `modules.documenten-api`.
