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
package nl.nlportal.core.fout

/**
 * Een bekende fout: een verwachte weigering met een vaste [code] en een vaste [melding] zonder persoonsgegevens. Omdat
 * beide vast zijn, mogen ze naar de browser: GraphQL geeft de melding en `extensions.code` met de code. Een module beschrijft
 * haar weigeringen als een enum die deze interface implementeert en gooit ze als een [BekendeFoutException].
 */
interface BekendeFout {
    /** De vaste code van de fout, bijvoorbeeld `AFVAL_GEEN_ADRES`; de frontend herkent de weigering aan deze code. */
    val code: String

    /** De vaste melding van de fout, zonder persoonsgegevens of tekst van een bron. */
    val melding: String
}

/**
 * De uitzondering van een [BekendeFout]. Het bericht is de vaste [BekendeFout.melding]; er is bewust geen `cause`, zodat
 * een tekst van een bron (die persoonsgegevens kan bevatten) nooit via deze uitzondering naar buiten komt.
 */
open class BekendeFoutException(
    open val fout: BekendeFout,
) : RuntimeException(fout.melding)