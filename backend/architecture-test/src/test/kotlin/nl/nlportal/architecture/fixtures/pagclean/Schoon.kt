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
package nl.nlportal.architecture.fixtures.pagclean

import nl.nlportal.core.koppeling.BegrensdeLijst
import nl.nlportal.core.koppeling.Pagina
import nl.nlportal.core.koppeling.ResultPage

/** Een eigen antwoordtype dat `Pagina` implementeert mag: de pager leest `next`, de module niet. */
data class EigenAntwoord(
    override val items: List<String>,
    override val next: String?,
) : Pagina<String>

/** Een interface met een standaardgetter voor `next` (zoals de Diftar-antwoorden): Kotlin delegeert er via `getNext` en `access$getNext` naartoe. */
interface MetStandaardNext : Pagina<String> {
    val volgende: String?

    override val next: String?
        get() = volgende
}

data class StandaardAntwoord(
    override val items: List<String>,
    override val volgende: String?,
) : MetStandaardNext

class Schoon {
    /** Leest alleen de inhoud van één pagina, niet `next`. */
    fun aantal(pagina: ResultPage<String>): Int = pagina.count + pagina.results.size

    /** Onderscheidt Volledig van Afgekapt. */
    fun alsDomein(lijst: BegrensdeLijst<String>): List<String>? =
        when (lijst) {
            is BegrensdeLijst.Volledig -> lijst.items
            is BegrensdeLijst.Afgekapt -> null
        }
}