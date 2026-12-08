---
status: needs-review
---

# Verzoek

Een verzoek is de informatie en trigger die mogelijk leidt tot het leveren van een product of dienst. Een verzoek kan afkomstig zijn van een klant in de vorm van een natuurlijk persoon, een gemachtigde of een organisatie.

Het formaat van een verzoek is gestandaardiseerd in een JSON formaat. Het verzoek kan worden aangemaakt via een component naar keuze, in veel gevallen een formulierencomponent, maar ook een scanstraat of een zaakafhandelsysteem van een organisatie kunnen verzoeken indienen.

```mermaid
flowchart LR
    verzoek["Verzoek"] --> dossier
    subgraph dossier["ZaakDossier"]
        zaak["Zaak"]
        documenten["Documenten"]
        besluiten["Besluiten"]
        zaakdetail["ZaakDetail"]
        objecten["Gerelateerde ZaakObjecten"]
    end
    dossier --> product["Product"]
```

_Van verzoek via de zaak naar een product_

### Sequence diagram

Indien er documenten (enkelvoudig zaakinformatieobject) horen bij een verzoek, dan worden deze eerst vastgelegd in via de Documenten API. Vervolgens wordt het verzoek ingediend, met daarin verwijzingen naar de bijbehorende documenten. De vastlegging vindt plaats in de Open Object. _Note: mogelijk wordt deze in de toekomst vervangen door een verzoeken API._

De Open Object notificeert de notificatie componenten, die het juiste component in het achterliggende landschap notificeert.

```mermaid
sequenceDiagram
    title Abstract volgordediagram "Verzoek tot Notificatie"
    participant A as Aanvraagcomponent
    participant D as DRC API
    participant O as Objecten API
    participant N as Notificatie API
    activate A
    A->>D: Post bijlagen
    A->>O: Post verzoek (met verwijzing naar bijlagen)
    deactivate A
    activate O
    O->>N: Ik besta!
    deactivate O
    Note over A,N: Vervolgd in "Van Notificatie tot zaak"
```

_Sequence diagram 'verzoek'_
