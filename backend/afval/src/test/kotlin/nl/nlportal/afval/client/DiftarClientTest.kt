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
package nl.nlportal.afval.client

import nl.nlportal.afval.AfvalKoppeling
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.tenancy.TenantKoppelingAuth
import nl.nlportal.core.tenancy.TenantKoppelingAuthType
import nl.nlportal.core.testing.TestTenants
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.fail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate
import java.time.OffsetDateTime

/** De client voor de Diftar Ledigingen API (ticket #929): de scenario's van de Diftar-mock, tegen een [MockWebServer]. */
internal class DiftarClientTest {
    private lateinit var server: MockWebServer
    private val bosrand = TestTenants.BOSRAND
    private val periode = DiftarPeriode(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))

    @BeforeEach
    fun setUp() {
        server = MockWebServer().also { it.start() }
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `veel-ledigingen volgt alle pagina's via next en geeft samen 52 ledigingen`() {
        server.dispatcher = ledigingen(totaal = 52)
        val client = client()

        val uitkomst = TestTenants.metTenant(bosrand) { client.ledigingen(Adresvelden("1234AB", 12), periode) }

        val items = (uitkomst as? DiftarUitkomst.Gevonden<Lediging>)?.items ?: fail("verwacht Gevonden, maar kreeg $uitkomst")
        assertThat(items).hasSize(52)
        assertThat(items.map { it.fractieCode }).doesNotHaveDuplicates()
        vergelijk(items.first(), Lediging(DATUM_TIJD, "GFT-0", "GFT-afval", 12.5))
        assertThat(server.requestCount).isEqualTo(3)

        val eerste = server.takeRequest()
        assertThat(eerste.requestUrl?.encodedPath).isEqualTo("/v1/ledigingen")
        assertThat(query(eerste)).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "postcode" to "1234AB",
                "huisnummer" to "12",
                "vanaf" to "2026-01-01",
                "totEnMet" to "2026-12-31",
                "pageSize" to "200",
            ),
        )
        // De vervolgpagina's gaan letterlijk naar de next-link, zonder eigen query.
        assertThat(server.takeRequest().path).isEqualTo(volgendePagina("ledigingen", 2))
        assertThat(server.takeRequest().path).isEqualTo(volgendePagina("ledigingen", 3))
    }

    @Test
    fun `bekend-maar-leeg geeft Gevonden met een lege lijst en geen fout`() {
        server.dispatcher = ledigingen(totaal = 0)
        val client = client()

        val uitkomst = TestTenants.metTenant(bosrand) { client.ledigingen(Adresvelden("1234AB", 14), periode) }

        assertThat(uitkomst).isEqualTo(DiftarUitkomst.Gevonden(emptyList<Lediging>()))
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `huisletter-en-toevoeging gaan mee en de postcode is genormaliseerd`() {
        server.dispatcher = ledigingen(totaal = 0)
        val client = client()

        TestTenants.metTenant(bosrand) { client.ledigingen(Adresvelden(" 1234ab ", 18, "A", "bis"), periode) }

        val verzoek = server.takeRequest()
        assertThat(query(verzoek)).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "postcode" to "1234AB",
                "huisnummer" to "18",
                "huisletter" to "A",
                "huisnummertoevoeging" to "bis",
                "vanaf" to "2026-01-01",
                "totEnMet" to "2026-12-31",
                "pageSize" to "200",
            ),
        )
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `een verblijfsobject stuurt alleen de identificatie en geen adresvelden`() {
        server.dispatcher = ledigingen(totaal = 0)
        val client = client()

        TestTenants.metTenant(bosrand) { client.ledigingen(Verblijfsobject("0518010000123456"), periode) }

        assertThat(query(server.takeRequest())).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "verblijfsobjectIdentificatie" to "0518010000123456",
                "vanaf" to "2026-01-01",
                "totEnMet" to "2026-12-31",
                "pageSize" to "200",
            ),
        )
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `alleen-stortingen leest de containervelden met een hoofdletter en het volume`() {
        server.dispatcher = vast(stortingen())
        val client = client()

        val uitkomst = TestTenants.metTenant(bosrand) { client.stortingen(Adresvelden("1234AB", 16), periode) }

        val items = (uitkomst as? DiftarUitkomst.Gevonden<Storting>)?.items ?: fail("verwacht Gevonden, maar kreeg $uitkomst")
        assertThat(items).hasSize(2)
        vergelijk(
            items.first(),
            Storting(
                datumTijd = DATUM_TIJD,
                fractieCode = "GFT",
                fractieOmschrijving = "GFT-afval",
                volumeInLiters = 30,
                containerTitel = "Ondergrondse container GFT Marktstraat",
                containerId = "CC-00123",
            ),
        )
        vergelijk(
            items.last(),
            Storting(
                datumTijd = OffsetDateTime.parse("2026-04-02T09:00:00+02:00"),
                fractieCode = "REST",
                fractieOmschrijving = "Restafval",
                volumeInLiters = 15,
                containerTitel = "Ondergrondse container Restafval Marktstraat",
                containerId = "CC-00456",
            ),
        )
        val verzoek = server.takeRequest()
        assertThat(verzoek.requestUrl?.encodedPath).isEqualTo("/v1/stortingen")
        assertThat(query(verzoek)).containsEntry("huisnummer", "16")
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `een 404 op de eerste pagina betekent AdresOnbekend`() {
        server.dispatcher = vast(fout(404))
        val client = client()

        val uitkomst = TestTenants.metTenant(bosrand) { client.ledigingen(Adresvelden("1234AB", 12), periode) }

        assertThat(uitkomst).isEqualTo(DiftarUitkomst.AdresOnbekend)
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `een 400, 401, 403 of 500 van de bron geeft een KoppelingException en nooit een lege lijst`() {
        val client = client()

        listOf(400, 401, 403, 500).forEach { status ->
            server.dispatcher = vast(fout(status))

            listOf<(DiftarAdres, DiftarPeriode) -> DiftarUitkomst<*>>(
                { adres, periode -> TestTenants.metTenant(bosrand) { client.ledigingen(adres, periode) } },
                { adres, periode -> TestTenants.metTenant(bosrand) { client.stortingen(adres, periode) } },
            ).forEach { aanroep ->
                val fout = assertThrows<KoppelingException>("status $status") { val _ = aanroep(Adresvelden("1234AB", 12), periode) }
                assertThat(fout.status).describedAs("status $status").isEqualTo(status)
            }
        }
        assertThat(server.requestCount).isEqualTo(8)
    }

    @Test
    fun `een 404 of 500 op een vervolgpagina geeft een KoppelingException, geen AdresOnbekend en geen deel van de lijst`() {
        val client = client()

        listOf(404, 500).forEach { status ->
            val eerdereAanroepen = server.requestCount
            server.dispatcher = foutOpPaginaTwee(status)

            val fout =
                assertThrows<KoppelingException>("status $status") {
                    TestTenants.metTenant(bosrand) { client.ledigingen(Adresvelden("1234AB", 12), periode) }
                }

            assertThat(fout.status).describedAs("status $status").isEqualTo(status)
            assertThat(server.requestCount - eerdereAanroepen).describedAs("status $status").isEqualTo(2)
        }
    }

    @Test
    fun `een next-link buiten de basis-URL wordt niet gevolgd`() {
        server.dispatcher =
            vast(json(200, """{"_links":{"self":{"href":"${server.url("/v1/ledigingen")}"},"next":{"href":"${server.url("/elders/ledigingen?page=2")}"}},"totaalAantalLedigingen":2,"ledigingen":[${lediging("0")}]}"""))
        val client = client()

        assertThrows<KoppelingException> {
            TestTenants.metTenant(bosrand) { client.ledigingen(Adresvelden("1234AB", 12), periode) }
        }

        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `een bron die blijft doorverwijzen krijgt na tien pagina's geen elfde aanroep`() {
        server.dispatcher = ledigingen(totaal = Int.MAX_VALUE)
        val client = client()

        val uitkomst = TestTenants.metTenant(bosrand) { client.ledigingen(Adresvelden("1234AB", 12), periode) }

        assertThat(uitkomst).isEqualTo(DiftarUitkomst.Afgekapt)
        assertThat(server.requestCount).isEqualTo(10)
    }

    @Test
    fun `de tekstweergave van de adresvormen bevat geen persoonsgegevens`() {
        assertThat(Adresvelden("1234AB", 18, "A", "bis").toString()).isEqualTo("Adresvelden(***)")
        assertThat(Verblijfsobject("0518010000123456").toString()).isEqualTo("Verblijfsobject(***)")
    }

    private fun client() =
        DiftarClient(
            TestTenants.register(TestTenants.tenant(bosrand, koppelingen = mapOf(AfvalKoppeling.NAAM to TestTenants.koppeling(server.url("/v1").toString(), auth = TenantKoppelingAuth(TenantKoppelingAuthType.GEEN))))),
        )

    /** De query van het verzoek als `naam -> waarde`. */
    private fun query(verzoek: RecordedRequest): Map<String, String> =
        verzoek.requestUrl?.query.orEmpty().split('&').filter { it.isNotEmpty() }.associate {
            it.substringBefore('=') to it.substringAfter('=', "")
        }

    /** Vergelijkt op het ogenblik van `datumTijd` (de zone-offset mag verschillen) en verder op alle velden. */
    private fun vergelijk(
        werkelijk: Lediging,
        verwacht: Lediging,
    ) {
        assertThat(werkelijk.datumTijd.isEqual(verwacht.datumTijd)).describedAs("datumTijd").isTrue()
        assertThat(werkelijk.copy(datumTijd = verwacht.datumTijd)).isEqualTo(verwacht)
    }

    /** Vergelijkt op het ogenblik van `datumTijd` (de zone-offset mag verschillen) en verder op alle velden. */
    private fun vergelijk(
        werkelijk: Storting,
        verwacht: Storting,
    ) {
        assertThat(werkelijk.datumTijd.isEqual(verwacht.datumTijd)).describedAs("datumTijd").isTrue()
        assertThat(werkelijk.copy(datumTijd = verwacht.datumTijd)).isEqualTo(verwacht)
    }

    /** Het pad met query van de `next`-link naar [pagina] van `/v1/[pad]`, zoals de mock die teruggeeft. */
    private fun volgendePagina(
        pad: String,
        pagina: Int,
    ): String = "/v1/$pad?postcode=1234AB&huisnummer=12&vanaf=2026-01-01&totEnMet=2026-12-31&pageSize=200&page=$pagina"

    /** De ledigingen van het adres (postcode 1234AB, huisnummer 12): [PER_PAGINA] per pagina, samen [totaal], zolang er nog een volgende pagina is een `next`-link. */
    private fun ledigingen(totaal: Int) =
        object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val pagina = query(request)["page"]?.toInt() ?: 1
                val van = (pagina - 1) * PER_PAGINA
                check(totaal == 0 || van < totaal) { "pagina $pagina bestaat niet bij $totaal ledigingen" }
                val tot = minOf(van + PER_PAGINA, totaal)
                return pagina(
                    totaalVeld = "totaalAantalLedigingen" to totaal,
                    itemsVeld = "ledigingen" to (van until tot).map { lediging("$it") },
                    pad = "ledigingen",
                    volgendPaginaNummer = if (tot < totaal) pagina + 1 else null,
                )
            }
        }

    private fun stortingen() =
        pagina(
            totaalVeld = "totaalAantalStortingen" to 2,
            itemsVeld =
                "stortingen" to
                    listOf(
                        """{"datumTijd":"$DATUM_TIJD","fractieCode":"GFT","fractieOmschrijving":"GFT-afval","volumeInLiters":30,"VerzamelcontainerTitel":"Ondergrondse container GFT Marktstraat","VerzamelcontainerId":"CC-00123"}""",
                        """{"datumTijd":"2026-04-02T09:00:00+02:00","fractieCode":"REST","fractieOmschrijving":"Restafval","volumeInLiters":15,"VerzamelcontainerTitel":"Ondergrondse container Restafval Marktstraat","VerzamelcontainerId":"CC-00456"}""",
                    ),
            pad = "stortingen",
            volgendPaginaNummer = null,
        )

    /** Een HAL-antwoord van pagina 1; [volgendPaginaNummer] `null` is de laatste pagina: dan ontbreekt `next`. */
    private fun pagina(
        totaalVeld: Pair<String, Int>,
        itemsVeld: Pair<String, List<String>>,
        pad: String,
        volgendPaginaNummer: Int?,
    ): MockResponse {
        val next = volgendPaginaNummer?.let { ""","next":{"href":"${server.url(volgendePagina(pad, it))}"}""" }.orEmpty()
        return json(200, """{"_links":{"self":{"href":"${server.url("/v1/$pad")}"}$next},"${totaalVeld.first}":${totaalVeld.second},"${itemsVeld.first}":[${itemsVeld.second.joinToString(",")}]}""")
    }

    private fun lediging(volgnr: String) = """{"datumTijd":"2026-03-15T08:12:00+01:00","fractieCode":"GFT-$volgnr","fractieOmschrijving":"GFT-afval","gewichtInKg":12.5}"""

    /** Een fout van de bron als `application/problem+json`, voor elke aanroep. */
    private fun fout(status: Int): MockResponse =
        json(
            status,
            """{"type":"about:blank","title":"Fout","status":$status,"detail":"Fout voor huisnummer 12"}""",
            contentType = "application/problem+json",
        )

    /** Pagina 1 heeft een `next`-link; pagina 2 geeft een fout met [status]. */
    private fun foutOpPaginaTwee(status: Int) =
        object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (query(request)["page"] == null) {
                    pagina("totaalAantalLedigingen" to 2, "ledigingen" to listOf(lediging("0")), "ledigingen", volgendPaginaNummer = 2)
                } else {
                    fout(status)
                }
        }

    private fun vast(antwoord: MockResponse) =
        object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = antwoord
        }

    private fun json(
        status: Int,
        body: String,
        contentType: String = "application/json",
    ): MockResponse = MockResponse().setResponseCode(status).addHeader("Content-Type", contentType).setBody(body)

    companion object {
        /** Het aantal items per pagina in de scenario's met veel ledigingen. */
        private const val PER_PAGINA = 20

        /** 15 maart 2026, 08:12 uur, Midden-Europese (winter)tijd. */
        private val DATUM_TIJD: OffsetDateTime = OffsetDateTime.parse("2026-03-15T08:12:00+01:00")
    }
}