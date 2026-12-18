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
package nl.nlportal.zakenapi.client

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.modulestatus.ModuleState
import nl.nlportal.core.modulestatus.Oorzaak
import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.request.ObjectType
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertFailsWith

@ExperimentalCoroutinesApi
class ZakenApiClientTest {
    lateinit var host: String
    lateinit var mockServer: MockWebServer
    lateinit var zakenApiClient: ZakenApiClient
    val moduleStatus = ModuleStatusRegistry()

    @BeforeEach
    fun setUp() {
        mockServer = MockWebServer()
        mockServer.start()

        host = "http://${mockServer.hostName}:${mockServer.port}"
        zakenApiClient = bouwClient()
    }

    /** De Zaken API van tenant Bosrand: koppeling met ZGW-JWT naar de nepserver en de modulegegevens uit het tenantbestand. */
    private fun bouwClient(configuratie: ZakenConfiguratie = ZakenTestConfiguratie.enkeleBron()): ZakenApiClient {
        val tenant =
            TestTenants.tenant(
                koppelingen = mapOf("zakenapi" to TestTenants.zgwKoppeling(host, "gzac", "zaken-secret")),
                modules = mapOf(ZakenTenantConfiguratie.NAAM to configuratie),
            )
        val register = TestTenants.register(tenant, status = moduleStatus)
        return ZakenApiClient(register, TestTenants.directory(tenant), CatalogiApiClient(register), ZakenTestConfiguratie.HOOFDBRON)
    }

    /** Draait [blok] als tenant Bosrand, zoals de tenantresolutie dat voor een request doet. */
    private fun tenantTest(blok: suspend () -> Unit) = runTest { TestTenants.alsTenant { blok() } }

    @AfterEach
    internal fun tearDown() {
        mockServer.shutdown()
    }

    @Test
    fun `zaak url - generated correctly`() =
        tenantTest {
            val value = zakenApiClient.getZaakUrl(UUID.fromString("2941048a-7290-4a78-8c4e-14feaec137dc"))

            assertEquals("$host/zaken/api/v1/zaken/2941048a-7290-4a78-8c4e-14feaec137dc", value)
        }

    @Test
    fun `zoeken - succesvol antwoord zet de modulestatus op UP`() =
        tenantTest {
            mockServer.enqueue(emptyZakenResponse())

            zakenApiClient.zoeken().search().retrieve()

            assertEquals(ModuleState.UP, moduleStatus.snapshot().single().status)
        }

    @Test
    fun `zoeken - een 503 zet de modulestatus op DEGRADED`() =
        tenantTest {
            mockServer.enqueue(MockResponse().setResponseCode(503))

            val _ = runCatching { zakenApiClient.zoeken().search().retrieve() }

            assertEquals(ModuleState.DEGRADED, moduleStatus.snapshot().single().status)
        }

    @Test
    fun `zoeken - een 404 blijft een KoppelingException en nooit een ResponseStatusException`() {
        mockServer.enqueue(MockResponse().setResponseCode(404))

        return tenantTest {
            val fout = assertFailsWith<KoppelingException> { zakenApiClient.zoeken().search().retrieve() }

            assertEquals(404, fout.status)
        }
    }

    @Test
    fun `een 401 of 403 van de bron is een KoppelingException van soort TOEGANG_GEWEIGERD en nooit een ResponseStatusException`() =
        tenantTest {
            listOf(401, 403).forEach { code ->
                mockServer.enqueue(MockResponse().setResponseCode(code))

                val fout = assertFailsWith<KoppelingException> { zakenApiClient.zoeken().search().retrieve() }

                assertEquals(KoppelingFoutsoort.TOEGANG_GEWEIGERD, fout.soort)
                assertEquals(code, fout.status)
            }
        }

    @Test
    fun `een 401 van de bron zet de modulestatus op toegang geweigerd en de oorzaak staat niet in het bericht`() =
        tenantTest {
            mockServer.enqueue(
                MockResponse().setResponseCode(401).setHeader("Content-Type", "application/problem+json").setBody("""{"title":"Token van client gzac ongeldig","status":401}"""),
            )

            val fout = assertFailsWith<KoppelingException> { zakenApiClient.zoeken().search().retrieve() }

            assertEquals(Oorzaak.TOEGANG_GEWEIGERD, moduleStatus.snapshot().single().reden)
            assertFalse(fout.message!!.contains("gzac"))
        }

