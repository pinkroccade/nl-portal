/*
 * Copyright 2026 PinkRoccade Local Government B.V.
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
package nl.nlportal.zgw.taak.service

import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.koppeling.NietGevondenException
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.util.Mapper
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.taak.TestHelper.mockJsonResponse
import nl.nlportal.zgw.taak.TestHelper.resultPage
import nl.nlportal.zgw.taak.TestHelper.url
import nl.nlportal.zgw.taak.tenant.TaakConfiguratie
import nl.nlportal.zgw.taak.domain.TaakStatus
import okhttp3.HttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.UUID

/**
 * Covers the error/fallback and authorization branches of [TaakService]
 * against a mocked Objects API (MockWebServer).
 */
class TaakServiceTest {
    private lateinit var mockServer: MockWebServer
    private var bereik: Bereik = Bereik.Onbeperkt
    private lateinit var service: TaakService

    @BeforeEach
    fun setUp() {
        mockServer = MockWebServer()
        mockServer.start()

        bereik = Bereik.Onbeperkt

        val tenant = TestTenants.tenant(koppelingen = mapOf("objectenapi" to TestTenants.koppeling(mockServer.url("/").toString().trimEnd('/'))), modules = mapOf("taak" to TaakConfiguratie(OBJECT_TYPE_URL, "http://localhost:8010/api/v1/objecttypes/form-definition-type")))
        val objectsApiClient = ObjectsApiClient(TestTenants.register(tenant))
        service =
            TaakService(
                objectsApiClient,
                TestTenants.directory(tenant),
                Machtigingsbereik { bereik },
            )
    }

    @AfterEach
    fun tearDown() {
        mockServer.shutdown()
    }

    @Test
    fun `getTakenV2 geeft een storing van de Objecten API door als KoppelingException`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(MockResponse().setResponseCode(500))

