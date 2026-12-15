/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.zakenapi.client.request

import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.client.ZakenApiClient.Companion.ZAKEN_PAD
import nl.nlportal.zakenapi.domain.Zaak
import java.util.UUID

class ZakenImpl(
    val zakenApiClient: ZakenApiClient,
) : Zaken {
    override fun get(id: UUID): GetZaak = GetZaakImpl(zakenApiClient, id)
}

class GetZaakImpl(
    val zakenApiClient: ZakenApiClient,
    val id: UUID,
) : GetZaak {
    override suspend fun retrieve(): Zaak = zakenApiClient.haal("$ZAKEN_PAD/zaken/$id")
}