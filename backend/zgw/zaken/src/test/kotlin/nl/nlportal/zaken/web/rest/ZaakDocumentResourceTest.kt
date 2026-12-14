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
package nl.nlportal.zaken.web.rest

import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.documentenapi.domain.Document
import nl.nlportal.zakenapi.service.ZakenApiService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.server.ResponseStatusException
import nl.nlportal.portal.authentication.test.JwtBuilder
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class ZaakDocumentResourceTest {
    private val zakenApiService: ZakenApiService = mock()
    private val authentication: PortalAuthentication = mock()
    private val resource = ZaakDocumentResource(zakenApiService)

    @Test
    fun `Content-Disposition header is safely encoded when filename contains CRLF`() {
        val document =
            Document(
                url = "http://example.com/enkelvoudiginformatieobjecten/00000000-0000-0000-0000-000000000001",
                identificatie = "id",
                creatiedatum = "2024-01-01",
                titel = "t",
                formaat = "application/pdf",
                bestandsnaam = "evil\r\nX-Injected: yes.pdf",
                bestandsomvang = 1,
                status = null,
                vertrouwelijkheidaanduiding = null,
            )
        runBlocking {
            whenever(zakenApiService.getZaakDocumentContent("id", authentication))
                .thenReturn(document to emptyFlow())
        }

        val response =
            runBlocking {
                resource.getContentStreaming("id", authentication)
            }

        val header = response.headers.getFirst("Content-Disposition")
        assertNotNull(header)
        assertFalse(header!!.contains('\r'))
        assertFalse(header.contains('\n'))
        assertEquals(200, response.statusCode.value())
    }

    @Test
    fun `a document the user may not see is answered with unauthorized`() {
        val echteAuthentication = JwtBuilder().vertegenwoordigdeBsn("123456782").buildAuthentication()
        runBlocking {
            whenever(zakenApiService.getZaakDocumentContent("id", echteAuthentication)).thenReturn(null to null)
        }

        val exception =
            assertThrows<ResponseStatusException> {
                runBlocking { resource.getContentStreaming("id", echteAuthentication) }
            }

        assertEquals(HttpStatus.UNAUTHORIZED, exception.statusCode)
    }

    @Test
    fun `een geweigerd document is een 401 problem+json met GEEN_TOEGANG zonder de reden`() {
        val antwoord = resource.statusFout(ResponseStatusException(HttpStatus.UNAUTHORIZED, "Access denied"))

        assertEquals(MediaType.APPLICATION_PROBLEM_JSON, antwoord.headers.contentType)
        val body = antwoord.body!!
        assertEquals(401, antwoord.statusCode.value())
        assertEquals(401, body.status)
        assertFalse(body.title.isNullOrBlank())
        assertFalse(body.detail.isNullOrBlank())
        assertEquals("GEEN_TOEGANG", body.properties!!["code"])
        assertNotNull(body.properties!!["correlatieId"])
        assertFalse(body.toString().contains("Access denied"))
    }
}