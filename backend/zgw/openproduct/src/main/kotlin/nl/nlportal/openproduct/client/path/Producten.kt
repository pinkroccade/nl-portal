/*
 * Copyright 2015-2025 Den Haag, Ritense, the Netherlands.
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

import nl.nlportal.core.koppeling.get
import nl.nlportal.core.koppeling.getAllPages
import nl.nlportal.core.koppeling.typeReferentie
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.domain.OpenProductProduct
import nl.nlportal.openproduct.client.domain.OpenProductProductUpdate
import nl.nlportal.openproduct.client.domain.OpenProductProductenFilters
import nl.nlportal.core.koppeling.ResultPage
import java.util.UUID

class Producten(
    val client: OpenProductClient,
) : OpenProductPath() {
    override val path: String = "/producten"

    suspend fun get(searchFilters: List<Pair<OpenProductProductenFilters, Any>>? = null): ResultPage<OpenProductProduct> = client.koppeling().get(path, searchFilters.query(), CRS_HEADERS)

    /** Alle pagina's van de lijst (volledig of een KoppelingException met soort PAGINA_LIMIET); de pager van de koppeling volgt `next` onder de basis-URL. */
    suspend fun getAll(searchFilters: List<Pair<OpenProductProductenFilters, Any>>? = null): List<OpenProductProduct> = client.koppeling().getAllPages(path, searchFilters.query(), CRS_HEADERS)

    suspend fun get(id: UUID): OpenProductProduct? = client.koppeling().get("$path/$id", headers = CRS_HEADERS)

    suspend fun patch(productUpdate: OpenProductProductUpdate): OpenProductProduct? = client.koppeling().patch("$path/${productUpdate.uuid}", productUpdate, typeReferentie<OpenProductProduct>(), CRS_HEADERS)
}