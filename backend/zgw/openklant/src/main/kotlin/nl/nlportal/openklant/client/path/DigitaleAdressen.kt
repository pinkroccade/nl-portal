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
import nl.nlportal.openklant.client.domain.OpenKlant2DigitaleAdres
import nl.nlportal.openklant.client.domain.OpenKlant2DigitaleAdresUpdate
import nl.nlportal.openklant.client.domain.OpenKlant2DigitaleAdressenFilters
import nl.nlportal.openklant.client.domain.ResultPage
import java.util.UUID

class DigitaleAdressen(
    val client: OpenKlant2KlantinteractiesClient,
) : KlantInteractiesPath() {
    override val path: String = "/digitaleadressen"

    suspend fun get(searchFilters: List<Pair<OpenKlant2DigitaleAdressenFilters, Any>>? = null): List<OpenKlant2DigitaleAdres> =
        client
            .koppeling()
            .get<ResultPage<OpenKlant2DigitaleAdres>>(path, searchFilters.query(), CRS_HEADERS)
            .results

    suspend fun get(uuid: UUID): OpenKlant2DigitaleAdres = client.koppeling().get("$path/$uuid", headers = CRS_HEADERS)

    suspend fun create(digitaleAdres: OpenKlant2DigitaleAdres): OpenKlant2DigitaleAdres = client.koppeling().post(path, digitaleAdres, CRS_HEADERS)

    suspend fun patch(digitaleAdres: OpenKlant2DigitaleAdresUpdate): OpenKlant2DigitaleAdres = client.koppeling().put("$path/${digitaleAdres.uuid}", digitaleAdres, typeReferentie(), CRS_HEADERS)

    suspend fun delete(uuid: UUID) = client.koppeling().delete("$path/$uuid", CRS_HEADERS)
}