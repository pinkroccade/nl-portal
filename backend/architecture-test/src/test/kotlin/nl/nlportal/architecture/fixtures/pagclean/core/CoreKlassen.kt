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
package nl.nlportal.architecture.fixtures.pagclean.core

import nl.nlportal.core.koppeling.BegrensdeLijst

/** In de bewijstest het core-pakket: daar mag een ResultPage staan en `next` gelezen worden. */
data class ResultPage<T>(
    val count: Int,
    val next: String? = null,
    val previous: String? = null,
    val results: List<T> = emptyList(),
)

class Pager {
    fun volgende(pagina: nl.nlportal.core.koppeling.ResultPage<String>): String? = pagina.next

    fun items(lijst: BegrensdeLijst<String>): List<String> = lijst.items
}