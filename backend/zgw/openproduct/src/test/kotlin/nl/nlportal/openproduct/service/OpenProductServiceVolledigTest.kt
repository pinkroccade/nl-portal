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
package nl.nlportal.openproduct.service

import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.openProductGeheimen
import nl.nlportal.openproduct.openProductTestTenant
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.zakenapi.service.ZakenApiService
import nl.nlportal.zgw.taak.service.TaakService
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import nl.nlportal.openproduct.client.domain.OpenProductThema
import nl.nlportal.openproduct.client.domain.OpenProductThemaProductType
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.assertFailsWith

/*
 * Volledige lijsten uit OpenProduct (ticket #1200; principe P-17, ADR 0030 besluit 7, 8 en 9).
 *
 * Veel aanroepen van OpenProductService bedoelen de volledige lijst (alle thema's, de producten van een thema, de acties van een
 * producttype) en lazen daarvoor ooit alleen pagina 1 met paginagrootte 999. Had de bron meer dan 999 items, dan kreeg de
 * inwoner een stil afgekapte lijst als volledig te zien. Deze tests laten de bron daarom meer dan één pagina geven (met een
 * `next`-URL onder de basis-URL van de koppeling) en eisen dat de service alle pagina's leest, en dat een bron die blijft
 * doorverwijzen een KoppelingException met soort PAGINA_LIMIET geeft in plaats van een stil kortere lijst.
 *
 * De bron is een MockWebServer met een eigen Dispatcher (BronMetPaginas): per pad een lijst pagina's, een telling van de
 * verzoeken per pad (om te bewijzen dat één pagina nog steeds één bronaanroep kost) en een modus "oneindig" voor de paginalimiet.
 * Aanroepen die de gebruiker zelf via GraphQL laat pagineren (getThemas, getProducten en getActies met de pageNumber en pageSize van de
 * gebruiker) blijven één pagina en komen hier niet voor.
 */
class OpenProductServiceVolledigTest {
    @Mock
    private lateinit var documentenApiService: DocumentenApiService

    @Mock
    private lateinit var taakService: TaakService

    @Mock
    private lateinit var zakenApiService: ZakenApiService

    private lateinit var mockServer: MockWebServer
    private lateinit var bron: BronMetPaginas
    private lateinit var service: OpenProductService

    private val authentication = JwtBuilder().vertegenwoordigdeBsn("123456789").buildAuthentication()

    @BeforeEach
    fun setUp() {
        MockitoAnnotations.openMocks(this)
        mockServer = MockWebServer()
        bron = BronMetPaginas()
        mockServer.dispatcher = bron
        mockServer.start()
        bron.host = "http://${mockServer.hostName}:${mockServer.port}"

        val tenant = openProductTestTenant(bron.host)
        val register = TestTenants.register(tenant, geheimen = openProductGeheimen(tenant))
        service =
            OpenProductService(
                openProductClient = OpenProductClient(register),
                openProductTypeClient = OpenProductTypeClient(register),
                zakenApiService = zakenApiService,
                machtigingsbereik = Machtigingsbereik { Bereik.Onbeperkt },
                documentenApiService = documentenApiService,
                taakService = taakService,
            )
    }

    @AfterEach
    fun tearDown() {
        mockServer.shutdown()
    }

    @Test
    fun `getHoofdThemas leest alle pagina's`() =
        metTenant {
            val a = UUID.randomUUID()
            val b = UUID.randomUUID()
            bron.pagina("/themas", thema(a), thema(b))

            val resultaat = service.getHoofdThemas(authentication)

            assertEquals(setOf(a, b), resultaat.map { it.uuid }.toSet())
            assertEquals(2, bron.aantal("/themas"))
        }

    @Test
    fun `getThemasHierarchy vindt een subthema op een latere pagina`() =
        metTenant {
            val hoofd = UUID.randomUUID()
            val sub = UUID.randomUUID()
            bron.pagina("/themas", thema(hoofd), thema(sub, hoofdThema = hoofd))

            val resultaat = service.getThemasHierarchy(authentication)

            assertEquals(1, resultaat.size)
            assertEquals(listOf(sub), resultaat.single().subThemas!!.map { it.thema.uuid })
        }