    @Test
    fun `zoeken - verzoek is een POST naar _zoek met de juiste headers`() {
        mockServer.enqueue(emptyZakenResponse())

        return tenantTest {
            zakenApiClient.zoeken().search().retrieve()

            val request = mockServer.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/zaken/api/v1/zaken/_zoek", request.path)
            assertEquals("Bearer ", request.getHeader("Authorization")?.substring(0, 7))
            assertEquals("EPSG:4326", request.getHeader("Accept-Crs"))
            assertEquals("EPSG:4326", request.getHeader("Content-Crs"))
            assertEquals(true, request.getHeader("Content-Type")?.startsWith("application/json"))
        }
    }

    @Test
    fun `zoeken - de zoekcriteria staan in de body`() {
        mockServer.enqueue(emptyZakenResponse())

        return tenantTest {
            zakenApiClient
                .zoeken()
                .search()
                .ofZaakType("https://localhost:1000/type")
                .withBsn("BSN")
                .withKvk("KVK")
                .retrieve()

            val body = mockServer.takeRequest().body.readUtf8()
            assertEquals(
                """{"zaaktype":["https://localhost:1000/type"],""" +
                    """"rol__betrokkeneIdentificatie__natuurlijkPersoon__inpBsn":["BSN"],""" +
                    """"rol__betrokkeneIdentificatie__nietNatuurlijkPersoon__annIdentificatie":["KVK"]}""",
                body,
            )
        }
    }

    @Test
    fun `zoeken - een burger wordt gezocht op BSN`() {
        mockServer.enqueue(emptyZakenResponse())

        return tenantTest {
            zakenApiClient
                .zoeken()
                .search()
                .withAuthentication(JwtBuilder().vertegenwoordigdeBsn("123").buildAuthentication())
                .retrieve()

            assertEquals(
                """{"rol__betrokkeneIdentificatie__natuurlijkPersoon__inpBsn":["123"]}""",
                mockServer.takeRequest().body.readUtf8(),
            )
        }
    }

    @Test
    fun `zoeken - een bedrijf wordt gezocht op KVK`() {
        mockServer.enqueue(emptyZakenResponse())

        return tenantTest {
            zakenApiClient
                .zoeken()
                .search()
                .withAuthentication(JwtBuilder().vertegenwoordigdeKvk("123").buildAuthentication())
                .retrieve()

            assertEquals(
                """{"rol__betrokkeneIdentificatie__nietNatuurlijkPersoon__annIdentificatie":["123"]}""",
                mockServer.takeRequest().body.readUtf8(),
            )
        }
    }

    @Test
    fun `zoeken - een bedrijf met een vestiging wordt gezocht op vestiging`() {
        mockServer.enqueue(emptyZakenResponse())

        return tenantTest {
            zakenApiClient
                .zoeken()
                .search()
                .withAuthentication(JwtBuilder().vestigingsNummerKvk("123", "000012345678").buildAuthentication())
                .retrieve()

            val body = mockServer.takeRequest().body.readUtf8()
            assertTrue(body.contains(""""rol__betrokkeneIdentificatie__vestiging__vestigingsNummer":["000012345678"]"""))
            assertTrue(body.contains(""""rol__betrokkeneIdentificatie__vestiging__kvkNummer":["123"]"""))
        }
    }

    @Test
    fun `zoeken - een bedrijf met een vestiging wordt gezocht als niet-natuurlijk persoon als dat zo is ingesteld`() {
        zakenApiClient = bouwClient(ZakenTestConfiguratie.enkeleBron(nnpKvkQueryIdentificatoren = true))
        mockServer.enqueue(emptyZakenResponse())

        return tenantTest {
            zakenApiClient
                .zoeken()
                .search()
                .withAuthentication(JwtBuilder().vestigingsNummerKvk("123", "000012345678").buildAuthentication())
                .retrieve()

            val body = mockServer.takeRequest().body.readUtf8()
            assertTrue(body.contains(""""rol__betrokkeneIdentificatie__nietNatuurlijkPersoon__vestigingsNummer":["000012345678"]"""))
            assertTrue(body.contains(""""rol__betrokkeneIdentificatie__nietNatuurlijkPersoon__kvkNummer":["123"]"""))
        }
    }

