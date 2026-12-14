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

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingConfiguratieException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.koppeling.KoppelingProblem
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import nl.nlportal.documentenapi.domain.Document
import nl.nlportal.documentenapi.exceptions.BestandTeGrootException
import nl.nlportal.documentenapi.exceptions.MimeTypeDeniedException
import nl.nlportal.documentenapi.domain.VirusScanResult
import nl.nlportal.documentenapi.domain.VirusScanStatus
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.documentenapi.service.VirusScanService
import nl.nlportal.zgw.taak.service.TaakService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DefaultDataBufferFactory
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.http.codec.multipart.FilePart
import org.springframework.web.server.ResponseStatusException
import reactor.core.publisher.Flux
import java.util.UUID

class TaakDocumentResourceTest {
    private val taakService: TaakService = mock()
    private val documentenApiService: DocumentenApiService = mock()
    private val virusScanService: VirusScanService = mock()
    private val authentication: PortalAuthentication = mock()

    private lateinit var resource: TaakDocumentResource

    @BeforeEach
    fun setUp() {
        runBlocking {
            whenever(documentenApiService.standaardDocumentApi()).thenReturn("openzaak")
            whenever(documentenApiService.maximaleUploadgrootteBytes()).thenReturn(1024L)
        }
        resource = TaakDocumentResource(taakService, documentenApiService, virusScanService)
    }

    @Test
    fun `geen toegang tot de taak laat de upload doorvallen naar de foutafhandelaar`() {
        val taakId = UUID.randomUUID()
        val file = filePart("hello.pdf", "hello".toByteArray())
        runBlocking {
            whenever(taakService.getTaakByIdV2(taakId, authentication)).thenThrow(GeenToegangException())
        }

        assertThrows(GeenToegangException::class.java) {
            runBlocking { resource.uploadDocument(taakId, file, null, authentication) }
        }
    }

    @Test
    fun `sanitizes filename and passes buffered bytes to uploadDocument`() =
        runTest {
            val taakId = UUID.randomUUID()
            val payload = "PDFCONTENT".toByteArray()
            val file = filePart("../../etc/passwd", payload)
            whenever(virusScanService.scan(any<ByteArray>()))
                .thenReturn(VirusScanResult(VirusScanStatus.OK, emptyMap()))
            whenever(documentenApiService.uploadDocument(any(), any(), any(), any(), anyOrNull()))
                .thenReturn(stubDocument())

            val response = resource.uploadDocument(taakId, file, null, authentication)

            assertEquals(HttpStatus.OK, response.statusCode)
            val filenameCaptor = argumentCaptor<String>()
            val bytesCaptor = argumentCaptor<ByteArray>()
            verify(documentenApiService).uploadDocument(
                bytesCaptor.capture(),
                filenameCaptor.capture(),
                any(),
                eq(authentication),
                anyOrNull(),
            )
            assertFalse(filenameCaptor.firstValue.contains('/'))
            assertFalse(filenameCaptor.firstValue.contains('\\'))
            assertEquals(payload.toList(), bytesCaptor.firstValue.toList())
        }

    @Test
    fun `een geinfecteerd bestand is een 400 met VIRUS_GEVONDEN en zonder virusnaam en gaat niet naar de Documenten API`() =
        runTest {
            val taakId = UUID.randomUUID()
            val file = filePart("doc.pdf", "EICAR".toByteArray())
            whenever(virusScanService.scan(any<ByteArray>()))
                .thenReturn(VirusScanResult(VirusScanStatus.VIRUS_FOUND, mapOf("file" to setOf("EICAR-TEST"))))

            val response = resource.uploadDocument(taakId, file, null, authentication)

            assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
            assertProbleem(response, "VIRUS_GEVONDEN")
            assertFalse((response.body as ProblemDetail).toString().contains("EICAR"))
            verify(documentenApiService, never()).uploadDocument(any(), any(), any(), any(), anyOrNull())
        }

