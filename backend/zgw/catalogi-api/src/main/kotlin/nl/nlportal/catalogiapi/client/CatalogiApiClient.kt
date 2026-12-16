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
package nl.nlportal.catalogiapi.client

import nl.nlportal.catalogiapi.domain.BesluitType
import nl.nlportal.catalogiapi.domain.ResultaatType
import nl.nlportal.catalogiapi.domain.StatusType
import nl.nlportal.catalogiapi.domain.ZaakStatusType
import nl.nlportal.catalogiapi.domain.ZaakType
import nl.nlportal.core.koppeling.ApiVersieControle
import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.koppeling.get
import nl.nlportal.core.koppeling.getAllPages
import java.util.UUID

/**
 * De Catalogi API van de huidige tenant. De bron (URL en authenticatie) komt per aanroep uit het [KoppelingRegister] en volgt de
 * tenant uit de context; een aanroep gaat dus nooit naar de bron van een andere tenant. Er wordt niets per tenant bewaard.
 */
class CatalogiApiClient(
    private val register: KoppelingRegister,
    /** De naam van de koppeling in het tenantbestand; een zaakbron met een eigen Catalogi API kiest er een via [voorKoppeling]. */
    private val koppelingNaam: String = MODULE,
    /** Toetst de `API-version`-header van elk antwoord aan de ondersteunde versies; een afwijking wordt gelogd. */
    private val apiVersie: ApiVersieControle? = null,
) {
    /** Dezelfde client voor de Catalogi API van een andere koppeling; de status blijft onder [MODULE] staan, per koppeling. */
    fun voorKoppeling(
        naam: String,
        apiVersie: ApiVersieControle? = null,
    ): CatalogiApiClient = CatalogiApiClient(register, naam, apiVersie)

    suspend fun getStatusTypes(zaakType: String): List<StatusType> = haalLijst("statustypen", mapOf("zaaktype" to listOf(zaakType), "status" to listOf("definitief")))

    suspend fun getStatusType(statusTypeId: UUID): ZaakStatusType = haal("statustypen/$statusTypeId")

    suspend fun getZaakType(zaakTypeId: UUID): ZaakType = haal("zaaktypen/$zaakTypeId")

    /**
     * Het zaaktype op zijn volledige URL, zoals de zaak die noemt. De URL moet onder de basis-URL van deze koppeling vallen
     * (host-binding): een URL naar een andere host wordt geweigerd zonder aanroep en zonder token, ook als de UUID bekend is (ZB-Z3).
     */
    suspend fun getZaakTypeVanUrl(zaakTypeUrl: String): ZaakType = koppeling().get<ZaakType>(zaakTypeUrl, emptyMap(), CRS_HEADERS)

    /** Het statustype op zijn volledige URL, met dezelfde host-binding als [getZaakTypeVanUrl]. */
    suspend fun getStatusTypeVanUrl(statusTypeUrl: String): ZaakStatusType = koppeling().get<ZaakStatusType>(statusTypeUrl, emptyMap(), CRS_HEADERS)

    /** Het resultaattype op zijn volledige URL, met dezelfde host-binding als [getZaakTypeVanUrl]. */
    suspend fun getResultaatTypeVanUrl(resultaatTypeUrl: String): ResultaatType = koppeling().get<ResultaatType>(resultaatTypeUrl, emptyMap(), CRS_HEADERS)

    suspend fun getBesluitTypes(zaakType: String): List<BesluitType> = haalLijst("besluittypen", mapOf("zaaktype" to listOf(zaakType)))

    suspend fun getBesluitType(besluitTypeId: UUID): BesluitType = haal("besluittypen/$besluitTypeId")

    suspend fun getResultaatType(resultaatTypeId: UUID): ResultaatType = haal("resultaattypen/$resultaatTypeId")

    /** De URL van een zaaktype in de Catalogi API van de huidige tenant, voor een filterwaarde (`zaaktype__not_in`) in een andere API. */
    suspend fun zaaktypeUrl(zaakTypeId: UUID): String = koppeling().url("$PAD/zaaktypen/$zaakTypeId")

    // Enige plek met de CRS-headers: de Catalogi API vraagt ze voor de coördinaten van geometrie.
    private suspend inline fun <reified T : Any> haal(
        pad: String,
        query: Map<String, List<String>> = emptyMap(),
    ): T = koppeling().get<T>("$PAD/$pad", query, CRS_HEADERS)

    // Alle pagina's of een fout (soort PAGINA_LIMIET): een stil kortere lijst zou een status- of besluittype voor de inwoner verbergen (P-17).
    private suspend inline fun <reified T : Any> haalLijst(
        pad: String,
        query: Map<String, List<String>>,
    ): List<T> = koppeling().getAllPages<T>("$PAD/$pad", query, CRS_HEADERS)

    // De client wordt per aanroep opgehaald en nooit bewaard: hij hoort bij één tenant.
    private suspend fun koppeling(): KoppelingClient = register.current(MODULE, koppelingNaam).let { k -> if (apiVersie == null) k else k.metApiVersie(apiVersie) }

    companion object {
        /** Modulenaam = sleutel in `nl-portal.config` en naam van de koppeling in het tenantbestand. */
        const val MODULE = "catalogiapi"
        private const val PAD = "/catalogi/api/v1"

        /** Wat de Catalogi API vraagt voor de coördinaten van geometrie; stond voorheen als standaardheader op de client. */
        private val CRS_HEADERS = mapOf("Accept-Crs" to "EPSG:4326", "Content-Crs" to "EPSG:4326")
    }
}