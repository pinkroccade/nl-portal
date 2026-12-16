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
import nl.nlportal.core.koppeling.RestFaalbeleid
import nl.nlportal.core.koppeling.RestProbleem.probleem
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
) : RestFaalbeleid() {
    override val foutContext = "een documentupload"

    @PostMapping(
        value = ["/{taakId}/document/content"],
        consumes = [MediaType.MULTIPART_FORM_DATA_VALUE],
    )
    suspend fun uploadDocument(
        @PathVariable taakId: UUID,
        @RequestPart("file") file: FilePart,
        @RequestPart("informatieobjecttype", required = false) informatieobjecttype: String?,
        authentication: PortalAuthentication,
    ): ResponseEntity<*> {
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
                // De virusnaam blijft uit het antwoord: de inwoner hoeft die niet te weten en de naam is geen contract.
                return probleem(HttpStatus.BAD_REQUEST, "VIRUS_GEVONDEN", "Virus gevonden", "Het bestand bevat schadelijke software en is geweigerd.")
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
            probleem(HttpStatus.CONTENT_TOO_LARGE, "BESTAND_TE_GROOT", "Bestand te groot", "Het bestand is groter dan de toegestane uploadgrootte.")
        } catch (e: MimeTypeDeniedException) {
            probleem(HttpStatus.BAD_REQUEST, "MIME_TYPE_NIET_TOEGESTAAN", "Bestandstype niet toegestaan", "Dit type bestand mag niet worden geüpload.")
        }
    }

    private fun scannerNietBeschikbaar(e: Exception?): ResponseEntity<*> {
        log.warn { "Documentupload geweigerd: de virusscan is niet beschikbaar${e?.let { " (${it::class.simpleName})" } ?: ""}" }
        return probleem(HttpStatus.SERVICE_UNAVAILABLE, "VIRUSSCAN_NIET_BESCHIKBAAR", "Virusscan niet beschikbaar", "Het bestand kan nu niet worden gecontroleerd; probeer het later opnieuw.")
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