    @Test
    fun `scan and uploadDocument receive same buffered ByteArray`() =
        runTest {
            val taakId = UUID.randomUUID()
            val payload = "SAME".toByteArray()
            val file = filePart("doc.pdf", payload)
            whenever(virusScanService.scan(any<ByteArray>()))
                .thenReturn(VirusScanResult(VirusScanStatus.OK, emptyMap()))
            whenever(documentenApiService.uploadDocument(any(), any(), any(), any(), anyOrNull()))
                .thenReturn(stubDocument())

            resource.uploadDocument(taakId, file, null, authentication)

            val scanCaptor = argumentCaptor<ByteArray>()
            val uploadCaptor = argumentCaptor<ByteArray>()
            verify(virusScanService).scan(scanCaptor.capture())
            verify(documentenApiService).uploadDocument(
                uploadCaptor.capture(),
                any(),
                any(),
                any(),
                anyOrNull(),
            )
            assertSame(scanCaptor.firstValue, uploadCaptor.firstValue)
        }

    private fun zonderScanner(scanVerplicht: Boolean) = TaakDocumentResource(taakService, documentenApiService, null) { scanVerplicht }

    @Test
    fun `waar scannen verplicht is weigert de upload zonder scanner met 503 en gaat er niets naar de Documenten API`() =
        runTest {
            val response = zonderScanner(true).uploadDocument(UUID.randomUUID(), filePart("doc.pdf", "x".toByteArray()), null, authentication)

            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.statusCode)
            assertProbleem(response, "VIRUSSCAN_NIET_BESCHIKBAAR")
            verify(documentenApiService, never()).uploadDocument(any(), any(), any(), any(), anyOrNull())
        }

    @Test
    fun `een onbereikbare scanner weigert de upload met 503 en gaat er niets naar de Documenten API`() =
        runTest {
            whenever(virusScanService.scan(any<ByteArray>())).thenThrow(IllegalStateException("connection refused clamav:3310"))

            val response = resource.uploadDocument(UUID.randomUUID(), filePart("doc.pdf", "x".toByteArray()), null, authentication)

            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.statusCode)
            assertProbleem(response, "VIRUSSCAN_NIET_BESCHIKBAAR")
            verify(documentenApiService, never()).uploadDocument(any(), any(), any(), any(), anyOrNull())
        }

    @Test
    fun `waar scannen niet verplicht is (lokaal, test) mag de upload zonder scanner`() =
        runTest {
            whenever(documentenApiService.uploadDocument(any(), any(), any(), any(), anyOrNull())).thenReturn(stubDocument())

            val response = zonderScanner(false).uploadDocument(UUID.randomUUID(), filePart("doc.pdf", "x".toByteArray()), null, authentication)

            assertEquals(HttpStatus.OK, response.statusCode)
        }

    private suspend fun uploadMetFout(fout: Throwable): org.springframework.http.ResponseEntity<*> {
        whenever(virusScanService.scan(any<ByteArray>())).thenReturn(VirusScanResult(VirusScanStatus.OK, emptyMap()))
        whenever(documentenApiService.uploadDocument(any(), any(), any(), any(), anyOrNull())).thenThrow(fout)
        return resource.uploadDocument(UUID.randomUUID(), filePart("doc.pdf", "x".toByteArray()), null, authentication)
    }

    @Test
    fun `een niet-toegestaan bestandstype is een 400 met een vaste code`() =
        runTest {
            val response = uploadMetFout(MimeTypeDeniedException("application/x-geheim is not allowed for uploads."))

            assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
            assertProbleem(response, "MIME_TYPE_NIET_TOEGESTAAN")
        }

    @Test
    fun `een bestand boven de maximale grootte van de tenant is een 413 en wordt niet gescand of doorgestuurd`() =
        runTest {
            val response = resource.uploadDocument(UUID.randomUUID(), filePart("doc.pdf", ByteArray(1025)), null, authentication)

            assertEquals(HttpStatus.CONTENT_TOO_LARGE, response.statusCode)
            assertProbleem(response, "BESTAND_TE_GROOT")
            verifyNoInteractions(virusScanService)
            verify(documentenApiService, never()).uploadDocument(any(), any(), any(), any(), anyOrNull())
        }

    @Test
    fun `een te grote upload die de service weigert is ook een 413`() =
        runTest {
            val response = uploadMetFout(BestandTeGrootException("te groot"))

            assertEquals(HttpStatus.CONTENT_TOO_LARGE, response.statusCode)
            assertProbleem(response, "BESTAND_TE_GROOT")
        }

    @Test
    fun `een storing van de koppeling is een 502 met KOPPELING_FOUT en het correlatieId`() {
        val fout = KoppelingException("documenten-api", KoppelingFoutsoort.NETWERK, KoppelingProblem(title = "netwerk", status = 502))

        val response = resource.koppelingFout(fout)

        assertEquals(HttpStatus.BAD_GATEWAY, response.statusCode)
        assertProbleem(response, "KOPPELING_FOUT")
        assertEquals(fout.correlatieId, (response.body as ProblemDetail).properties!!["correlatieId"])
    }

    @Test
    fun `geen toegang is een 403 met GEEN_TOEGANG en zonder melding`() {
        val response = resource.geenToegang(GeenToegangException())

        assertEquals(HttpStatus.FORBIDDEN, response.statusCode)
        assertProbleem(response, "GEEN_TOEGANG")
    }

    @Test
    fun `een tenant zonder module is een 500 met een vaste code zonder configuratiepad`() {
        val response = resource.moduleNietGeconfigureerd(ModuleNotConfiguredException("documenten-api", "geheim-pad"))

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.statusCode)
        assertInterneFout(response.body, "MODULE_NIET_GECONFIGUREERD")
    }

    @Test
    fun `zonder tenant is het een 500 met de code TENANT_ONTBREEKT`() {
        val response = resource.tenantOntbreekt(TenantContextMissingException())

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.statusCode)
        assertInterneFout(response.body, "TENANT_ONTBREEKT")
    }

    @Test
    fun `een configuratiefout van de koppeling is een 500 met KOPPELING_FOUT zonder de melding`() {
        val response = resource.koppelingConfiguratieFout(KoppelingConfiguratieException("verboden header Authorization bij koppeling geheim-pad"))

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.statusCode)
        assertInterneFout(response.body, "KOPPELING_FOUT")
    }

    private fun assertInterneFout(
        body: Any?,
        code: String,
    ) {
        val inhoud = body as ProblemDetail
        assertEquals(code, inhoud.properties!!["code"])
        UUID.fromString(inhoud.properties!!["correlatieId"] as String)
        assertFalse(inhoud.toString().contains("geheim-pad"))
    }

    /** Het contract van #1151: problem+json met status gelijk aan de HTTP-status, title, detail, code en correlatieId. */
    private fun assertProbleem(
        response: ResponseEntity<*>,
        code: String,
    ) {
        assertEquals(MediaType.APPLICATION_PROBLEM_JSON, response.headers.contentType)
        val body = response.body as ProblemDetail
        assertEquals(response.statusCode.value(), body.status)
        assertFalse(body.title.isNullOrBlank())
        assertFalse(body.detail.isNullOrBlank())
        assertEquals(code, body.properties!!["code"])
        UUID.fromString(body.properties!!["correlatieId"] as String)
    }

    private fun filePart(
        name: String,
        content: ByteArray,
    ): FilePart {
        val factory = DefaultDataBufferFactory()
        val buffer: DataBuffer = factory.wrap(content)
        val part: FilePart = mock()
        whenever(part.filename()).thenReturn(name)
        whenever(part.content()).thenReturn(Flux.just(buffer))
        return part
    }

    private fun stubDocument() =
        Document(
            url = "http://example.com/enkelvoudiginformatieobjecten/${UUID.randomUUID()}",
            identificatie = "id",
            creatiedatum = "2024-01-01",
            titel = "t",
            formaat = "application/pdf",
            bestandsnaam = "doc.pdf",
            bestandsomvang = 1,
            status = null,
            vertrouwelijkheidaanduiding = null,
        )
}