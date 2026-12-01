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
package nl.nlportal.openklant.client.path

import nl.nlportal.core.koppeling.get
import nl.nlportal.core.koppeling.post
import nl.nlportal.core.koppeling.typeReferentie
import nl.nlportal.openklant.client.OpenKlant2KlantinteractiesClient
import nl.nlportal.openklant.client.OpenKlant2KlantinteractiesClient.Companion.CRS_HEADERS
import nl.nlportal.openklant.client.domain.OpenKlant2PartijIdentificator
import nl.nlportal.openklant.client.domain.OpenKlant2PartijIdentificatorenFilters
import nl.nlportal.openklant.client.domain.ResultPage
import java.util.UUID

class PartijIdentificatoren(
    val client: OpenKlant2KlantinteractiesClient,
) : KlantInteractiesPath() {
    override val path: String = "/partij-identificatoren"

    suspend fun get(searchFilters: List<Pair<OpenKlant2PartijIdentificatorenFilters, Any>>? = null): List<OpenKlant2PartijIdentificator> =
        client
            .koppeling()
            .get<ResultPage<OpenKlant2PartijIdentificator>>(path, searchFilters.query(), CRS_HEADERS)
            .results

    suspend fun create(partijIdentificatorRequest: OpenKlant2PartijIdentificator): OpenKlant2PartijIdentificator = client.koppeling().post(path, partijIdentificatorRequest, CRS_HEADERS)

    suspend fun put(partijIdentificatorRequest: OpenKlant2PartijIdentificator): OpenKlant2PartijIdentificator = client.koppeling().put("$path/${partijIdentificatorRequest.uuid}", partijIdentificatorRequest, typeReferentie(), CRS_HEADERS)

    suspend fun delete(uuid: UUID) = client.koppeling().delete("$path/$uuid", CRS_HEADERS)
}