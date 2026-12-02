/*
 * Copyright 2015-2024 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.openproduct.client.path

import nl.nlportal.openproduct.client.domain.OpenProductFilters

/** Wat OpenProduct vraagt voor de coördinaten van geometrie; stond voorheen als standaardheader op de client. */
val CRS_HEADERS = mapOf("Accept-Crs" to "EPSG:4326", "Content-Crs" to "EPSG:4326")

open class OpenProductPath {
    open val path: String = "/"

    /** De filters als queryparameters van de koppeling; een filter dat vaker voorkomt geeft meerdere waarden. */
    protected fun List<Pair<OpenProductFilters, Any>>?.query(): Map<String, List<String>> =
        this
            .orEmpty()
            .groupBy({ it.first.toString() }, { it.second.toString() })
}