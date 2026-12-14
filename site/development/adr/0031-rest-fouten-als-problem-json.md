# 31. REST-fouten als `application/problem+json`

## Status

Geaccepteerd op 2026-12-14 (#1151). De eigenaar heeft het besluit en de open punten onderaan beoordeeld. Hoort bij
[ADR 0030](0030-koppelingen-een-implementatie-per-gedrag.md) (rij "REST-foutvorm" onder "Afwijkingen en spanningen") en bij
principe P-10 in het [register](../../architectuur/principes.md).

## Context

`RestFaalbeleid` antwoordde met `application/json` en `{code, correlatieId}`. De NLGov REST API Design Rules (regel
`/core/error-handling/problem-details`, versie 2.2.3) eisen bij een 4xx of 5xx `application/problem+json` met `status`, `title`
en `detail` (RFC 9457). `ModuleGateWebFilter` deed dat al; de REST-handlers niet. Het
[onderzoek](../research/architectuurprincipes-standaarden-koppelingen.md) (§2.3 en §2.5) beschrijft de regels en de spanning.

## Beslissing

1. **Een fout van een REST-endpoint is `application/problem+json`** met `status` (gelijk aan de HTTP-status, RFC 9457 §3.1.2),
   `title` en `detail`, aangevuld met `code` en `correlatieId` als extension members op het hoogste niveau (RFC 9457 §3.2: clients
   negeren onbekende extensies). `detail` is een vaste zin en bevat nooit een bronwaarde, token, stacktrace of persoonsgegeven
   (ASVS 16.5.1, RFC 9457 §3.1.4 en §5).
2. **Eén plek.** `RestProbleem.probleem(status, code, title, detail, correlatieId)` in `core.koppeling` bouwt het antwoord en
   `RestFaalbeleid` gebruikt het voor alle handlers; een handler maakt zelf geen foutbody.
3. **De codes blijven die van `foutcodes.snapshot`** (dezelfde bron voor GraphQL en REST). Nieuw voor REST: `ONBEKENDE_FOUT` voor
   een `ResponseStatusException` met een andere status dan 401, 403 of 404 (bijvoorbeeld 400 bij een ongeldige UUID in het pad);
   401, 403 en 404 geven `GEEN_TOEGANG`. De status blijft behouden.
4. **Bewust niet aangepast** (geen foutantwoord voor de inwoner of de frontend): `BackchannelLogoutController` (OIDC
   Back-Channel Logout-protocol voor een IdP), `SessieController` (geen foutbody; een 401 komt van de securityketen),
   `FrontendConfigurationResource` en `PingResource` (geen fout), `DirectPaymentController` (server-naar-server-webhook van de
   betaalprovider; protocolgedrag) en de fouten van de securityketen (anonieme 401, CSRF-403).

## Gevolgen voor de frontend

Geen. De frontend leest bij een REST-fout alleen de HTTP-status (`useDownload`, `vertaalRestStatus` in `fout-taxonomie.ts`,
`FormIoUploader` kijkt naar `response.ok`); geen enkele plek parset de body, en de statussen zijn gelijk gebleven. `code` en
`correlatieId` staan op dezelfde sleutelnaam. Een toekomstige frontend die de body leest, kan `code` en `correlatieId` gebruiken
voor een zichtbaar referentienummer (ADR 0028).

## Overwogen alternatieven

- **Het oude formaat houden en de afwijking uitleggen (P-09).** Afgewezen: de Design Rules zijn voor de eigen frontend ook
  nuttig (een standaard foutvorm, een `status` in de body) en het kost weinig, omdat de frontend de body niet leest.
- **Geen extension members, alleen `type` met een URN.** Afgewezen: `code` en `correlatieId` zijn de sleutels waarmee beheer een
  fout terugvindt (twee lagen foutcode, ADR 0030 besluit 6).

## Consequenties

- Een nieuwe REST-handler erft `RestFaalbeleid` en geeft geen eigen foutbody; de contracttest `RestFaalbeleidTest` toetst
  mediatype, `status`, `title`, `detail`, `code` en `correlatieId` en dat er niets lekt.
- ArchUnit kan niet zien welk mediatype een handler teruggeeft; de toetsing is die contracttest plus een reviewpunt (P-10).

## Nog niet geverifieerd

- Of Jackson in de volledige applicatie een `ProblemDetail` met `code` en `correlatieId` als top-level members serialiseert; alleen
  met `WebTestClient.bindToController` aangetoond.
- De integratietests `BerichtDocumentResourceIT` en `ZaakDocumentResourceIT` (Docker) zijn niet gedraaid; ze controleren alleen
  statuscodes en een `detail` van `ModuleGateWebFilter`, dat niet is gewijzigd.
- `TaakDocumentResource` geeft bij een gevonden virus `application/problem+json` met status 400 en de code `VIRUS_GEVONDEN` (#1176); de virusnaam staat niet in het antwoord. De status 400 sluit aan bij `MIME_TYPE_NIET_TOEGESTAAN`; deze ADR schrijft per code geen status voor.
- De Design Rules 2.2.3 en de lijst van Forum Standaardisatie: wat precies is besloten over 2.2 is niet vastgesteld.
