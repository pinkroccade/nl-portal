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
package nl.nlportal.documentenapi.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.reactor.awaitSingleOrNull
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.util.ZgwUrls.extractId
import nl.nlportal.core.util.requireConfigured
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.configuratie.DocumentenApiConfiguratie
import nl.nlportal.documentenapi.configuratie.DocumentenApiTenantConfiguratie
import nl.nlportal.documentenapi.domain.Document
import nl.nlportal.documentenapi.domain.DocumentStatus
import nl.nlportal.documentenapi.domain.PostEnkelvoudiginformatieobjectRequest
import nl.nlportal.documentenapi.exceptions.BestandTeGrootException
import nl.nlportal.documentenapi.exceptions.DocumentNietGevondenException
import nl.nlportal.documentenapi.exceptions.MimeTypeDeniedException
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import org.apache.tika.Tika
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Documenten ophalen en uploaden voor de huidige tenant. De gegevens komen uit de moduleconfiguratie van die tenant
 * (`modules.documenten-api`), de verbinding uit de koppeling met de naam van de document-API.
 */
class DocumentenApiService(
    private val documentenApiClient: DocumentenApiClient,
    private val directory: TenantDirectory,
) {
    suspend fun getDocument(
        documentId: UUID,
        documentApi: String,
    ): Document = documentenApiClient.getDocument(documentId, toetsDocumentApi(documentApi))

    suspend fun getDocument(documentUrl: String): Document = documentenApiClient.getDocument(extractId(documentUrl), documentApiVoorUrl(documentUrl))

    /**
     * De inhoud als stroom, onder dezelfde witlijsten als de documentlijst: een document buiten de witlijst voor vertrouwelijkheid of
     * status geeft [DocumentNietGevondenException] en de inhoud wordt dan niet opgehaald. Wie ook de documentgegevens nodig heeft,
     * gebruikt [getDocumentVoorDownload] (een metadata-aanroep minder).
     */
    suspend fun getDocumentContentStreaming(
        documentId: UUID,
        documentApi: String,
    ): Flow<DataBuffer> = getDocumentVoorDownload(documentId, documentApi)?.second ?: throw DocumentNietGevondenException()

    /** Als [getDocumentContentStreaming] op id en document-API, maar dan op een document-URL. */
    suspend fun getDocumentContentStreaming(informatieobjectUrl: String): Flow<DataBuffer> = getDocumentVoorDownload(informatieobjectUrl)?.second ?: throw DocumentNietGevondenException()

    /** Document en inhoud voor een download, of `null` als het document buiten de witlijsten van de tenant valt (dan geldt het als niet gevonden). */
    suspend fun getDocumentVoorDownload(
        documentId: UUID,
        documentApi: String,
    ): Pair<Document, Flow<DataBuffer>>? {
        val document = getDocument(documentId, documentApi)
        return if (binnenWitlijsten(document)) document to documentenApiClient.getDocumentContentStream(documentId, documentApi) else null
    }

    /** Als [getDocumentVoorDownload] op id en document-API, maar dan op een document-URL. */
    suspend fun getDocumentVoorDownload(documentUrl: String): Pair<Document, Flow<DataBuffer>>? {
        val document = getDocument(documentUrl)
        return if (binnenWitlijsten(document)) document to documentenApiClient.getDocumentContentStream(extractId(documentUrl), document.documentapi) else null
    }

    /** De grootste upload in bytes voor de huidige tenant, voor wie een bestand wil begrenzen voor het in het geheugen komt. */
    suspend fun maximaleUploadgrootteBytes(): Long = directory.module<DocumentenApiConfiguratie>().maximaleUploadgrootteBytes

    /** De koppeling waar een upload naartoe gaat als de aanroeper er geen kiest. */
    suspend fun standaardDocumentApi(): String = directory.module<DocumentenApiConfiguratie>().standaardDocumentApi

    suspend fun uploadDocument(
        content: ByteArray,
        filename: String,
        documentApi: String,
        informatieobjecttype: String? = null,
    ): Document {
        val auteur =
            ReactiveSecurityContextHolder
                .getContext()
                .map { (it.authentication as PortalAuthentication).identiteit.vertegenwoordigde.identificatie }
                .awaitSingleOrNull() ?: "valtimo"
        val configuratie = directory.module<DocumentenApiConfiguratie>()
        val documentApiConfiguratie =
            configuratie.documentApis[documentApi].requireConfigured(DocumentenApiTenantConfiguratie.NAAM, "documentApis.$documentApi")

        if (content.size > configuratie.maximaleUploadgrootteBytes) {
            throw BestandTeGrootException("Upload is groter dan de maximale uploadgrootte van de tenant.")
        }

        val mediaType = Tika().detect(content).split(";")[0].trim()
        if (mediaType !in configuratie.toegestaneMimeTypes) {
            throw MimeTypeDeniedException("$mediaType is not allowed for uploads.")
        }

        return documentenApiClient.postDocument(
            PostEnkelvoudiginformatieobjectRequest(
                bronorganisatie = documentApiConfiguratie.rsin.requireConfigured(DocumentenApiTenantConfiguratie.NAAM, "documentApis.$documentApi.rsin"),
                creatiedatum = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
                titel = filename,
                auteur = auteur,
                status = DocumentStatus.DEFINITIEF,
                taal = "nld",
                bestandsnaam = filename,
                indicatieGebruiksrecht = false,
                informatieobjecttype =
                    informatieobjecttype
                        .takeUnless {
                            it.isNullOrEmpty()
                        }
                        ?: documentApiConfiguratie.documentTypeUrl.requireConfigured(DocumentenApiTenantConfiguratie.NAAM, "documentApis.$documentApi.documentTypeUrl"),
            ),
            content,
            documentApi,
        )
    }

    suspend fun filterDocuments(
        documents: List<Document>,
    ): List<Document> {
        val configuratie = directory.module<DocumentenApiConfiguratie>()
        return documents.filter { binnenWitlijsten(it, configuratie) }
    }

    private suspend fun binnenWitlijsten(
        document: Document,
        configuratie: DocumentenApiConfiguratie? = null,
    ): Boolean {
        val witlijsten = configuratie ?: directory.module<DocumentenApiConfiguratie>()
        return document.status in witlijsten.statusWitlijst && document.vertrouwelijkheidaanduiding in witlijsten.vertrouwelijkheidsaanduidingWitlijst
    }

    /** Alleen een koppeling die als document-API van de tenant is aangewezen; een andere koppeling van de tenant krijgt nooit een documentverzoek. */
    private suspend fun toetsDocumentApi(documentApi: String): String = documentApi.also { directory.module<DocumentenApiConfiguratie>().documentApis[it].requireConfigured(DocumentenApiTenantConfiguratie.NAAM, "documentApis.$it") }

    private suspend fun documentApiVoorUrl(documentUrl: String): String = documentenApiClient.documentApiVoorUrl(documentUrl, directory.module<DocumentenApiConfiguratie>().documentApis.keys)
}