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
package nl.nlportal.zaken.web.rest

import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.RestFaalbeleid
import nl.nlportal.core.modulegate.ModuleEndpoint
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.Flow
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.documentenapi.util.FilenameSanitizer
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.service.ZaakBronnen
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@ModuleEndpoint("zaken")
@RestController
@RequestMapping(value = ["/api"])
class ZaakDocumentResource(
    private val zaakBronnen: ZaakBronnen,
) : RestFaalbeleid() {
    override val foutContext = "een zaakdocument"

    /** De route zonder bron is de hoofdbron. */
    @GetMapping(value = ["/zakenapi/zaakdocument/{zaakDocumentId}/content"])
    suspend fun getContentStreaming(
        @PathVariable zaakDocumentId: String,
        authentication: PortalAuthentication,
    ): ResponseEntity<Flow<DataBuffer>> = inhoud(null, zaakDocumentId, authentication)

    /** De route met bronsleutel: dezelfde toegangsbeslissing als het detail, bij die bron (ZB-Z2, ZB-Z7). */
    @GetMapping(value = ["/zakenapi/zaakdocument/{bron}/{zaakDocumentId}/content"])
    suspend fun getContentStreamingVanBron(
        @PathVariable bron: String,
        @PathVariable zaakDocumentId: String,
        authentication: PortalAuthentication,
    ): ResponseEntity<Flow<DataBuffer>> = inhoud(bron, zaakDocumentId, authentication)

    private suspend fun inhoud(
        bron: String?,
        zaakDocumentId: String,
        authentication: PortalAuthentication,
    ): ResponseEntity<Flow<DataBuffer>> {
        // Een onbekende sleutel weigert zonder aanroep met dezelfde GeenToegangException als een document zonder toegang.
        val (document, content) =
            zaakBronnen
                .bronOfHoofdbron(bron?.let(::BronSleutel))
                .documentInhoud(
                    zaakDocumentId = zaakDocumentId,
                    authentication = authentication,
                )

        if (document == null || content == null) {
            logger.debug {
                "Access denied to document $zaakDocumentId for subject ${authentication.identiteit.gebruiker.subject}"
            }
            throw GeenToegangException()
        }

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

    companion object {
        private val logger = KotlinLogging.logger {}
    }
}