            assertThrows<KoppelingException> { service.getTakenV2(1, 10, burger()) }
        }

    @Test
    fun `getTakenV2 searches open taken of the user by default`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(mockJsonResponse(resultPage(taakJson())))

            val page = service.getTakenV2(1, 10, burger())

            assertEquals(1, page.content.size)
            val url = takeRequestUrl()
            assertEquals(
                setOf(
                    "identificatie__type__exact__bsn",
                    "identificatie__value__exact__$BSN",
                    "status__exact__open",
                ),
                url.dataAttrs(),
            )
            assertEquals(OBJECT_TYPE_URL, url.queryParameter("type"))
            assertEquals("-record__startAt", url.queryParameter("ordering"))
        }

    @Test
    fun `getAlleTakenV2 leest alle pagina's en niet alleen de eerste`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            val volgende = mockServer.url("/objects?page=2").toString()
            mockServer.enqueue(mockJsonResponse(resultPage(taakJson()).replace("\"next\": null", "\"next\": \"$volgende\"").replace("\"count\": 1", "\"count\": 2")))
            mockServer.enqueue(mockJsonResponse(resultPage(taakJson()).replace("\"count\": 1", "\"count\": 2")))

            val taken = service.getAlleTakenV2(burger())

            assertEquals(2, taken.size)
            assertEquals(2, mockServer.requestCount)
            assertEquals("1", takeRequestUrl().queryParameter("page"))
            assertEquals("2", takeRequestUrl().queryParameter("page"))
        }

    @Test
    fun `getAlleTakenV2 faalt in plaats van een kortere lijst als de bron blijft doorverwijzen`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            val volgende = mockServer.url("/objects?page=2").toString()
            repeat(100) { mockServer.enqueue(mockJsonResponse(resultPage(taakJson()).replace("\"next\": null", "\"next\": \"$volgende\""))) }

            val fout = assertThrows<KoppelingException> { service.getAlleTakenV2(burger()) }

            assertEquals(KoppelingFoutsoort.PAGINA_LIMIET, fout.soort)
        }

    @Test
    fun `getTakenV2 geeft niets en doet geen verzoek bij een leeg bereik`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            bereik = Bereik.GEEN

            val pagina = service.getTakenV2(1, 10, burger())

            assertEquals(0, pagina.content.size)
            assertEquals(0, mockServer.requestCount)
        }

    @Test
    fun `getTakenV2 applies status, zaak, title and eigenaar filters`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            val zaakId = UUID.randomUUID()
            bereik = Bereik.Beperkt(taaktypen = linkedSetOf("gzac", "other"))
            mockServer.enqueue(mockJsonResponse(resultPage()))

            service.getTakenV2(1, 10, burger(), zaakId, TaakStatus.AFGEROND, "belasting")

            assertEquals(
                setOf(
                    "identificatie__type__exact__bsn",
                    "identificatie__value__exact__$BSN",
                    "status__exact__afgerond",
                    "koppeling__registratie__exact__zaak",
                    "koppeling__value__icontains__$zaakId",
                    "titel__icontains__belasting",
                    "eigenaar__in__gzac|other",
                ),
                takeRequestUrl().dataAttrs(),
            )
        }

    @Test
    fun `getTaken wraps the result with the number of returned taken`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(mockJsonResponse(resultPage(taakJson(), taakJson())))

            val page = service.getTaken(2, 5, burger())

            assertEquals(2, page.content.size)
            assertEquals(2, page.totalElements)
            assertEquals(2, page.number)
            assertEquals(5, page.size)
        }

    @Test
    fun `getTaakByIdV2 returns the taak for its owner`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(mockJsonResponse(taakJson()))

            val taak = service.getTaakByIdV2(UUID.fromString(TAAK_ID), burger())

            assertEquals(UUID.fromString(TAAK_ID), taak.id)
            assertEquals(TaakStatus.OPEN, taak.status)
        }

    @Test
    fun `getTaakByIdV2 denies access to a taak of another user`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(mockJsonResponse(taakJson()))

            assertThrows<GeenToegangException> {
                service.getTaakByIdV2(UUID.fromString(TAAK_ID), burger("999999999"))
            }
        }

    @Test
    fun `getTaakByIdV2 denies access when the taak type is not allowed`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            bereik = Bereik.GEEN
            mockServer.enqueue(mockJsonResponse(taakJson()))

            assertThrows<GeenToegangException> {
                service.getTaakByIdV2(UUID.fromString(TAAK_ID), burger())
            }
        }

    @Test
    fun `getTaakByIdV2 fails closed when the Objects API answers without a body`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(MockResponse().setResponseCode(200))

            val fout = assertThrows<KoppelingException> { service.getTaakByIdV2(UUID.fromString(TAAK_ID), burger()) }

            assertEquals(KoppelingFoutsoort.ANTWOORD_ONBRUIKBAAR, fout.soort)
        }

    @Test
    fun `getTaakByIdV2 reports a 404 from the Objects API as not found`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(MockResponse().setResponseCode(404))

            assertThrows<NietGevondenException> { service.getTaakByIdV2(UUID.fromString(TAAK_ID), burger()) }
        }

    @Test
    fun `submitTaak completes an open taak and stores the submission`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(mockJsonResponse(taakJson()))
            mockServer.enqueue(mockJsonResponse(taakJson(status = "afgerond")))

            val result = service.submitTaak(UUID.fromString(TAAK_ID), mapOf("voornaam" to "Piet"), burger())

            assertEquals(TaakStatus.AFGEROND, result.status)
            mockServer.takeRequest() // GET
            val put = mockServer.takeRequest()
            assertEquals("PUT", put.method)
            val body = Mapper.get().readTree(put.body.readUtf8())
            assertEquals("afgerond", body.at("/record/data/status").asString())
            assertEquals(Mapper.get().readTree("""{"voornaam": "Piet"}"""), body.at("/record/data/portaalformulier/verzonden_data"))
            assertEquals("BSN:$BSN", body.at("/record/correctedBy").asString())
        }

    @Test
    fun `submitTaakV2 rejects a taak that is not open`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(mockJsonResponse(taakJson(status = "afgerond")))

            val exception = assertThrows<TaakNietOpenException> { service.submitTaakV2(UUID.fromString(TAAK_ID), mapOf("a" to "b"), burger()) }

            assertEquals("Taak is niet open en kan niet afgerond worden", exception.message)
            // nothing was written
            assertEquals(1, mockServer.requestCount)
        }

    @Test
    fun `submitTaakV2 denies access to a taak of another user`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(mockJsonResponse(taakJson()))

            assertThrows<GeenToegangException> {
                service.submitTaakV2(UUID.fromString(TAAK_ID), mapOf("a" to "b"), burger("999999999"))
            }
            assertEquals(1, mockServer.requestCount)
        }

    private fun burger(bsn: String = BSN) = JwtBuilder().vertegenwoordigdeBsn(bsn).buildAuthentication()

    /** Consumes the next recorded request and returns its URL. */
    private fun takeRequestUrl(): HttpUrl = mockServer.takeRequest().url

    /** The individual Objects API filters of the `data_attrs` parameter, without caring about their order. */
    private fun HttpUrl.dataAttrs(): Set<String> = checkNotNull(queryParameter("data_attrs")) { "no data_attrs parameter in $this" }.split(",").toSet()

    private fun taakJson(status: String = "open") =
        """
        {
            "uuid": "$TAAK_ID",
            "type": "$OBJECT_TYPE_URL",
            "record": {
                "index": 9,
                "typeVersion": 1,
                "startAt": "2022-06-01",
                "data": {
                    "titel": "Very important task",
                    "status": "$status",
                    "soort": "portaalformulier",
                    "verloopdatum": "2023-09-20T18:25:43.524Z",
                    "eigenaar": "gzac",
                    "identificatie": { "type": "bsn", "value": "$BSN" },
                    "koppeling": { "registratie": "zaak", "value": "5551a7c5-4e92-43e6-8d23-80359b7e22b7" },
                    "portaalformulier": {
                        "formulier": { "soort": "url", "value": "http://localhost:8010/api/v2/objects/4e40fb4c" },
                        "data": { "voornaam": "Jan" }
                    },
                    "verwerker_taak_id": "58fad5ab-dc2f-11ec-9075-f22a405ce708"
                }
            }
        }
        """.trimIndent()

    companion object {
        private const val TAAK_ID = "58fad5ab-dc2f-11ec-9075-f22a405ce707"
        private const val BSN = "569312863"
        private const val OBJECT_TYPE_URL = "http://localhost:8010/api/v1/objecttypes/3e852115-277a-4570-873a-9a64be3aeb35"
    }
}