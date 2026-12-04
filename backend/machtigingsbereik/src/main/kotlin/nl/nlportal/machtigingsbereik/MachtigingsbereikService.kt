/*
 * Copyright 2015-2023 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.machtigingsbereik

import nl.nlportal.portal.authentication.domain.PortalAuthentication
import java.util.UUID

/**
 * Tijdelijke laag over [Machtigingsbereik] zodat de aanroepers (zaken-api, taak, openproduct) nog via de oude methoden werken;
 * stap 2 van #845 migreert ze naar [Machtigingsbereik.voor] en verwijdert deze klasse.
 *
 * De methoden zijn `suspend`: het bereik hangt van de tenant uit de coroutinecontext af. Let op: een `null` of lege lijst bij
 * [zaakTypes], [taakTypes], [productTypes] en [filterAllowedProductTypes] is hier niet meer eenduidig "onbeperkt" (lege lijst =
 * niets toegestaan); de aanroepers behandelen dat nog als geen filter. Dat is de reden dat ze naar [Bereik] moeten.
 */
class MachtigingsbereikService(
    private val machtigingsbereik: Machtigingsbereik,
) {
    /** `null` bij onbeperkt, anders de toegestane zaaktypen (leeg: niets). */
    suspend fun zaakTypes(authentication: PortalAuthentication): List<UUID>? = machtigingsbereik.voor(authentication).zaaktypen?.toList()

    suspend fun taakTypes(authentication: PortalAuthentication): List<String>? = machtigingsbereik.voor(authentication).taaktypen?.toList()

    suspend fun productTypes(authentication: PortalAuthentication): List<UUID>? = machtigingsbereik.voor(authentication).producttypen?.toList()

    suspend fun isAllowedZaakType(
        authentication: PortalAuthentication,
        zaakTypeUUID: UUID,
    ): Boolean = machtigingsbereik.voor(authentication).staatToeZaaktype(zaakTypeUUID)

    /** Waar als minstens één van de zaaktypen is toegestaan. */
    suspend fun isAllowedZaakTypes(
        authentication: PortalAuthentication,
        zaakTypeUUIDs: List<UUID>,
    ): Boolean {
        val bereik = machtigingsbereik.voor(authentication)
        return bereik.zaaktypen == null || bereik.filterZaaktypen(zaakTypeUUIDs).isNotEmpty()
    }

    suspend fun isAllowedTaakType(
        authentication: PortalAuthentication,
        taakType: String,
    ): Boolean = machtigingsbereik.voor(authentication).staatToeTaaktype(taakType)

    suspend fun isAllowedProductType(
        authentication: PortalAuthentication,
        productTypeUUID: UUID,
    ): Boolean = machtigingsbereik.voor(authentication).staatToeProducttype(productTypeUUID)

    /** Waar als minstens één van de producttypen is toegestaan. */
    suspend fun isAllowedProductTypes(
        authentication: PortalAuthentication,
        productTypeUUIDs: List<UUID>? = emptyList(),
    ): Boolean {
        val bereik = machtigingsbereik.voor(authentication)
        return bereik.producttypen == null || bereik.filterProducttypen(productTypeUUIDs.orEmpty()).isNotEmpty()
    }

    /** Zonder gevraagde producttypen alle toegestane (bij onbeperkt: geen); anders de gevraagde die zijn toegestaan. */
    suspend fun filterAllowedProductTypes(
        authentication: PortalAuthentication,
        productTypeUUIDs: List<UUID>?,
    ): List<UUID> {
        val bereik = machtigingsbereik.voor(authentication)
        val toegestaan = bereik.producttypen ?: return productTypeUUIDs.orEmpty()
        return if (productTypeUUIDs.isNullOrEmpty()) toegestaan.toList() else bereik.filterProducttypen(productTypeUUIDs)
    }
}