    @Test
    fun `getThemaHierarchy vindt een subthema op een latere pagina`() =
        metTenant {
            val hoofd = UUID.randomUUID()
            val sub = UUID.randomUUID()
            bron.enkel("/themas/$hoofd", thema(hoofd))
            bron.pagina("/themas", thema(hoofd), thema(sub, hoofdThema = hoofd))

            val resultaat = service.getThemaHierarchy(authentication, hoofd)

            assertEquals(listOf(sub), resultaat.single().subThemas!!.map { it.thema.uuid })
        }

    @Test
    fun `getHoofdThemasByProducten leest alle pagina's van producten en thema's`() =
        metTenant {
            val producttype = UUID.randomUUID()
            val hoofd = UUID.randomUUID()
            // Het product en het thema dat het koppelt staan beide op pagina 2.
            bron.pagina("/producten", product(UUID.randomUUID(), UUID.randomUUID()), product(UUID.randomUUID(), producttype))
            bron.pagina("/themas", thema(UUID.randomUUID()), thema(hoofd, producttypen = listOf(producttype)))

            val resultaat = service.getHoofdThemasByProducten(authentication)

            assertEquals(listOf(hoofd), resultaat.map { it.uuid })
            assertEquals(2, bron.aantal("/producten"))
            assertEquals(2, bron.aantal("/themas"))
        }

    @Test
    fun `getThemaProducten leest alle pagina's`() =
        metTenant {
            val a = UUID.randomUUID()
            val b = UUID.randomUUID()
            bron.pagina("/producten", product(a, UUID.randomUUID()), product(b, UUID.randomUUID()))

            val resultaat = service.getThemaProducten(authentication, themaObject(UUID.randomUUID()))

            assertEquals(listOf(a, b), resultaat.map { it.uuid })
        }

    @Test
    fun `getThemaLinks leest alle pagina's per producttype`() =
        metTenant {
            val producttype = UUID.randomUUID()
            val a = UUID.randomUUID()
            val b = UUID.randomUUID()
            bron.pagina("/links", link(a), link(b))

            val resultaat = service.getThemaLinks(themaObject(UUID.randomUUID(), listOf(producttype)))

            assertEquals(listOf(a, b), resultaat.map { it.uuid })
        }

    @Test
    fun `getProductActies leest alle pagina's`() =
        metTenant {
            val a = UUID.randomUUID()
            val b = UUID.randomUUID()
            bron.pagina("/acties", actie(a), actie(b))

            val resultaat = service.getProductActies(UUID.randomUUID())

            assertEquals(listOf(a, b), resultaat.map { it.uuid })
        }

    @Test
    fun `een lijst van één pagina kost één bronaanroep`() =
        metTenant {
            val a = UUID.randomUUID()
            bron.enkel("/themas", thema(a))
            bron.enkel("/acties", actie(a))

            assertEquals(listOf(a), service.getHoofdThemas(authentication).map { it.uuid })
            assertEquals(listOf(a), service.getProductActies(UUID.randomUUID()).map { it.uuid })

            assertEquals(1, bron.aantal("/themas"))
            assertEquals(1, bron.aantal("/acties"))
        }

    @Test
    fun `een bron die blijft doorverwijzen geeft PAGINA_LIMIET en geen stil kortere lijst`() =
        metTenant {
            bron.oneindig("/themas", thema(UUID.randomUUID()))

            val fout = assertFailsWith<KoppelingException> { service.getHoofdThemas(authentication) }

            assertEquals(KoppelingFoutsoort.PAGINA_LIMIET, fout.soort)
            assertEquals(KoppelingClient.MAX_PAGINAS, bron.aantal("/themas"))
        }

    private fun metTenant(blok: suspend () -> Unit) = runTest(ReactorContext(TestTenants.tenantContext())) { blok() }

