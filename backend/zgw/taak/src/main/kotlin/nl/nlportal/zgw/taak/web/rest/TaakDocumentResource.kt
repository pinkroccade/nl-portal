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
package nl.nlportal.zgw.taak.web.rest

import nl.nlportal.core.modulegate.ModuleEndpoint
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.reactive.awaitSingle
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingConfiguratieException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.documentenapi.domain.VirusScanStatus
import nl.nlportal.documentenapi.exceptions.BestandTeGrootException
import nl.nlportal.documentenapi.exceptions.MimeTypeDeniedException
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.documentenapi.service.VirusScanService
import nl.nlportal.documentenapi.util.FilenameSanitizer
import nl.nlportal.zgw.taak.service.TaakService
import org.springframework.core.io.buffer.DataBufferLimitException
import org.springframework.core.io.buffer.DataBufferUtils
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.codec.multipart.FilePart
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@ModuleEndpoint("taak")
@RestController
@RequestMapping(value = ["/api/taak"])
class TaakDocumentResource(
    private val taakService: TaakService,
    private val documentenApiService: DocumentenApiService,
    private val virusScanService: VirusScanService?,
    /** Of de tenant van dit verzoek een virusscan vereist (productie en acceptatie, #866); dan faalt de upload dicht. */
    private val scanVerplicht: suspend () -> Boolean = { false },
) {
    @PostMapping(
        value = ["/{taakId}/document/content"],
        consumes = [MediaType.MULTIPART_FORM_DATA_VALUE],
    )
    suspend fun uploadDocument(
        @PathVariable taakId: UUID,
        @RequestPart("file") file: FilePart,
        @RequestPart("informatieobjecttype", required = false) informatieobjecttype: String?,
        authentication: PortalAuthentication,
    ): ResponseEntity<Any> {
        taakService.getTaakByIdV2(taakId, authentication)

        val sanitizedFilename = FilenameSanitizer.sanitize(file.filename())

        return try {
            // De grens van de tenant geldt al bij het inlezen, zodat een te groot bestand het geheugen niet vult.
            val bufferedContent = bufferFileContent(file, documentenApiService.maximaleUploadgrootteBytes())

            if (virusScanService == null && scanVerplicht()) return scannerNietBeschikbaar(null)
            val virusScanResult =
                try {
                    virusScanService?.scan(bufferedContent)
                } catch (e: Exception) {
                    // Een scanner die niet antwoordt is geen schone scan: de upload gaat niet door (fail-closed).
                    return scannerNietBeschikbaar(e)
                }
            if (virusScanResult?.status == VirusScanStatus.VIRUS_FOUND) {
                return ResponseEntity(virusScanResult, HttpStatus.BAD_REQUEST)
            }

            ResponseEntity.ok(
                documentenApiService.uploadDocument(
                    bufferedContent,
                    sanitizedFilename,
                    documentenApiService.standaardDocumentApi(),
                    authentication,
                    informatieobjecttype,
                ),
            )
        } catch (e: BestandTeGrootException) {
            ResponseEntity(mapOf("code" to "BESTAND_TE_GROOT"), HttpStatus.CONTENT_TOO_LARGE)
        } catch (e: MimeTypeDeniedException) {
            ResponseEntity(mapOf("code" to "MIME_TYPE_NIET_TOEGESTAAN"), HttpStatus.BAD_REQUEST)
        }
    }

    // Geen e.message naar de browser: alleen dezelfde codes en sleutel als GraphQL, zodat de beheerder de log vindt.
    @ExceptionHandler(KoppelingException::class)
    fun koppelingFout(e: KoppelingException): ResponseEntity<Map<String, String>> = ResponseEntity(mapOf("code" to "KOPPELING_FOUT", "correlatieId" to e.correlatieId), HttpStatus.BAD_GATEWAY)

    @ExceptionHandler(GeenToegangException::class)
    fun geenToegang(e: GeenToegangException): ResponseEntity<Map<String, String>> = ResponseEntity(mapOf("code" to "GEEN_TOEGANG"), HttpStatus.FORBIDDEN)

    @ExceptionHandler(ModuleNotConfiguredException::class)
    fun moduleNietGeconfigureerd(e: ModuleNotConfiguredException) = intern(e, "MODULE_NIET_GECONFIGUREERD")

    @ExceptionHandler(TenantContextMissingException::class)
    fun tenantOntbreekt(e: TenantContextMissingException) = intern(e, "TENANT_ONTBREEKT")

    @ExceptionHandler(KoppelingConfiguratieException::class)
    fun koppelingConfiguratieFout(e: KoppelingConfiguratieException) = intern(e, "KOPPELING_FOUT")

    private fun scannerNietBeschikbaar(e: Exception?): ResponseEntity<Any> {
        log.warn { "Documentupload geweigerd: de virusscan is niet beschikbaar${e?.let { " (${it::class.simpleName})" } ?: ""}" }
        return ResponseEntity(mapOf("code" to "VIRUSSCAN_NIET_BESCHIKBAAR"), HttpStatus.SERVICE_UNAVAILABLE)
    }

    /** Als `GraphQLExceptionHandler.intern`: de melding bevat interne gegevens en gaat alleen de log in, de browser krijgt code en correlatieId. */
    private fun intern(
        e: Throwable,
        code: String,
    ): ResponseEntity<Map<String, String>> {
        val correlatieId = UUID.randomUUID().toString()
        log.warn { "Interne fout bij een documentupload ($code, ${e::class.simpleName}: ${e.message}), referentie $correlatieId" }
        return ResponseEntity(mapOf("code" to code, "correlatieId" to correlatieId), HttpStatus.INTERNAL_SERVER_ERROR)
    }

    private suspend fun bufferFileContent(
        file: FilePart,
        maximaleGrootteBytes: Long,
    ): ByteArray {
        val dataBuffer =
            try {
                DataBufferUtils.join(file.content(), maximaleGrootteBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).awaitSingle()
            } catch (e: DataBufferLimitException) {
                throw BestandTeGrootException("Upload is groter dan de maximale uploadgrootte van de tenant.")
            }
        return try {
            val bytes = ByteArray(dataBuffer.readableByteCount())
            dataBuffer.read(bytes)
            bytes
        } finally {
            DataBufferUtils.release(dataBuffer)
        }
    }

    private companion object {
        val log = KotlinLogging.logger {}
    }
}