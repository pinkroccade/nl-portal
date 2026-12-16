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
package nl.nlportal.zgw.objectenapi.client

import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.koppeling.nietGevondenAlsNull
import nl.nlportal.core.koppeling.typeReferentie
import nl.nlportal.zgw.objectenapi.domain.CreateObjectsApiObjectRequest
import nl.nlportal.zgw.objectenapi.domain.ObjectSearchParameter
import nl.nlportal.zgw.objectenapi.domain.ObjectsApiObject
import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.zgw.objectenapi.domain.UpdateObjectsApiObjectRequest
import org.springframework.core.ParameterizedTypeReference
import org.springframework.web.util.UriUtils
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * De Objecten API van de huidige tenant, via zijn koppeling `objectenapi` (per aanroep opgehaald, nooit bewaard). Een object-URL
 * uit een antwoord van een andere bron volgt alleen als hij onder de basis-URL van die koppeling valt (host-binding).
 */
open class ObjectsApiClient(
    private val koppelingen: KoppelingRegister,
) {
    private suspend fun koppeling(): KoppelingClient = koppelingen.current(MODULE)

    /** `null` als de bron het object niet kent (404); elke andere fout, ook een 401, 403 of 429, is een [nl.nlportal.core.koppeling.KoppelingException]: een bronstatus zegt iets over onze koppeling, niet over de aanvraag van de inwoner. */
    suspend inline fun <reified T> getObjectById(id: String): ObjectsApiObject<T>? = getObjectById(id, typeReferentie<ObjectsApiObject<T>>())

    suspend inline fun <reified T> getObjectByUrl(url: String): ObjectsApiObject<T> = getObjectByUrl(url, typeReferentie<ObjectsApiObject<T>>())

    suspend inline fun <reified T> getObjects(
        objectSearchParameters: List<ObjectSearchParameter>,
        objectTypeUrl: String? = null,
        page: Int,
        pageSize: Int,
        ordering: String? = null,
    ): ResultPage<ObjectsApiObject<T>> = getObjects(objectSearchParameters, objectTypeUrl, page, pageSize, ordering, typeReferentie<ResultPage<ObjectsApiObject<T>>>())

    /** Alle pagina's samen, of een [nl.nlportal.core.koppeling.KoppelingException] (soort PAGINA_LIMIET) als de bron er meer geeft dan de grens: nooit een kortere lijst. */
    suspend inline fun <reified T> getAlleObjects(
        objectSearchParameters: List<ObjectSearchParameter>,
        objectTypeUrl: String? = null,
        ordering: String? = null,
    ): List<ObjectsApiObject<T>> = getAlleObjects(objectSearchParameters, objectTypeUrl, ordering, typeReferentie<ResultPage<ObjectsApiObject<T>>>())

    suspend inline fun <reified T> updateObject(
        objectUuid: UUID,
        objectsApiObject: UpdateObjectsApiObjectRequest<T>,
    ): ObjectsApiObject<T> = updateObject(objectUuid, objectsApiObject, typeReferentie<ObjectsApiObject<T>>())

    suspend inline fun <reified T> createObject(objectsApiObject: CreateObjectsApiObjectRequest<T>): ObjectsApiObject<T> = createObject(objectsApiObject, typeReferentie<ObjectsApiObject<T>>())

    suspend fun deleteObjectById(id: UUID) {
        koppeling().delete("$OBJECTEN_PAD/$id", CRS_HEADERS)
    }

    // De kern staat in gewone (niet-inline) methoden, zodat de logica hier gemeten wordt en niet bij elke aanroeper.

    @PublishedApi
    internal suspend fun <T> getObjectById(
        id: String,
        type: ParameterizedTypeReference<ObjectsApiObject<T>>,
    ): ObjectsApiObject<T>? = nietGevondenAlsNull { koppeling().get("$OBJECTEN_PAD/${UriUtils.encodePathSegment(id, StandardCharsets.UTF_8)}", type, headers = CRS_HEADERS) }

    @PublishedApi
    internal suspend fun <T> getObjectByUrl(
        url: String,
        type: ParameterizedTypeReference<ObjectsApiObject<T>>,
    ): ObjectsApiObject<T> = koppeling().get(url, type, headers = CRS_HEADERS)

    @PublishedApi
    internal suspend fun <T> getObjects(
        objectSearchParameters: List<ObjectSearchParameter>,
        objectTypeUrl: String?,
        page: Int,
        pageSize: Int,
        ordering: String?,
        type: ParameterizedTypeReference<ResultPage<ObjectsApiObject<T>>>,
    ): ResultPage<ObjectsApiObject<T>> {
        val query = mutableMapOf("page" to listOf(page.toString()), "pageSize" to listOf(pageSize.toString()))
        objectTypeUrl?.let { query["type"] = listOf(it) }
        query["data_attrs"] = listOf(ObjectSearchParameter.toQueryParameter(objectSearchParameters))
        ordering?.let { query["ordering"] = listOf(it) }
        return koppeling().get(OBJECTEN_PAD, type, query, CRS_HEADERS)
    }

    @PublishedApi
    internal suspend fun <T> getAlleObjects(
        objectSearchParameters: List<ObjectSearchParameter>,
        objectTypeUrl: String?,
        ordering: String?,
        type: ParameterizedTypeReference<ResultPage<ObjectsApiObject<T>>>,
    ): List<ObjectsApiObject<T>> {
        // Een KoppelingClient wordt niet bewaard (ook niet door de lambda): elke pagina haalt hem opnieuw bij het register.
        return koppeling().let {
            it.volledigOfFout(
                it.pagesTotGrens { nummer, _ ->
                    val query = mutableMapOf("page" to listOf(nummer.toString()), "pageSize" to listOf(ALLE_PAGINAGROOTTE.toString()))
                    objectTypeUrl?.let { query["type"] = listOf(it) }
                    query["data_attrs"] = listOf(ObjectSearchParameter.toQueryParameter(objectSearchParameters))
                    ordering?.let { query["ordering"] = listOf(it) }
                    koppeling().get(OBJECTEN_PAD, type, query, CRS_HEADERS)
                },
            )
        }
    }

    @PublishedApi
    internal suspend fun <T> updateObject(
        objectUuid: UUID,
        objectsApiObject: UpdateObjectsApiObjectRequest<T>,
        type: ParameterizedTypeReference<ObjectsApiObject<T>>,
    ): ObjectsApiObject<T> = koppeling().put("$OBJECTEN_PAD/$objectUuid", objectsApiObject, type, CRS_HEADERS)

    @PublishedApi
    internal suspend fun <T> createObject(
        objectsApiObject: CreateObjectsApiObjectRequest<T>,
        type: ParameterizedTypeReference<ObjectsApiObject<T>>,
    ): ObjectsApiObject<T> = koppeling().post(OBJECTEN_PAD, objectsApiObject, type, CRS_HEADERS)

    companion object {
        const val MODULE = "objectenapi"

        private const val ALLE_PAGINAGROOTTE = 100

        private const val OBJECTEN_PAD = "/api/v2/objects"

        private val CRS_HEADERS = mapOf("Accept-Crs" to "EPSG:4326", "Content-Crs" to "EPSG:4326")
    }
}