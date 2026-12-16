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
package nl.nlportal.zakenapi.service

import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import nl.nlportal.core.koppeling.bewustEerstePagina
import nl.nlportal.core.koppeling.gebruikerPagineert
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.core.koppeling.ResultPage
import nl.nlportal.core.koppeling.nietGevondenAlsNull
import nl.nlportal.core.util.ZgwUrls.extractId
import nl.nlportal.documentenapi.domain.Document
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.client.request.SearchZaken
import nl.nlportal.zakenapi.domain.Zaak
import nl.nlportal.zakenapi.domain.ZaakDetails
import nl.nlportal.zakenapi.domain.ZaakDetailsObject
import nl.nlportal.zakenapi.domain.ZaakDocument
import nl.nlportal.zakenapi.domain.ZaakPage
import nl.nlportal.zakenapi.domain.ZaakResultaat
import nl.nlportal.zakenapi.domain.ZaakStatus
import nl.nlportal.zakenapi.domain.ZaakSubStatus
import nl.nlportal.zakenapi.domain.ZaakSubStatusDoelgroep
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import nl.nlportal.zgw.objectenapi.domain.ObjectsApiObject
import org.springframework.core.io.buffer.DataBuffer

class ZakenApiService(
    private val zakenApiClient: ZakenApiClient,
    private val documentenApiService: DocumentenApiService,
    private val objectenApiService: ObjectenApiService,
    private val toegang: ZaakToegang,
) {
    constructor(
        zakenApiClient: ZakenApiClient,
        documentenApiService: DocumentenApiService,
        objectenApiService: ObjectenApiService,
        machtigingsbereik: Machtigingsbereik,
    ) : this(zakenApiClient, documentenApiService, objectenApiService, StandaardZaakToegang(zakenApiClient, machtigingsbereik))

    suspend fun getZaken(
        page: Int,
        pageSize: Int? = null,
        authentication: PortalAuthentication,
        zaakTypeUrl: String? = null,
        isOpen: Boolean? = null,
        identificatie: String? = null,
        omschrijving: String? = null,
        identificatieContains: String? = null,
        zaakTypeUUIDs: List<UUID>? = null,
    ): ZaakPage {
        // Bereik, gevraagde zaaktypen, rol en uitgesloten zaaktypen bepaalt alleen ZaakToegang; een weigering geeft een lege pagina.
        val request =
            toegang.lijst(authentication, zaakTypeUUIDs)
                ?: return ZaakPage.fromResultPage(page, pageSize ?: 20, ResultPage<Zaak>(count = 0, results = emptyList()))
        request.page(page)
        pageSize?.let { request.pageSize(it) }
        filters(request, zaakTypeUrl, isOpen, identificatie, omschrijving, identificatieContains)

        return request.retrieve().let { ZaakPage.fromResultPage(page, pageSize ?: 20, toegang.filter(it)) }
    }

    /**
     * Alle zaken die [getZaken] met deze filters pagina voor pagina zou geven, voor een aanroeper die een volledige lijst nodig heeft.
     * Heeft de bron er meer dan de paginagrens toelaat, dan volgt een `KoppelingException` (soort PAGINA_LIMIET), geen kortere lijst (P-17).
     */
    suspend fun getAlleZaken(
        authentication: PortalAuthentication,
        isOpen: Boolean? = null,
        zaakTypeUUIDs: List<UUID>? = null,
    ): List<Zaak> {
        val request = toegang.lijst(authentication, zaakTypeUUIDs) ?: return emptyList()
        filters(request, null, isOpen, null, null, null)
        val alle = request.retrieveAll()
        return toegang.filter(ResultPage(count = alle.size, results = alle)).gebruikerPagineert()
    }

    private fun filters(
        request: SearchZaken,
        zaakTypeUrl: String?,
        isOpen: Boolean?,
        identificatie: String?,
        omschrijving: String?,
        identificatieContains: String?,
    ) {
        zaakTypeUrl?.let { request.ofZaakType(it) }
        isOpen?.let { request.isOpen(it) }
        identificatie?.let { request.ofIdentificatie(it) }
        identificatieContains?.let { request.ofIdenfitifactieContains(it) }
        omschrijving?.let { request.ofOmschrijving(it) }
    }

    suspend fun getZaak(
        id: UUID,
        authentication: PortalAuthentication,
    ): Zaak = toegang.zaak(id, authentication)

    suspend fun getZaakStatus(statusUrl: String): ZaakStatus = zakenApiClient.zaakStatussen().get(extractId(statusUrl)).retrieve()

    /**
     * Een bronfout (`KoppelingException`) gaat door naar de foutafhandelaar en bereikt de gebruiker als melding op het veld
     * `substatussen`; een stille lege lijst zou volledigheid suggereren (P-17). Ontbrekende configuratie of tenant faalt eveneens gesloten.
     */
    suspend fun getZaakSubStatussen(
        zaakUrl: String,
        statusUrl: String,
    ): List<ZaakSubStatus> =
        // Een fout van de bron is geen 'geen substatussen': de fout (KoppelingException, tenant, configuratie) gaat naar de aanroeper.
        zakenApiClient
            .zaakSubStatussen()
            .search()
            .page(1)
            .forZaak(zaakUrl)
            .forStatus(statusUrl)
            .retrieve()
            .bewustEerstePagina()
            .filterNot { it.doelgroep == ZaakSubStatusDoelgroep.INTERN }
            .sortedBy { it.tijdstip }

    suspend fun getDocumenten(zaakUrl: String): List<Document> {
        val documents =
            getZaakDocumenten(zaakUrl)
                .map { zaakDocument ->
                    documentenApiService
                        .getDocument(zaakDocument.informatieobject)
                        .copy(identificatie = zaakDocument.uuid)
                }

        return documentenApiService.filterDocuments(documents)
    }

    suspend fun getZaakStatusHistory(zaakId: UUID): List<ZaakStatus> =
        zakenApiClient
            .zaakStatussen()
            .search()
            .forZaak(zaakId)
            .retrieveAll()

    suspend fun getZaakDocumenten(zaakUrl: String): List<ZaakDocument> =
        zakenApiClient
            .zaakInformatieobjecten()
            .search()
            .forZaak(zaakUrl)
            .retrieve()

    suspend fun getZaakResultaat(resultaatUrl: String): ZaakResultaat = zakenApiClient.zaakResultaten().get(extractId(resultaatUrl)).retrieve()

    suspend fun getZaakDetails(zaakUrl: String): ZaakDetails {
        val zaakId = extractId(zaakUrl)
        val zaakDetailsObjects =
            zakenApiClient
                .zaakObjecten()
                .search()
                .forZaak(zaakId)
                .retrieveAll()
                .filter { it.objectTypeOverige.lowercase(Locale.getDefault()) == "portaalzaakdetails" }
                .map { getObjectApiZaakDetails(it.objectUrl) }
                .flatMap { it.record.data.data }
        return ZaakDetails(zaakUrl, zaakDetailsObjects)
    }

    // De URL komt uit een antwoord van de Zaken API en wordt dus niet vertrouwd: de Objecten-koppeling volgt alleen URL's onder haar
    // basis-URL (HostBinding) en stuurt haar token nooit naar een andere host.
    private suspend fun getObjectApiZaakDetails(objectUrl: String): ObjectsApiObject<ZaakDetailsObject> =
        objectenApiService.getObjectByUrl<ZaakDetailsObject>(
            url = objectUrl,
        )

    suspend fun getZaakDocumentContent(
        zaakDocumentId: String,
        authentication: PortalAuthentication,
    ): Pair<Document?, Flow<DataBuffer>?> {
        // Een document dat de bron niet kent (404) geeft hetzelfde als geen toegang: geen inhoud, de aanroeper weigert.
        val zaakDocument =
            nietGevondenAlsNull {
                zakenApiClient
                    .zaakInformatieobjecten()
                    .get(UUID.fromString(zaakDocumentId))
                    .retrieve()
            } ?: return (null to null)

        // Dezelfde toegangsbeslissing als bij de zaak zelf: geen rol, een uitgesloten of niet-toegestaan zaaktype geeft geen document.
        toegang.zaak(extractId(zaakDocument.zaak), authentication)
        // Dezelfde witlijsten als de documentlijst: een document daarbuiten geeft hier dezelfde weigering als geen toegang.
        return documentenApiService.getDocumentVoorDownload(zaakDocument.informatieobject) ?: (null to null)
    }
}