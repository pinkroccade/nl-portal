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
package nl.nlportal.zakenapi.service

import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.zakenapi.TestHelper.testDocument
import nl.nlportal.zakenapi.TestHelper.testZaakDocument
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.domain.ZaakRol
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Answers
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.whenever
import org.springframework.core.io.buffer.DataBuffer
import org.springframework.core.io.buffer.DefaultDataBufferFactory

class ZakenApiServiceTest {
    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private lateinit var zakenApiClient: ZakenApiClient

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private lateinit var zakenApiService: ZgwZaakBron

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private lateinit var objectenApiService: ObjectenApiService

    @Mock
    private lateinit var documentenApiService: DocumentenApiService

    @Mock
    private lateinit var authentication: PortalAuthentication

    @BeforeEach
    fun setUp() {
        MockitoAnnotations.openMocks(this)

        // Deze tests gaan over de hoofdbron: het detail loopt via de rollenaanvraag, niet via de zoekvraag van een leesbron.
        kotlinx.coroutines.runBlocking { whenever(zakenApiClient.isHoofdbron()).thenReturn(true) }

        zakenApiService =
            ZgwZaakBron(
                zakenApiClient,
                documentenApiService,
                org.mockito.kotlin.mock<DocumentenApiClient>(),
                objectenApiService,
                StandaardZaakToegang(zakenApiClient, Machtigingsbereik { Bereik.Onbeperkt }),
                CatalogusCache(),
            )
    }

    @Test
    fun `geeft geen toegang als de gebruiker geen rol bij de zaak heeft`() =
        runTest {
            val testRollen: List<ZaakRol> =
                emptyList()

            // given
            whenever(zakenApiClient.zaakInformatieobjecten().get(any()).retrieve())
                .thenReturn(testZaakDocument)

            whenever(
                zakenApiClient
                    .zaakRollen()
                    .search()
                    .forZaak(UUID.fromString("94b25964-b210-4cf8-93f1-cb0839d27ffd"))
                    .withAuthentication(authentication)
                    .withOmschrijvingGeneriek()
                    .retrieveAll(),
            ).thenReturn(testRollen)

            whenever(documentenApiService.getDocumentVoorDownload(testZaakDocument.informatieobject))
                .doReturn(testDocument to getTestFileContent())

            // when, then
            assertThrows<GeenToegangException> { zakenApiService.documentInhoud(testZaakDocument.uuid, authentication) }
        }

    private fun getTestFileContent(): Flow<DataBuffer> {
        val bytes =
            File(TEST_TEXT_FILE)
                .readBytes()

        return flowOf(
            DefaultDataBufferFactory()
                .wrap(bytes),
        )
    }

    companion object {
        private const val TEST_TEXT_FILE = "src/test/resources/config/data/example-text-file.txt"
        private const val TEST_TEXT_FILE_CONTENT = "Test file content"
    }
}