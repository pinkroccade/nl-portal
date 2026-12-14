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
package nl.nlportal.architecture.fixtures.pagvio

import nl.nlportal.core.koppeling.BegrensdeLijst
import nl.nlportal.core.koppeling.Pagina
import nl.nlportal.core.koppeling.ResultPage as CoreResultPage

/** Een eigen paginavorm met de naam ResultPage. */
data class ResultPage<T>(
    val count: Int,
    val next: String? = null,
    val results: List<T> = emptyList(),
)

/** Een kopie van de paginavorm onder een andere naam. */
data class EigenKopie<T>(
    val count: Int,
    val next: String?,
    val previous: String?,
    val results: List<T>,
)

/** Leest zelf `next`: een eigen lus. */
class LeestNext {
    fun volgende(pagina: CoreResultPage<String>): String? = pagina.next

    fun volgendeVanPagina(pagina: Pagina<String>): String? = pagina.next
}

/** Gebruikt de items van een lijst die afgekapt kan zijn als volledige lijst. */
class LeestAfgekapt {
    fun items(lijst: BegrensdeLijst<String>): List<String> = lijst.items

    fun itemsVanAfgekapt(lijst: BegrensdeLijst.Afgekapt<String>): List<String> = lijst.items
}

/** Staat in de bewijstest op de ratchet-lijst. */
class OpDeRatchet {
    fun volgende(pagina: CoreResultPage<String>): String? = pagina.next

    fun items(lijst: BegrensdeLijst<String>): List<String> = lijst.items
}