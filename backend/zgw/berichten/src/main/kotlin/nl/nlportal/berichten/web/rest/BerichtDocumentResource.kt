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
package nl.nlportal.berichten.web.rest

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.Flow
import nl.nlportal.berichten.service.BerichtenService
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingConfiguratieException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.documentenapi.util.FilenameSanitizer
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/** Registered at the central module gate: the gate checks module `berichten` for every path (ADR 0026). */
@ModuleEndpoint("berichten")
@RestController
@RequestMapping(value = ["/api/berichten"])
class BerichtDocumentResource(
    private val berichtenService: BerichtenService,
) {
    @GetMapping(value = ["/{berichtId}/document/{documentId}/content"])
    suspend fun downloadStreaming(
        @PathVariable berichtId: UUID,
        @PathVariable documentId: UUID,
        authentication: PortalAuthentication,
    ): ResponseEntity<Flow<DataBuffer>> {
        val (document, content) =
            berichtenService.getBerichtDocumentContent(authentication, berichtId, documentId)
                ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Bericht not found")

        return ResponseEntity
            .ok()
            .headers(
                HttpHeaders().apply {
                    set(
                        "Content-Disposition",
                        FilenameSanitizer.encodeForContentDisposition(document.bestandsnaam),
                    )
                },
            ).contentType(MediaType.APPLICATION_OCTET_STREAM)
            .body(content)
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

    /** Als `GraphQLExceptionHandler.intern`: de melding bevat interne gegevens en gaat alleen de log in, de browser krijgt code en correlatieId. */
    private fun intern(
        e: Throwable,
        code: String,
    ): ResponseEntity<Map<String, String>> {
        val correlatieId = UUID.randomUUID().toString()
        log.warn { "Interne fout bij een berichtdocument ($code, ${e::class.simpleName}), referentie $correlatieId" }
        return ResponseEntity(mapOf("code" to code, "correlatieId" to correlatieId), HttpStatus.INTERNAL_SERVER_ERROR)
    }

    private companion object {
        val log = KotlinLogging.logger {}
    }
}