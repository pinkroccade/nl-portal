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
package nl.nlportal.openklant.service

import java.util.UUID
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.openklant.TestHelper
import nl.nlportal.openklant.openKlantService
import nl.nlportal.openklant.openKlantTestTenant
import nl.nlportal.openklant.runAlsTenant
import nl.nlportal.openklant.TestHelper.mockJsonResponse
import nl.nlportal.openklant.TestHelper.url
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertNotNull
import org.junit.jupiter.api.assertThrows
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingException

class OpenKlant2ServiceTest {
    private lateinit var mockServer: MockWebServer
    private lateinit var service: OpenKlant2Service

    @BeforeEach
    fun setUp() {
        mockServer = MockWebServer()
        mockServer.start()

        val tenant = openKlantTestTenant(mockServer.url("/myapi/v1").toString())
        service = openKlantService(tenant)
    }

    @AfterEach
    internal fun tearDown() {
        mockServer.shutdown()
    }

    @Test
    fun `should delete DigitaleAdres that belongs to the authenticated user`() =
        runAlsTenant {
            mockServer.enqueue(mockJsonResponse(digitaleAdressenPage))
            mockServer.enqueue(MockResponse().setResponseCode(204))

            service.deleteDigitaleAdresById(
                authentication = JwtBuilder().vertegenwoordigdeBsn(OWNER_BSN).buildAuthentication(),
                digitaleAdresId = UUID.fromString(DIGITALE_ADRES_ID),
            )

            // the digitale adressen are searched scoped to the authenticated user
            val searchRequest = mockServer.takeRequest()
            assertEquals(OWNER_BSN, searchRequest.url.queryParameter("verstrektDoorPartij__partijIdentificator__objectId"))

            val deleteRequest = mockServer.takeRequest()
            assertEquals("DELETE", deleteRequest.method)
            assertEquals(listOf("digitaleadressen", DIGITALE_ADRES_ID), deleteRequest.url.pathSegments.takeLast(2))
        }

    @Test
    fun `should not delete DigitaleAdres of another user`() =
        runAlsTenant {
            // the scoped search of the other user does not return the digitale adres
            mockServer.enqueue(mockJsonResponse(TestHelper.emptyPage))

            assertThrows<GeenToegangException> {
                service.deleteDigitaleAdresById(
                    authentication = JwtBuilder().vertegenwoordigdeBsn(OTHER_BSN).buildAuthentication(),
                    digitaleAdresId = UUID.fromString(DIGITALE_ADRES_ID),
                )
            }

            // no DELETE request left this service
            assertEquals(1, mockServer.requestCount)
            assertEquals("GET", mockServer.takeRequest().method)
        }

    @Test
    fun `findDigitaleAdressen geeft een KoppelingException met correlatie-ID als de bron faalt`() =
        runAlsTenant {
            mockServer.enqueue(MockResponse().setResponseCode(500))

            val fout =
                assertThrows<KoppelingException> {
                    service.findDigitaleAdressen(
                        JwtBuilder().vertegenwoordigdeBsn(OWNER_BSN).buildAuthentication(),
                    )
                }

            assertNotNull(fout.correlatieId)
        }

    @Test
    fun `een mislukte delete van een digitaal adres geeft een fout in plaats van stil te slagen`() =
        runAlsTenant {
            mockServer.enqueue(mockJsonResponse(digitaleAdressenPage))
            mockServer.enqueue(MockResponse().setResponseCode(500))

            assertThrows<KoppelingException> {
                service.deleteDigitaleAdresById(
                    authentication = JwtBuilder().vertegenwoordigdeBsn(OWNER_BSN).buildAuthentication(),
                    digitaleAdresId = UUID.fromString(DIGITALE_ADRES_ID),
                )
            }
        }

    @Test
    fun `findDigitalAdres geeft een fout bij een storing van de bron`() =
        runAlsTenant {
            mockServer.enqueue(MockResponse().setResponseCode(500))

            assertThrows<KoppelingException> { service.findDigitalAdres(UUID.fromString(DIGITALE_ADRES_ID)) }
        }

    @Test
    fun `findDigitalAdres returns null when the Digitale Adres can not be found`() =
        runAlsTenant {
            mockServer.enqueue(MockResponse().setResponseCode(404))

            assertNull(service.findDigitalAdres(UUID.fromString(DIGITALE_ADRES_ID)))
        }

    companion object {
        private const val DIGITALE_ADRES_ID = "1300d2ab-13cb-4c12-9818-3b76e2a5d993"
        private const val OWNER_BSN = "296648875"
        private const val OTHER_BSN = "999999999"

        private val digitaleAdressenPage =
            """
            {
                "count": 1,
                "next": null,
                "previous": null,
                "results": [
                    {
                        "uuid": "$DIGITALE_ADRES_ID",
                        "url": "http://localhost:8007/klantinteracties/api/v1/digitaleadressen/$DIGITALE_ADRES_ID",
                        "adres": "lucas@boom.nl",
                        "soortDigitaalAdres": "email",
                        "omschrijving": "Persoonlijke email adres"
                    }
                ]
            }
            """.trimIndent()
    }
}