    private fun themaObject(
        uuid: UUID,
        producttypen: List<UUID> = emptyList(),
    ) = OpenProductThema(
        uuid = uuid,
        naam = "thema",
        producttypen =
            producttypen.map {
                OpenProductThemaProductType(
                    uuid = it,
                    code = "c",
                    uniformeProductNaam = "u",
                    aanmaakDatum = ZonedDateTime.now(),
                    updateDatum = ZonedDateTime.now(),
                )
            },
        aanmaakDatum = ZonedDateTime.now(),
        updateDatum = ZonedDateTime.now(),
    )

    private fun thema(
        uuid: UUID,
        hoofdThema: UUID? = null,
        producttypen: List<UUID> = emptyList(),
    ): String =
        """{"uuid":"$uuid","naam":"thema","gepubliceerd":true,"hoofd_thema":${hoofdThema?.let { "\"$it\"" }},
            |"producttypen":[${producttypen.joinToString(",") { producttype(it) }}],
            |"aanmaak_datum":"2026-01-01T00:00:00Z","update_datum":"2026-01-01T00:00:00Z"}
        """.trimMargin().replace("\n", "")

    private fun producttype(uuid: UUID) = """{"uuid":"$uuid","code":"c","uniforme_product_naam":"u","aanmaak_datum":"2026-01-01T00:00:00Z","update_datum":"2026-01-01T00:00:00Z"}"""

    private fun product(
        uuid: UUID,
        producttype: UUID,
    ) = """{"uuid":"$uuid","naam":"p","aanmaak_datum":"2026-01-01T00:00:00Z","update_datum":"2026-01-01T00:00:00Z",
            |"producttype":${producttype(producttype)},"status":"actief","frequentie":"eenmalig"}
        """.trimMargin().replace("\n", "")

    private fun link(uuid: UUID) = """{"uuid":"$uuid","url":"https://example.nl","naam":"l"}"""

    private fun actie(uuid: UUID) = """{"uuid":"$uuid","naam":"a","url":"https://example.nl"}"""
}

/*
 * De testbron van OpenProductServiceVolledigTest: een Dispatcher die per pad een rij pagina's teruggeeft in de vorm van OpenProduct
 * (`count`, `next`, `previous`, `results`). `pagina(pad, items...)` maakt van elk item een eigen pagina, dus twee items zijn twee
 * pagina's; `next` is een absolute URL onder de basis-URL, zoals de bron die teruggeeft. `enkel` zet alle items op één pagina,
 * `oneindig` verwijst altijd door naar een volgende pagina (voor de paginalimiet). Pad `/themas/<uuid>` (een enkel item) geeft
 * de ruwe JSON van `enkel`. `aantal(pad)` telt de verzoeken per pad.
 */
class BronMetPaginas : Dispatcher() {
    lateinit var host: String
    private val paginas = ConcurrentHashMap<String, List<String>>()
    private val enkelvoudig = ConcurrentHashMap<String, String>()
    private val oneindigePaden = ConcurrentHashMap<String, String>()
    private val tellers = ConcurrentHashMap<String, Int>()

    fun pagina(
        pad: String,
        vararg items: String,
    ) {
        paginas[pad] = items.toList()
    }

    fun enkel(
        pad: String,
        vararg items: String,
    ) {
        if (pad.removePrefix("/").contains("/")) enkelvoudig[pad] = items.single() else paginas[pad] = listOf(items.joinToString(","))
    }

    fun oneindig(
        pad: String,
        item: String,
    ) {
        oneindigePaden[pad] = item
    }

    fun aantal(pad: String): Int = tellers[pad] ?: 0

    override fun dispatch(request: RecordedRequest): MockResponse {
        val pad = request.requestUrl!!.encodedPath
        tellers.merge(pad, 1, Int::plus)
        enkelvoudig[pad]?.let { return json(it) }
        val nummer = request.requestUrl!!.queryParameter("page")?.toInt() ?: 1
        oneindigePaden[pad]?.let { return json("""{"count":1000000,"next":"$host$pad?page=${nummer + 1}","results":[$it]}""") }
        val rij = paginas[pad] ?: return MockResponse().setResponseCode(404)
        val volgende = if (nummer < rij.size) "\"$host$pad?page=${nummer + 1}\"" else "null"
        return json("""{"count":${rij.size},"next":$volgende,"previous":null,"results":[${rij[nummer - 1]}]}""")
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
}