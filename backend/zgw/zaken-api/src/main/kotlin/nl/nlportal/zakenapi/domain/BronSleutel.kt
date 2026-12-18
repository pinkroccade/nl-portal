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

import com.fasterxml.jackson.annotation.JsonIgnore

/**
 * De sleutel van een zaakbron in `modules.zaken.bronnen`. Een [BronSleutel] is altijd een sleutel; "geen sleutel" is een `null` van het type
 * `BronSleutel?` en heeft op de ingangen (route, GraphQL-argument) één betekenis: de hoofdbron (`ZaakBronnen.bronOfHoofdbron`). Dat een
 * sleutel bij de tenant bestaat, controleert alleen `ZaakBronnen`.
 */
@JvmInline
value class BronSleutel(
    val waarde: String,
) {
    override fun toString(): String = waarde
}

/**
 * Een object dat een bron heeft gelezen en dat de sleutel van die bron draagt (ZB-Z3), zodat een vervolgresolver bij dezelfde bron
 * uitkomt. De bron zet de sleutel na het lezen via [metBron]; een antwoord van de bron kan hem nooit zetten.
 *
 * Een nieuw type dat bij een bron hoort implementeert dit en kan daardoor alleen via `ZaakBronnen.vanBron` bij zijn bron komen en alleen
 * door `ZgwZaakBron` als gelezen worden afgeleverd.
 */
interface BronGebonden<T : BronGebonden<T>> {
    /** De bron die het object las; `null` voor een object dat nog niet door een bron is gelezen. */
    val bron: BronSleutel?

    /** Een kopie met [bron] gezet. */
    fun metBron(bron: BronSleutel): T

    /** De bron van een gelezen object; een object zonder bron is een programmeerfout, nooit de hoofdbron. */
    @get:JsonIgnore
    val vereisteBron: BronSleutel
        get() = checkNotNull(bron) { "Een object zonder bron" }
}