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
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.client.domain.OpenProductContentElement
import nl.nlportal.openproduct.client.domain.OpenProductProductType
import nl.nlportal.openproduct.client.domain.OpenProductProductTypesFilters
import nl.nlportal.openproduct.client.domain.ResultPage
import java.util.UUID

class ProductTypes(
    val client: OpenProductTypeClient,
) : OpenProductPath() {
    override val path: String = "/producttypen"

    suspend fun get(
        searchFilters: List<Pair<OpenProductProductTypesFilters, Any>>? = null,
        language: String? = null,
    ): ResultPage<OpenProductProductType> = client.koppeling().get(path, searchFilters.query(), CRS_HEADERS + taalHeader(language))

    suspend fun get(
        id: UUID,
        language: String? = null,
    ): OpenProductProductType? = client.koppeling().get("$path/$id", headers = CRS_HEADERS + taalHeader(language))

    suspend fun get(id: UUID): List<OpenProductContentElement> = client.koppeling().get("$path/$id/content", headers = CRS_HEADERS)

    private fun taalHeader(language: String?): Map<String, String> = language?.let { mapOf("Accept-Language" to it) }.orEmpty()
}