    @Test
    fun `zoeken - page en pageSize gaan als queryparameter en niet in de body`() {
        mockServer.enqueue(emptyZakenResponse())

        return tenantTest {
            zakenApiClient
                .zoeken()
                .search()
                .withBsn("BSN")
                .page(2)
                .pageSize(5)
                .retrieve()

            val request = mockServer.takeRequest()
            assertEquals("2", request.requestUrl?.queryParameter("page"))
            assertEquals("5", request.requestUrl?.queryParameter("pageSize"))
            assertFalse(request.body.readUtf8().contains("page"))
        }
    }

    @Test
    fun `zoeken - retrieveAll haalt elke pagina op via het paginanummer`() {
        pagedRetrieve(
            listOf(
                listOf(zaak("1941048a-7290-4a78-8c4e-14feaec137dc")),
                listOf(zaak("2941048a-7290-4a78-8c4e-14feaec137dc")),
            ),
        ).forEach { mockServer.enqueue(it) }

        return tenantTest {
            val response = zakenApiClient.zoeken().search().retrieveAll()

            assertEquals(2, response.size)
            assertEquals(response[0].uuid, UUID.fromString("1941048a-7290-4a78-8c4e-14feaec137dc"))
            assertEquals(response[1].uuid, UUID.fromString("2941048a-7290-4a78-8c4e-14feaec137dc"))
            assertEquals("1", mockServer.takeRequest().requestUrl?.queryParameter("page"))
            assertEquals("2", mockServer.takeRequest().requestUrl?.queryParameter("page"))
        }
    }

    @Test
    fun `zoeken - retrieveAll begint bij de gevraagde pagina`() {
        pagedRetrieve(listOf(listOf(zaak()), listOf(zaak()))).forEach { mockServer.enqueue(it) }

        return tenantTest {
            zakenApiClient
                .zoeken()
                .search()
                .page(3)
                .retrieveAll()

            assertEquals("3", mockServer.takeRequest().requestUrl?.queryParameter("page"))
            assertEquals("4", mockServer.takeRequest().requestUrl?.queryParameter("page"))
        }
    }

    @Test
    fun `zoeken - retrieveAll met succes zet de modulestatus op UP`() {
        pagedRetrieve(listOf(listOf(zaak()), listOf(zaak()))).forEach { mockServer.enqueue(it) }

        return tenantTest {
            zakenApiClient.zoeken().search().retrieveAll()

            assertEquals(ModuleState.UP, moduleStatus.snapshot().single().status)
        }
    }

    @Test
    fun `zoeken - retrieveAll met een 503 op een latere pagina zet de modulestatus op DEGRADED en geeft geen deellijst`() {
        pagedRetrieve(listOf(listOf(zaak()), listOf(zaak())))[0].let { mockServer.enqueue(it) }
        mockServer.enqueue(MockResponse().setResponseCode(503))

        return tenantTest {
            assertFailsWith<KoppelingException> { zakenApiClient.zoeken().search().retrieveAll() }

            assertEquals(ModuleState.DEGRADED, moduleStatus.snapshot().single().status)
        }
    }

    @Test
    fun `zoeken - retrieveAll voorbij het maximum aantal pagina's is een PAGINA_LIMIET en geen storing`() {
        mockServer.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = pagedRetrieve(listOf(listOf(zaak()), listOf(zaak())))[0]
            }

