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
package nl.nlportal.openklant.client.path

import nl.nlportal.core.testing.TestTenants
import nl.nlportal.openklant.openKlantGeheimen
import nl.nlportal.openklant.openKlantTestTenant
import nl.nlportal.openklant.runAlsTenant
import nl.nlportal.openklant.client.OpenKlant2KlantinteractiesClient
import nl.nlportal.openklant.client.domain.OpenKlant2PartijenFilters
import nl.nlportal.openklant.client.domain.OpenKlant2PartijenFilters.PARTIJ_IDENTIFICATOR_OBJECT_ID
import nl.nlportal.openklant.client.domain.OpenKlant2PartijenFilters.SOORT_PARTIJ
import nl.nlportal.openklant.client.domain.OpenKlant2Partij
import nl.nlportal.openklant.client.domain.PersoonsIdentificatie
import nl.nlportal.openklant.client.domain.SoortPartij
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

class OpenKlant2PartijenPathTest {
    private lateinit var mockServer: MockWebServer
    private lateinit var openKlant2Client: OpenKlant2KlantinteractiesClient

    @BeforeEach
    fun setUp() {
        mockServer = MockWebServer()
        mockServer.start()

        val tenant = openKlantTestTenant(mockServer.url(API_PATH).toString())
        openKlant2Client = OpenKlant2KlantinteractiesClient(TestTenants.register(tenant, geheimen = openKlantGeheimen(tenant)))
    }

    @AfterEach
    internal fun tearDown() {
        mockServer.shutdown()
    }

    @Test
    fun `should apply path to request`() =
        runAlsTenant {
            // when
            mockServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("""{"count":0,"next":null,"previous":null,"results":[]}"""),
            )

            // given
            openKlant2Client.path<Partijen>().get()
            val request = mockServer.takeRequest()

            // then
            assertEquals("$API_PATH$PATH", request.requestUrl?.encodedPath)
        }

    @Test
    fun `get - should apply query parameters to request`() =
        runAlsTenant {
            // when
            val filters =
                listOf(
                    OpenKlant2PartijenFilters.PAGE to 1,
                    SOORT_PARTIJ to SoortPartij.PERSOON,
                    PARTIJ_IDENTIFICATOR_OBJECT_ID to "999990755",
                )
            mockServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("""{"count":0,"next":null,"previous":null,"results":[]}"""),
            )

            // given
            openKlant2Client.path<Partijen>().get(filters)
            val request = mockServer.takeRequest()

            // then
            assertEquals("1", request.requestUrl?.queryParameter("page"))
            assertEquals("persoon", request.requestUrl?.queryParameter(SOORT_PARTIJ.toString()))
            assertEquals("999990755", request.requestUrl?.queryParameter(PARTIJ_IDENTIFICATOR_OBJECT_ID.toString()))
        }

    @Test
    fun `get - should follow next pages until all partijen are read`() =
        runAlsTenant {
            // given
            val partij = """{"indicatieActief":true,"soortPartij":"organisatie","partijIdentificatie":{"naam":"%s"}}"""
            val volgende = mockServer.url("$API_PATH$PATH?page=2")
            mockServer.enqueue(jsonResponse("""{"count":2,"next":"$volgende","previous":null,"results":[${partij.format("een")}]}"""))
            mockServer.enqueue(jsonResponse("""{"count":2,"next":null,"previous":null,"results":[${partij.format("twee")}]}"""))

            // when
            val partijen = openKlant2Client.path<Partijen>().get()

            // then
            assertEquals(2, partijen.size)
            assertEquals(2, mockServer.requestCount)
        }

    private fun jsonResponse(body: String) =
        MockResponse()
            .setResponseCode(200)
            .addHeader("Content-Type", "application/json")
            .setBody(body)

    @Test
    fun `put - should send the partij to the path of its uuid`() =
        runAlsTenant {
            val uuid = UUID.randomUUID()
            mockServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("""{"indicatieActief":true,"soortPartij":"persoon","uuid":"$uuid","partijIdentificatie":{}}"""),
            )

            openKlant2Client.path<Partijen>().put(somePartij(uuid))
            val request = mockServer.takeRequest()

            assertEquals("PUT", request.method)
            assertEquals("$API_PATH$PATH/$uuid", request.requestUrl?.encodedPath)
        }

    @Test
    fun `put - a partij without uuid is refused before any request is made`() =
        runAlsTenant {
            val fout = assertThrows<IllegalStateException> { openKlant2Client.path<Partijen>().put(somePartij(null)) }

            assertEquals("Een partij zonder uuid kan niet worden bijgewerkt", fout.message)
            assertEquals(0, mockServer.requestCount)
        }

    private fun somePartij(uuid: UUID?) =
        OpenKlant2Partij(
            indicatieActief = true,
            soortPartij = SoortPartij.PERSOON,
            partijIdentificatie = PersoonsIdentificatie(),
            uuid = uuid,
        )

    companion object {
        const val PATH = "/partijen"
        const val API_PATH = "/myapi/v1"
    }
}