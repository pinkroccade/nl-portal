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
import nl.nlportal.core.util.uitBron
import nl.nlportal.openklant.client.OpenKlant2KlantinteractiesClient
import nl.nlportal.openklant.client.OpenKlant2KlantinteractiesClient.Companion.CRS_HEADERS
import nl.nlportal.openklant.client.domain.OpenKlant2Partij
import nl.nlportal.openklant.client.domain.OpenKlant2PartijenFilters
import nl.nlportal.openklant.client.domain.ResultPage
import java.util.UUID

class Partijen(
    val client: OpenKlant2KlantinteractiesClient,
) : KlantInteractiesPath() {
    override val path = "/partijen"

    suspend fun get(searchFilters: List<Pair<OpenKlant2PartijenFilters, Any>>? = null): List<OpenKlant2Partij> =
        client
            .koppeling()
            .get<ResultPage<OpenKlant2Partij>>(path, searchFilters.query(), CRS_HEADERS)
            .results

    suspend fun get(partijId: UUID): OpenKlant2Partij = client.koppeling().get(pad(partijId), headers = CRS_HEADERS)

    suspend fun create(partijRequest: OpenKlant2Partij): OpenKlant2Partij = client.koppeling().post(path, partijRequest, CRS_HEADERS)

    suspend fun put(partij: OpenKlant2Partij): OpenKlant2Partij = client.koppeling().put(pad(partij.uuid.uitBron("Een partij zonder uuid kan niet worden bijgewerkt")), partij, typeReferentie(), CRS_HEADERS)

    suspend fun delete(uuid: UUID) = client.koppeling().delete(pad(uuid), CRS_HEADERS)

    private fun pad(uuid: UUID) = "$path/$uuid"
}