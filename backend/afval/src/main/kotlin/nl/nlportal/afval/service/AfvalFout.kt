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
package nl.nlportal.afval.service

import nl.nlportal.core.fout.BekendeFout
import nl.nlportal.core.fout.BekendeFoutException

/**
 * De fouten van de AfvalService (ticket #930). Elke fout heeft een vaste [code] voor de GraphQL-afhandeling en een vaste
 * [melding]: de melding noemt nooit een adres, BSN, belastingjaar, datum of tekst van een bron, want die kunnen persoonsgegeven
 * bevatten. De service is de enige controle op het eigen woonadres; deze fouten zijn de weigeringen.
 */
enum class AfvalFout(
    override val code: String,
    override val melding: String,
) : BekendeFout {
    ALLEEN_VOOR_BURGER("AFVAL_ALLEEN_VOOR_BURGER", "Afvalverbruik is alleen beschikbaar voor inwoners."),
    NIET_BIJ_MACHTIGING("AFVAL_NIET_BIJ_MACHTIGING", "Afvalverbruik is niet beschikbaar als u namens iemand anders bent ingelogd."),
    GEEN_ADRES("AFVAL_GEEN_ADRES", "Er is geen woonadres in de gemeente bekend."),
    INSCHRIJFDATUM_ONTBREEKT("AFVAL_INSCHRIJFDATUM_ONTBREEKT", "De datum waarop u op dit adres bent ingeschreven, is niet bekend."),
    PERIODE_ONGELDIG("AFVAL_PERIODE_ONGELDIG", "Dit belastingjaar is niet beschikbaar."),
    ADRES_ONBEKEND("AFVAL_ADRES_ONBEKEND", "Voor uw adres is geen afvalverbruik bekend."),
}

/**
 * Een weigering van de AfvalService. Het bericht is de vaste melding van [fout]; er is bewust geen `cause`, zodat een tekst
 * van een bron (die persoonsgegevens kan bevatten) nooit via deze uitzondering naar buiten komt.
 */
class AfvalException(
    override val fout: AfvalFout,
) : BekendeFoutException(fout)