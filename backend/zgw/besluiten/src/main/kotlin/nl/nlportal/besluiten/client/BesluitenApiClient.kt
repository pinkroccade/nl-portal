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
package nl.nlportal.besluiten.client

import nl.nlportal.besluiten.domain.Besluit
import nl.nlportal.besluiten.domain.BesluitAuditTrail
import nl.nlportal.besluiten.domain.BesluitDocument
import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.koppeling.get
import nl.nlportal.core.koppeling.getAllPages
import java.util.UUID

/**
 * De Besluiten API van de huidige tenant. De bron (URL en authenticatie) komt per aanroep uit het [KoppelingRegister] en volgt de
 * tenant uit de context; een aanroep gaat dus nooit naar de bron van een andere tenant. Er wordt niets per tenant bewaard.
 */
class BesluitenApiClient(
    private val register: KoppelingRegister,
) {
    suspend fun getBesluiten(
        besluitType: String?,
        identificatie: String?,
        verantwoordelijkeOrganisatie: String?,
        zaak: String?,
        koppeling: String? = null,
    ): List<Besluit> {
        val query = mutableMapOf<String, List<String>>()
        besluitType?.let { query["besluittype"] = listOf(it) }
        identificatie?.let { query["identificatie"] = listOf(it) }
        verantwoordelijkeOrganisatie?.let { query["verantwoordelijkeOrganisatie"] = listOf(it) }
        zaak?.let { query["zaak"] = listOf(it) }
        // Alle pagina's of een fout (soort PAGINA_LIMIET): een stil kortere lijst zou een besluit voor de inwoner verbergen (P-17).
        return client(koppeling).getAllPages<Besluit>("$PAD/besluiten", query, CRS_HEADERS).map { it.copy(koppeling = koppeling) }
    }

    suspend fun getBesluitAuditTrails(
        besluitId: UUID,
        koppeling: String? = null,
    ): List<BesluitAuditTrail> = haal("besluiten/$besluitId/audittrail", koppeling = koppeling)

    suspend fun getBesluitAuditTrail(
        besluitId: UUID,
        auditTrailId: UUID,
    ): BesluitAuditTrail = haal("besluiten/$besluitId/audittrail/$auditTrailId")

    suspend fun getBesluitDocumenten(
        besluit: String,
        informatieobject: String?,
        koppeling: String? = null,
    ): List<BesluitDocument> {
        val query = mutableMapOf("besluit" to listOf(besluit))
        informatieobject?.let { query["informatieobject"] = listOf(it) }
        return haal("besluitinformatieobjecten", query, koppeling)
    }

    // Enige plek met de CRS-headers: de Besluiten API vraagt ze voor de coördinaten van geometrie.
    private suspend inline fun <reified T : Any> haal(
        pad: String,
        query: Map<String, List<String>> = emptyMap(),
        koppeling: String? = null,
    ): T = client(koppeling).get<T>("$PAD/$pad", query, CRS_HEADERS)

    // De client wordt per aanroep opgehaald en nooit bewaard: hij hoort bij één tenant.
    private suspend fun client(naam: String?): KoppelingClient = register.current(MODULE, naam)

    companion object {
        /** Modulenaam = sleutel in `nl-portal.config` en naam van de koppeling in het tenantbestand. */
        const val MODULE = "besluitenapi"
        private const val PAD = "/besluiten/api/v1"

        /** Wat de Besluiten API vraagt voor de coördinaten van geometrie; stond voorheen als standaardheader op de client. */
        private val CRS_HEADERS = mapOf("Accept-Crs" to "EPSG:4326", "Content-Crs" to "EPSG:4326")
    }
}