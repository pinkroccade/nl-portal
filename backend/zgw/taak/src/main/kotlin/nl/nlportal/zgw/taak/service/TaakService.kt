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
package nl.nlportal.zgw.taak.service

import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.NietGevondenException
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.util.Mapper
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.objectenapi.domain.Comparator
import nl.nlportal.zgw.objectenapi.domain.ObjectSearchParameter
import nl.nlportal.zgw.objectenapi.domain.ObjectsApiObject
import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.zgw.objectenapi.domain.UpdateObjectsApiObjectRequest
import nl.nlportal.zgw.taak.domain.TaakIdentificatie
import nl.nlportal.zgw.taak.domain.TaakObjectV2
import nl.nlportal.zgw.taak.domain.TaakStatus
import nl.nlportal.zgw.taak.domain.TaakV2
import nl.nlportal.zgw.taak.tenant.TaakConfiguratie
import nl.nlportal.zgw.taak.graphql.TaakPageV2
import java.util.UUID
import tools.jackson.core.type.TypeReference

open class TaakService(
    private val objectsApiClient: ObjectsApiClient,
    private val tenantDirectory: TenantDirectory,
    private val machtigingsbereik: Machtigingsbereik,
) {
    suspend fun getTaken(
        pageNumber: Int,
        pageSize: Int,
        authentication: PortalAuthentication,
        zaakUUID: UUID? = null,
        status: TaakStatus? = null,
        title: String? = null,
    ): TaakPageV2 {
        val taakListV2 =
            getTakenV2(
                pageNumber,
                pageSize,
                authentication,
                zaakUUID,
                status,
                title,
            ).content

        return TaakPageV2(
            pageNumber,
            pageSize,
            taakListV2,
            taakListV2.size,
        )
    }

    suspend fun getTakenV2(
        pageNumber: Int,
        pageSize: Int,
        authentication: PortalAuthentication,
        zaakUUID: UUID? = null,
        status: TaakStatus? = null,
        title: String? = null,
    ): TaakPageV2 {
        val objectTypeUrl = tenantDirectory.module<TaakConfiguratie>().objectTypeUrl
        // Een bronfout gaat door naar de foutafhandelaar (KOPPELING_FOUT met correlatie-ID): een storing is geen lege pagina.
        return getTakenResultPageV2<TaakObjectV2>(
            pageNumber,
            pageSize,
            authentication,
            zaakUUID,
            objectTypeUrl,
            status,
            title,
        ).let { TaakPageV2.fromResultPage(pageNumber, pageSize, it) }
    }

    /**
     * Alle taken van de gebruiker (open), pagina voor pagina gelezen via de koppeling. Heeft de bron er meer dan de paginagrens toelaat,
     * dan volgt een `KoppelingException` (soort PAGINA_LIMIET), geen kortere lijst (P-17).
     */
    suspend fun getAlleTakenV2(authentication: PortalAuthentication): List<TaakV2> {
        val objectTypeUrl = tenantDirectory.module<TaakConfiguratie>().objectTypeUrl
        val parameters = zoekParameters(authentication, null, null, null) ?: return emptyList()
        return objectsApiClient
            .getAlleObjects<TaakObjectV2>(parameters, objectTypeUrl, ORDERING)
            .map { TaakV2.fromObjectsApi(it) }
    }

    suspend fun getTaakByIdV2(
        id: UUID,
        authentication: PortalAuthentication,
    ): TaakV2 {
        val taak =
            TaakV2.fromObjectsApi(
                getObjectsApiTaak<TaakObjectV2>(id),
            )
        isAuthorizedForTaak(authentication, taak)

        return taak
    }

    suspend fun submitTaak(
        id: UUID,
        submission: Any,
        authentication: PortalAuthentication,
    ): TaakV2 {
        val submittedTask =
            submitTaakV2(
                id,
                submission,
                authentication,
            )

        return submittedTask
    }

    suspend fun submitTaakV2(
        id: UUID,
        submission: Any,
        authentication: PortalAuthentication,
    ): TaakV2 {
        val objectsApiTask =
            getObjectsApiTaak<TaakObjectV2>(id)
        isAuthorizedForTaak(authentication, objectsApiTask)
        if (objectsApiTask.record.data.status != TaakStatus.OPEN) {
            throw TaakNietOpenException()
        }
        val submissionAsMap = Mapper.get().convertValue(submission, object : TypeReference<Map<String, Any>>() {})

        val updateRequest = UpdateObjectsApiObjectRequest.fromObjectsApiObject(objectsApiTask)
        updateRequest.record.data.portaalformulier
            ?.verzondenData = submissionAsMap
        updateRequest.record.data.status = TaakStatus.AFGEROND
        updateRequest.record.correctedBy = authentication.identiteit.vertegenwoordigde.representatie
        updateRequest.record.correctionFor = objectsApiTask.record.index.toString()

        val updatedObjectsApiTask = objectsApiClient.updateObject(objectsApiTask.uuid, updateRequest)
        return TaakV2.fromObjectsApi(updatedObjectsApiTask)
    }

    /**
     * Haalt een taak op UUID op. Leest `modules.taak` per aanroep, buiten elke try (gesloten falen), en behandelt een object van een ander
     * objecttype dan dat van de eigen tenant als niet gevonden, zodat bestaan niet uitlekt en er niets over de tenantgrens wordt geschreven.
     */
    private suspend inline fun <reified T> getObjectsApiTaak(taskId: UUID): ObjectsApiObject<T> {
        val objectTypeUrl = tenantDirectory.module<TaakConfiguratie>().objectTypeUrl
        val taak = objectsApiClient.getObjectById<T>(taskId.toString())
        if (taak == null || taak.type != objectTypeUrl) throw NietGevondenException()
        return taak
    }

    private suspend inline fun <reified T> getTakenResultPageV2(
        pageNumber: Int,
        pageSize: Int,
        authentication: PortalAuthentication,
        zaakUUID: UUID? = null,
        objectTypeUrl: String,
        status: TaakStatus?,
        title: String?,
    ): ResultPage<ObjectsApiObject<T>> {
        val objectSearchParameters = zoekParameters(authentication, zaakUUID, status, title) ?: return ResultPage(count = 0, results = emptyList())
        return objectsApiClient.getObjects<T>(
            objectSearchParameters = objectSearchParameters,
            objectTypeUrl = objectTypeUrl,
            page = pageNumber,
            pageSize = pageSize,
            ordering = ORDERING,
        )
    }

    /** De zoekparameters van de taken van de gebruiker; `null` bij een leeg bereik (dan is er niets te zoeken). */
    private suspend fun zoekParameters(
        authentication: PortalAuthentication,
        zaakUUID: UUID?,
        status: TaakStatus?,
        title: String?,
    ): List<ObjectSearchParameter>? {
        val objectSearchParameters = mutableListOf<ObjectSearchParameter>()

        objectSearchParameters.addAll(getUserSearchParameters(authentication))
        when {
            status != null -> {
                objectSearchParameters.add(ObjectSearchParameter("status", Comparator.EQUAL_TO, status.value))
            }

            else -> {
                objectSearchParameters.add(ObjectSearchParameter("status", Comparator.EQUAL_TO, TaakStatus.OPEN.value))
            }
        }

        zaakUUID?.let {
            objectSearchParameters.add(ObjectSearchParameter("koppeling__registratie", Comparator.EQUAL_TO, "zaak"))
            objectSearchParameters.add(
                ObjectSearchParameter(
                    "koppeling__value",
                    Comparator.STRING_CONTAINS,
                    it.toString(),
                ),
            )
        }

        title?.let {
            objectSearchParameters.add(
                ObjectSearchParameter(
                    "titel",
                    Comparator.STRING_CONTAINS,
                    it,
                ),
            )
        }

        machtigingsbereik.voor(authentication).taaktypen?.let {
            // Een leeg bereik staat niets toe; zonder deze toets zou de bron zonder eigenaarfilter alles teruggeven.
            if (it.isEmpty()) return null
            objectSearchParameters.add(ObjectSearchParameter("eigenaar", Comparator.IN_LIST, it.joinToString("|")))
        }

        return objectSearchParameters
    }

    private fun getUserSearchParameters(authentication: PortalAuthentication): List<ObjectSearchParameter> =
        listOf(
            ObjectSearchParameter("identificatie__type", Comparator.EQUAL_TO, authentication.identiteit.vertegenwoordigde.soort.code),
            ObjectSearchParameter("identificatie__value", Comparator.EQUAL_TO, authentication.identiteit.vertegenwoordigde.identificatie),
        )

    private fun isAuthorizedForTaak(
        authentication: PortalAuthentication,
        taakIdentificatie: TaakIdentificatie,
    ): Boolean = taakIdentificatie.type.lowercase() == authentication.identiteit.vertegenwoordigde.soort.code && taakIdentificatie.value == authentication.identiteit.vertegenwoordigde.identificatie

    private suspend fun isAuthorizedForTaak(
        authentication: PortalAuthentication,
        taak: TaakV2,
    ) {
        // do validation if the user is authenticated for this task
        val isAuthorized = isAuthorizedForTaak(authentication, taak.identificatie)
        if (!isAuthorized || !machtigingsbereik.voor(authentication).staatToeTaaktype(taak.eigenaar)) {
            throw GeenToegangException()
        }
    }

    private suspend fun isAuthorizedForTaak(
        authentication: PortalAuthentication,
        taakObject: ObjectsApiObject<TaakObjectV2>,
    ) {
        // do validation if the user is authenticated for this task
        val isAuthorized = isAuthorizedForTaak(authentication, taakObject.record.data.identificatie)
        if (!isAuthorized || !machtigingsbereik.voor(authentication).staatToeTaaktype(taakObject.record.data.eigenaar)) {
            throw GeenToegangException()
        }
    }

    private companion object {
        const val ORDERING = "-record__startAt"
    }
}