/*
 * Copyright 2026 PinkRoccade Local Government B.V.
 *
 * Licensed under EUPL, Version 1.2 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package nl.nlportal.zakenapi.domain

/**
 * Een zaakbron die bij deze aanvraag niet antwoordde: de lijst is dan mogelijk onvolledig (ZB-F1). Bewust alleen het label voor de
 * inwoner, een referentie voor de helpdesk en een reden uit een gesloten opsomming: nooit de sleutel of koppelingsnaam van de bron, een
 * melding of probleembeschrijving van de bron, een URL of een identiteit (ZB-F2, ZB-F3).
 *
 * @property bronlabel de naam van de bron voor de inwoner (`modules.zaken.bronnen[].label`), in de taal van de aanvraag.
 * @property correlatieId staat ook in de logregel van de mislukte aanroep.
 */
data class OntbrekendeBron(
    val bronlabel: String,
    val correlatieId: String,
    val reden: OntbrekendeBronReden,
)

/** Waarom een bron ontbreekt, grof genoeg om geen details van de bron prijs te geven. */
enum class OntbrekendeBronReden {
    /** Netwerk, een storing van de bron, een onbruikbaar antwoord, een volle bulkhead of een open breaker. */
    NIET_BEREIKBAAR,

    /** De bron antwoordde niet binnen de deadline van deze bron. */
    TE_TRAAG,

    /** De bron weigerde de koppeling (401 of 403) of de URL viel buiten de koppeling van de bron. */
    GEWEIGERD,

    /** De bron heeft meer zaken of pagina's dan het overzicht aankan. */
    TE_GROOT,
}