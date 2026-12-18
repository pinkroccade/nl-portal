# Inventaris koppelingsclients: gedeeld gedrag en gebreken (#1128)

Onderzoeksvraag (issue #1128, epic #1086): lopen alle koppelingsclients door `KoppelingClient` en het register,
lezen ze alle pagina's, slikken ze fouten in, en bevatten ze eigen kopieën of persoonsgegevens in meldingen?

Methode: statische analyse van `backend/` op `feat/zaakbronnen-1086` na #1217 en #1218 (16 december 2026).
De applicatie is niet gestart; de tests zijn niet opnieuw gedraaid. Paden zijn relatief aan `backend/`.
Niets in dit onderzoek is omgezet; de voorgestelde vervolgstappen staan onderaan.

## Conclusie

Alle clients buiten `core` en `bff-authentication` lopen via `KoppelingRegister`/`KoppelingClient`. Alleen
`core` (`KoppelingClient`, `KoppelingRegister`, `KoppelingWebClientFactory`, `KoppelingAutoConfiguration`) en
`bff-authentication/.../BffAuthenticatie.kt` noemen `WebClient`. De ArchUnit-regels bewaken dit en de
paginering: `HttpClientRules` (geen `KoppelingClient` in een veld), `PagineringRegels` met lege ratchets
(`RESULT_PAGE_RATCHET`, `NEXT_RATCHET`, `AFGEKAPT_RATCHET`, `RESULTS_RATCHET`: geen eigen `ResultPage`, niemand
buiten core leest `next`, niemand leest `results` buiten `gebruikerPagineert()`/`bewustEerstePagina()`) en
`BREDE_CATCH_UITZONDERINGEN` voor brede `catch`.

De resterende gebreken waren concreet en klein; ze zijn in aparte PR's aangepakt (zie "Afhandeling").

## Per client

| Module | Via `KoppelingClient`/register | Paginering | Foutafhandeling | Eigen `ResultPage`/foutmapping/status |
|---|---|---|---|---|
| zaken-api | ja (`ZakenApiClient.koppeling()`) | `getAllPages`/`retrieveAll`, zoeken via paginanummer; lijst per pagina voor de gebruiker (`gebruikerPagineert`); substatussen en thema-lijsten waren één pagina (#1124, #1204) | bronfout is `KoppelingException`; geen stille lege lijst (#1206) | nee |
| catalogi-api, besluiten | ja | alle pagina's, `PAGINA_LIMIET` is een fout | `KoppelingException` | nee |
| documenten-api | ja | geen paginalezing in de client | alleen `runCatching { URI }` voor configuratie; ClamAV-ping vangt `IOException` | nee |
| objectenapi | ja | `getObjects` per pagina; `getAlleObjects` (alle pagina's) sinds #1204 | `KoppelingException`; 404 op één object is `null` | nee |
| openklant | ja | alle pagina's (`getAllPages`) | geen brede catch | nee |
| openproduct | ja (4 bestanden) | lijsten per pagina voor de gebruiker (`gebruikerPagineert`); DMN | `findVariableInJson` ving `Exception` en gaf `null` (#1131, nu alleen `PathNotFoundException`) | nee |
| taak | via `ObjectsApiClient` | per pagina voor de gebruiker; alle taken via `getAlleObjects` | `TaakDocumentResource` vangt `Exception` bewust (scanner die niet antwoordt weigert de upload) | nee |
| berichten | via `ObjectsApiClient` | per pagina voor de gebruiker | geen brede catch | nee |
| verificatie | ja (`register.current(KOPPELING)`) | geen paginalezing in de client | vangt `KoppelingException` en geeft een vaste foutmelding zonder oorzaak in het antwoord | nee |
| afval (Diftar) | ja | `getPagesTotGrens`; afgekapt is een weigering (`DiftarUitkomst.Afgekapt`) | toggle-evaluatie faalt naar uit (bewust, alleen klassenaam gelogd) | nee |
| payment-direct | ja | geen paginalezing in de client | `DirectPaymentService` logt per soort en gooit opnieuw; webhook vangt `IllegalArgumentException` en `SignatureValidationException` gericht | nee |
| haalcentraal-brp, kvk | ja (`KoppelingRegister` in de service) | n.v.t. | geen brede catch | nee |

## Gebreken en afhandeling

| Gebrek | Bron | Afhandeling |
|---|---|---|
| Substatussen lazen alleen pagina 1 | `ZakenApiService.getZaakSubStatussen` | #1124 |
| Thema-zaken en thema-taken lazen één pagina (999 respectievelijk 20) en filterden taken tegen die ene pagina | `OpenProductService.getThemaZaken`/`getThemaTaken` | #1204 |
| Onleesbare DMN-variabele gaf stil `null` | `OpenProductDmnService.findVariableInJson` | #1131 (gemerged) |
| Testfixtures met een verdwaalde `next` naar een andere host verborgen de bovenstaande gebreken | `get-zaken.json`, `get-taken.json`, `ZaakQueryIT` | meegenomen in #1124 en #1204 |

Geen gebrek, wel bewuste keuze (vastgelegd in `BREDE_CATCH_UITZONDERINGEN` of in ADR 0030): de brede
catches in `AfvalService`, `ClientAssertion`, `JwkSetBron`, `DirectPaymentService` en `TaakDocumentResource`;
`gebruikerPagineert()` waar de inwoner zelf pagina's kiest.

## Persoonsgegevens in antwoorden en meldingen

Niet uitputtend onderzocht. Wat is gezien: `VerificatieService` geeft een vaste melding (`FOUTMELDING_AANMAKEN`,
`FOUTMELDING_CONTROLEREN`) in plaats van de bronfout; `AfvalService` logt alleen de klassenaam omdat een melding
een adres kan bevatten; `KoppelingException` draagt een correlatie-ID in plaats van bronbody. Niet nagelopen:
logregels met domeinobjecten in `openklant` en `haalcentraal-brp`. Dat is onbekend, niet nul.

## Voorgestelde vervolgstappen

Geen: de gevonden gebreken zijn afgehandeld. Wel de moeite van een eigen onderzoek: persoonsgegevens in logregels
van `openklant`, `haalcentraal-brp` en `kvk`.