        return tenantTest {
            val fout = assertFailsWith<KoppelingException> { zakenApiClient.zoeken().search().retrieveAll() }

            assertEquals(KoppelingFoutsoort.PAGINA_LIMIET, fout.soort)
            assertEquals(KoppelingClient.MAX_PAGINAS, mockServer.requestCount)
            assertEquals(ModuleState.UP, moduleStatus.snapshot().single().status)
        }
    }

    @Test
    fun `zaken get - get single zaak`() {
        mockServer.enqueue(
            emptyZakenResponse().setBody(
                zaak("2941048a-7290-4a78-8c4e-14feaec137dc"),
            ),
        )

        tenantTest {
            val response =
                zakenApiClient.zaken().get(UUID.fromString("2941048a-7290-4a78-8c4e-14feaec137dc")).retrieve()

            assertNotNull(response)
            assertEquals(response.uuid, UUID.fromString("2941048a-7290-4a78-8c4e-14feaec137dc"))

            val request = mockServer.takeRequest()
            assertEquals("/zaken/api/v1/zaken/2941048a-7290-4a78-8c4e-14feaec137dc", request.path)
        }
    }

    fun emptyZakenResponse(): MockResponse = pagedRetrieve(listOf(listOf()))[0]

    fun zaak(uuid: String = "1941048a-7290-4a78-8c4e-14feaec137dc"): String =
        """
        {
            "uuid": "$uuid",
            "url": "http://localhost:1000",
            "identificatie": "ABC",
            "omschrijving": "ABCD",
            "zaaktype": "http://localhost:1000/type",
            "startdatum": "2024-10-10"
        }
        """.trimIndent()

    @Test
    fun `search zakeninformatieobjecten - filters`() {
        mockServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    listOf(
                        zaakInformatieobjecten(),
                        zaakInformatieobjecten(),
                    ).joinToString(prefix = "[", postfix = "]"),
                ).addHeader("Content-Type", "application/json; charset=utf-8"),
        )

        return tenantTest {
            val response =
                zakenApiClient
                    .zaakInformatieobjecten()
                    .search()
                    .forZaak("http://localhost:1000/zaak")
                    .ofInformatieobject("http://localhost:1000/informatieobject")
                    .retrieve()

            assertEquals(2, response.size)
            assertEquals("1941048a-7290-4a78-8c4e-14feaec137dc", response[0].uuid)
            assertEquals("1941048a-7290-4a78-8c4e-14feaec137dc", response[1].uuid)

            val request = mockServer.takeRequest()
            assertEquals("http://localhost:1000/zaak", request.requestUrl?.queryParameter("zaak"))
            assertEquals(
                "http://localhost:1000/informatieobject",
                request.requestUrl?.queryParameter("informatieobject"),
            )
            assertEquals(2, request.requestUrl?.queryParameterNames?.size)
            assertEquals(true, request.path?.startsWith("/zaken/api/v1/zaakinformatieobjecten"))
        }
    }

    private fun zaakInformatieobjecten(uuid: String = "1941048a-7290-4a78-8c4e-14feaec137dc"): String =
        """
        {
        "url": "http://example.com",
        "uuid": "$uuid",
        "informatieobject": "http://example.com",
        "zaak": "http://example.com",
        "aardRelatieWeergave": "Hoort bij, omgekeerd: kent",
        "titel": "string",
        "beschrijving": "string",
        "registratiedatum": "2019-08-24T14:15:22Z"
        }
        """.trimIndent()

    @Test
    fun `search zaakobjecten - filters`() {
        pagedRetrieve(
            listOf(
                listOf(
                    zaakObjecten(),
                    zaakObjecten(),
                ),
            ),
        ).forEach { mockServer.enqueue(it) }

        return tenantTest {
            val response =
                zakenApiClient
                    .zaakObjecten()
                    .search()
                    .forZaak("http://localhost/zaak")
                    .ofObject("http://localhost/object")
                    .ofObjectType(ObjectType.WOZ_OBJECT)
                    .retrieveAll()

            assertEquals(2, response.size)
            assertEquals("095be615-a8ad-4c33-8e9c-c7612fbf6c9f", response[0].uuid)
            assertEquals("095be615-a8ad-4c33-8e9c-c7612fbf6c9f", response[1].uuid)

            val request = mockServer.takeRequest()
            assertEquals("http://localhost/zaak", request.requestUrl?.queryParameter("zaak"))
            assertEquals("http://localhost/object", request.requestUrl?.queryParameter("object"))
            assertEquals("woz_object", request.requestUrl?.queryParameter("objectType"))
            assertEquals(3, request.requestUrl?.queryParameterNames?.size)
            assertEquals(true, request.path?.startsWith("/zaken/api/v1/zaakobjecten"))
        }
    }

    fun zaakObjecten(uuid: String = "095be615-a8ad-4c33-8e9c-c7612fbf6c9f"): String =
        """
        {
        "url": "http://example.com",
        "uuid": "$uuid",
        "zaak": "http://example.com",
        "object": "http://example.com",
        "objectType": "adres",
        "objectTypeOverige": "string",
        "relatieomschrijving": "string"
        }
        """.trimIndent()

    @Test
    fun `search zaak rollen - filters`() {
        pagedRetrieve(
            listOf(
                listOf(
                    zaakRollen(),
                    zaakRollen(),
                ),
            ),
        ).forEach { mockServer.enqueue(it) }

        return tenantTest {
            val response =
                zakenApiClient
                    .zaakRollen()
                    .search()
                    .forZaak("http://localhost/zaak")
                    .withBsn("BSN")
                    .withKvk("KVK")
                    .retrieveAll()

            assertEquals(2, response.size)
            assertEquals(UUID.fromString("095be615-a8ad-4c33-8e9c-c7612fbf6c9f"), response[0].uuid)
            assertEquals(UUID.fromString("095be615-a8ad-4c33-8e9c-c7612fbf6c9f"), response[1].uuid)

            val request = mockServer.takeRequest()
            assertEquals("http://localhost/zaak", request.requestUrl?.queryParameter("zaak"))
            assertEquals(
                "BSN",
                request.requestUrl?.queryParameter("betrokkeneIdentificatie__natuurlijkPersoon__inpBsn"),
            )
            assertEquals(
                "KVK",
                request.requestUrl?.queryParameter("betrokkeneIdentificatie__nietNatuurlijkPersoon__annIdentificatie"),
            )
            assertEquals(3, request.requestUrl?.queryParameterNames?.size)
            assertEquals(true, request.path?.startsWith("/zaken/api/v1/rollen"))
        }
    }

    fun zaakRollen(uuid: String = "095be615-a8ad-4c33-8e9c-c7612fbf6c9f"): String =
        """
        {
        "url": "http://example.com",
        "uuid": "$uuid",
        "zaak": "http://example.com",
        "betrokkene": "http://example.com",
        "betrokkeneType": "natuurlijk_persoon",
        "roltype": "http://example.com",
        "omschrijving": "string",
        "omschrijvingGeneriek": "string",
        "roltoelichting": "string",
        "registratiedatum": "2019-08-24T14:15:22Z",
        "indicatieMachtiging": "gemachtigde"
        }
        """.trimIndent()

    @Test
    fun `search zaak statussen - filters`() {
        pagedRetrieve(
            listOf(
                listOf(
                    zaakStatus(),
                    zaakStatus(),
                ),
            ),
        ).forEach {
            mockServer.enqueue(it)
        }

        return tenantTest {
            val response =
                zakenApiClient
                    .zaakStatussen()
                    .search()
                    .forZaak("http://localhost/zaak")
                    .forStatustype("status")
                    .retrieveAll()

            assertEquals(2, response.size)
            assertEquals(UUID.fromString("095be615-a8ad-4c33-8e9c-c7612fbf6c9f"), response[0].uuid)
            assertEquals(UUID.fromString("095be615-a8ad-4c33-8e9c-c7612fbf6c9f"), response[1].uuid)

            val request = mockServer.takeRequest()
            assertEquals("http://localhost/zaak", request.requestUrl?.queryParameter("zaak"))
            assertEquals("status", request.requestUrl?.queryParameter("statustype"))
            assertEquals(2, request.requestUrl?.queryParameterNames?.size)
            assertEquals(true, request.path?.startsWith("/zaken/api/v1/statussen"))
        }
    }

    fun zaakStatus(uuid: String = "095be615-a8ad-4c33-8e9c-c7612fbf6c9f"): String =
        """
        {
        "url": "http://example.com",
        "uuid": "$uuid",
        "zaak": "http://example.com",
        "statustype": "http://example.com",
        "datumStatusGezet": "2019-08-24T14:15:22Z",
        "statustoelichting": "string"
        }
        """.trimIndent()

    fun pagedRetrieve(pages: List<List<String>>): List<MockResponse> {
        val count = pages.fold(0) { acc, n -> acc + n.size }

        return pages
            .mapIndexed { index, results ->
                val next =
                    if (pages.size - 1 == index) {
                        "null"
                    } else {
                        "\"" + host + "?page=${index + 1}\""
                    }

                """
                {
                "count": "$count",
                "next": $next,
                "previous": null,
                "results": [${results.joinToString()}]
                }
                """.trimIndent()
            }.map {
                MockResponse()
                    .setResponseCode(200)
                    .setBody(it)
                    .addHeader("Content-Type", "application/json; charset=utf-8")
            }
    }
}