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
package nl.nlportal.zakenapi.service

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import java.util.UUID

/**
 * De seam over twee bronnen (een hoofdbron en een leesbron): wat bij welke bron aankomt, wat een bron niet kan vervalsen en wat een
 * onbekende sleutel doet. De tests toetsen wat er naar elke bron gaat (ZB-M1, ZB-M3, ZB-M4, ZB-Z2, ZB-Z3, ZB-Z6, ZB-D4).
 */
class ZaakBronnenTest {
    private val typeA = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val typeB = UUID.fromString("22222222-2222-4222-8222-222222222222")
    private val zaakId = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000001")
    private lateinit var hoofd: MockWebServer
    private lateinit var lees: MockWebServer
    private lateinit var catalogi: MockWebServer

    @BeforeEach
    fun start() {
        hoofd = MockWebServer().apply { start() }
        lees = MockWebServer().apply { start() }
        catalogi = MockWebServer().apply { start() }
    }

    @AfterEach
    fun stop() {
        listOf(hoofd, lees, catalogi).forEach { val _ = runCatching { it.shutdown() } }
    }

    private fun bedrijf(): PortalAuthentication = JwtBuilder().vertegenwoordigdeKvk("12345678").buildAuthentication()

    private fun basis(server: MockWebServer) = server.url("/").toString().trimEnd('/')

    private fun zaakJson(
        zaaktype: UUID,
        bronorganisatie: String? = null,
    ) = """{"uuid":"$zaakId","url":"${basis(lees)}/zaken/api/v1/zaken/$zaakId","identificatie":"Z1","omschrijving":"o",""" +
        """"zaaktype":"${basis(catalogi)}/catalogi/api/v1/zaaktypen/$zaaktype","startdatum":"2026-01-01","einddatum":null,"status":null,""" +
        """"bron":"hoofd"${bronorganisatie?.let { ""","bronorganisatie":"$it"""" }.orEmpty()}}"""

    private fun pagina(vararg zaken: String) =
        MockResponse()
            .setHeader("Content-Type", "application/json")
            .setBody("""{"count":${zaken.size},"next":null,"previous":null,"results":[${zaken.joinToString(",")}]}""")

    private fun bronnen(
        bereik: Bereik,
        leesBronorganisatie: String? = null,
        hoofdUitgesloten: List<String> = emptyList(),
    ): ZaakBronnen {
        val configuratie =
            ZakenTestConfiguratie.metBronnen(
                ZakenTestConfiguratie.bron(uitgeslotenZaaktypen = hoofdUitgesloten),
                ZakenTestConfiguratie.bron(sleutel = "lees", zaken = "zakenapi-lees", catalogi = "catalogiapi-lees", bronorganisatie = leesBronorganisatie),
                hoofdbron = ZakenTestConfiguratie.HOOFDBRON,
            )
        val tenant =
            TestTenants.tenant(
                BOSRAND,
                koppelingen =
                    mapOf(
                        "zakenapi" to TestTenants.zgwKoppeling(basis(hoofd), "bosrand", "zaken-secret", oin = BOSRAND),
                        "catalogiapi" to TestTenants.zgwKoppeling(basis(catalogi), "bosrand", "catalogi-secret", oin = BOSRAND),
                        "zakenapi-lees" to TestTenants.zgwKoppeling(basis(lees), "bosrand", "zaken-secret", oin = BOSRAND),
                        "catalogiapi-lees" to TestTenants.zgwKoppeling(basis(catalogi), "bosrand", "catalogi-secret", oin = BOSRAND),
                    ),
                modules = mapOf(ZakenTenantConfiguratie.NAAM to configuratie),
            )
        val register = TestTenants.register(tenant)
        return ZaakBronnen(
            TestTenants.directory(tenant),
            register,
            CatalogiApiClient(register),
            mock<DocumentenApiService>(),
            mock<DocumentenApiClient>(),
            mock<ObjectenApiService>(),
            Machtigingsbereik { bereik },
            CatalogusCache(),
        )
    }

    @Test
    fun `een onbekende sleutel weigert zonder enige aanroep`() =
        runTest {
            val bronnen = bronnen(Bereik.Onbeperkt)

            TestTenants.alsTenant(BOSRAND) {
                assertThrows<GeenToegangException> { bronnen.bron(BronSleutel("bestaat-niet")) }
                assertThrows<GeenToegangException> { bronnen.referentie(BronSleutel("bestaat-niet"), zaakId) }
            }

            assertThat(hoofd.requestCount + lees.requestCount + catalogi.requestCount).isZero()
        }

    @Test
    fun `een sleutel van een andere tenant geldt niet`() =
        runTest {
            val andere = TestTenants.tenant(TestTenants.WIJDE_VELD, modules = mapOf(ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron()))
            val directory = TestTenants.directory(andere)
            val register = TestTenants.register(andere)
            val vanAndere = ZaakBronnen(directory, register, CatalogiApiClient(register), mock(), mock(), mock(), Machtigingsbereik { Bereik.Onbeperkt }, CatalogusCache())

            TestTenants.alsTenant(TestTenants.WIJDE_VELD) {
                assertThrows<GeenToegangException> { vanAndere.bron(BronSleutel("lees")) }
            }
        }

    @Test
    fun `een verwijzing zonder bron is de hoofdbron`() =
        runTest {
            val bronnen = bronnen(Bereik.Onbeperkt)

            TestTenants.alsTenant(BOSRAND) {
                assertThat(bronnen.referentie(null, zaakId).bron).isEqualTo(BronSleutel(ZakenTestConfiguratie.HOOFDBRON))
                assertThat(bronnen.hoofdbron().sleutel).isEqualTo(BronSleutel(ZakenTestConfiguratie.HOOFDBRON))
                assertThat(bronnen.alle().map { it.sleutel }).containsExactly(BronSleutel(ZakenTestConfiguratie.HOOFDBRON), BronSleutel("lees"))
            }
        }

    @Test
    fun `een leesbron krijgt alleen de zaaktypen van zaaktypenPerBron en de hoofdbron krijgt niets`() =
        runTest {
            lees.enqueue(pagina())
            val bronnen = bronnen(Bereik.Beperkt(zaaktypen = setOf(typeA), zaaktypenPerBron = mapOf("lees" to setOf(typeB))))

            TestTenants.alsTenant(BOSRAND) { bronnen.bron(BronSleutel("lees")).zaken(bedrijf()) }

            val body = lees.takeRequest().body.readUtf8()
            assertThat(body).contains("$typeB").doesNotContain("$typeA")
            assertThat(hoofd.requestCount).isZero()
        }

    @Test
    fun `een leesbron zonder zaaktypen in het bereik geeft een lege pagina zonder aanroep`() =
        runTest {
            val bronnen = bronnen(Bereik.Beperkt(zaaktypen = setOf(typeA)))

            val pagina = TestTenants.alsTenant(BOSRAND) { bronnen.bron(BronSleutel("lees")).zaken(bedrijf()) }

            assertThat(pagina.content).isEmpty()
            assertThat(lees.requestCount).isZero()
        }

    @Test
    fun `een zaak van een ander zaaktype dan het bereik valt weg ook als de bron hem toch stuurt`() =
        runTest {
            lees.enqueue(pagina(zaakJson(typeB), zaakJson(typeA)))
            val bronnen = bronnen(Bereik.Beperkt(zaaktypen = emptySet(), zaaktypenPerBron = mapOf("lees" to setOf(typeB))))

            val pagina = TestTenants.alsTenant(BOSRAND) { bronnen.bron(BronSleutel("lees")).zaken(bedrijf()) }

            assertThat(pagina.content.map { it.zaaktype }).allMatch { it.endsWith("$typeB") }
            assertThat(pagina.content).hasSize(1)
        }

    @Test
    fun `de bron van een zaak komt van de seam en kan niet door het antwoord van de bron worden vervalst`() =
        runTest {
            lees.enqueue(pagina(zaakJson(typeB)))
            val bronnen = bronnen(Bereik.Onbeperkt)

            val pagina = TestTenants.alsTenant(BOSRAND) { bronnen.bron(BronSleutel("lees")).zaken(bedrijf()) }

            assertThat(pagina.content).singleElement().satisfies({ assertThat(it.bron).isEqualTo(BronSleutel("lees")) })
        }

    @Test
    fun `een uitgesloten zaaktype geldt alleen voor de bron die het uitsluit (ZB-M5)`() =
        runTest {
            hoofd.enqueue(pagina(zaakJson(typeB)))
            lees.enqueue(pagina(zaakJson(typeB)))
            val bronnen = bronnen(Bereik.Onbeperkt, hoofdUitgesloten = listOf("$typeB"))

            TestTenants.alsTenant(BOSRAND) {
                assertThat(bronnen.hoofdbron().zaken(bedrijf()).content).isEmpty()
                assertThat(bronnen.bron(BronSleutel("lees")).zaken(bedrijf()).content).hasSize(1)
            }
        }

    @Test
    fun `een zaak van een andere bronorganisatie of zonder valt weg`() =
        runTest {
            lees.enqueue(pagina(zaakJson(typeB, "123456782"), zaakJson(typeB, "999999999"), zaakJson(typeB)))
            val bronnen = bronnen(Bereik.Onbeperkt, leesBronorganisatie = "123456782")

            val pagina = TestTenants.alsTenant(BOSRAND) { bronnen.bron(BronSleutel("lees")).zaken(bedrijf()) }

            assertThat(pagina.content).hasSize(1)
            assertThat(pagina.content.single().bronorganisatie).isEqualTo("123456782")
        }

    @Test
    fun `een URL uit een antwoord naar een andere host wordt niet gevolgd`() =
        runTest {
            val bronnen = bronnen(Bereik.Onbeperkt)

            val fout =
                TestTenants.alsTenant(BOSRAND) {
                    assertThrows<KoppelingException> { bronnen.bron(BronSleutel("lees")).status("http://aanvaller.example/zaken/api/v1/statussen/$zaakId") }
                }

            assertThat(fout.soort).isEqualTo(KoppelingFoutsoort.HOST_BINDING)
            assertThat(hoofd.requestCount + lees.requestCount + catalogi.requestCount).isZero()
        }

    @Test
    fun `een falende leesbron laat de hoofdbron ongemoeid`() =
        runTest {
            lees.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(500)
                }
            hoofd.enqueue(pagina())
            val bronnen = bronnen(Bereik.Onbeperkt)

            TestTenants.alsTenant(BOSRAND) {
                assertThrows<KoppelingException> { bronnen.bron(BronSleutel("lees")).zaken(bedrijf()) }
                assertThat(bronnen.hoofdbron().zaken(bedrijf()).content).isEmpty()
            }
        }

    private fun catalogusAntwoorden(): Map<String, Int> {
        val aantallen = java.util.concurrent.ConcurrentHashMap<String, Int>()
        catalogi.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val pad = request.requestUrl!!.encodedPath
                    aantallen.merge(request.path.orEmpty(), 1, Int::plus)
                    val body =
                        if (pad.endsWith("/statustypen")) {
                            """{"count":1,"next":null,"previous":null,"results":[{"omschrijving":"s","volgnummer":1}]}"""
                        } else {
                            """{"identificatie":"x","omschrijving":"o","isEindstatus":false}"""
                        }
                    return MockResponse().setHeader("Content-Type", "application/json").setBody(body)
                }
            }
        return aantallen
    }

    @Test
    fun `twintig zaken van twee zaaktypen kosten per bron een vast aantal catalogusaanvragen`() =
        runTest {
            val aantallen = catalogusAntwoorden()
            val bronnen = bronnen(Bereik.Onbeperkt)
            val zaaktypen = listOf(typeA, typeB).map { "${basis(catalogi)}/catalogi/api/v1/zaaktypen/$it" }
            val statustypen = listOf(typeA, typeB).map { "${basis(catalogi)}/catalogi/api/v1/statustypen/$it" }

            TestTenants.alsTenant(BOSRAND) {
                coroutineScope {
                    (0 until 20)
                        .map { n ->
                            async {
                                val bron = bronnen.hoofdbron()
                                bron.zaaktype(zaaktypen[n % 2])
                                bron.statustypen(zaaktypen[n % 2])
                                bron.statustype(statustypen[n % 2])
                            }
                        }.awaitAll()
                }
            }

            // Twee zaaktypen: twee zaaktypen, twee statustypelijsten en twee statustypen, onafhankelijk van twintig zaken (ZB-D3).
            assertThat(catalogi.requestCount).isEqualTo(6)
            assertThat(aantallen.values).allMatch { it == 1 }
        }

    @Test
    fun `dezelfde zaaktype-url in twee bronnen wordt per bron opgehaald`() =
        runTest {
            catalogusAntwoorden()
            val bronnen = bronnen(Bereik.Onbeperkt)
            val url = "${basis(catalogi)}/catalogi/api/v1/zaaktypen/$typeA"

            TestTenants.alsTenant(BOSRAND) {
                bronnen.hoofdbron().zaaktype(url)
                bronnen.bron(BronSleutel("lees")).zaaktype(url)
                bronnen.hoofdbron().zaaktype(url)
                bronnen.bron(BronSleutel("lees")).zaaktype(url)
            }

            assertThat(catalogi.requestCount).isEqualTo(2)
        }

    @Test
    fun `een falende catalogus wordt niet onthouden`() =
        runTest {
            val bronnen = bronnen(Bereik.Onbeperkt)
            val url = "${basis(catalogi)}/catalogi/api/v1/zaaktypen/$typeA"
            catalogi.enqueue(MockResponse().setResponseCode(500))
            catalogi.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""{"identificatie":"x","omschrijving":"herstel"}"""))

            val zaaktype =
                TestTenants.alsTenant(BOSRAND) {
                    assertThrows<KoppelingException> { bronnen.hoofdbron().zaaktype(url) }
                    bronnen.hoofdbron().zaaktype(url)
                }

            assertThat(zaaktype.omschrijving).isEqualTo("herstel")
            assertThat(catalogi.requestCount).isEqualTo(2)
        }

    private fun zoekAntwoord(vararg zaken: String) = pagina(*zaken)

    @Test
    fun `het detail van een leesbron zoekt met de identificatie in de body en nooit in een URL, en raakt de hoofdbron niet`() =
        runTest {
            lees.enqueue(zoekAntwoord(zaakJson(typeB)))
            val bronnen = bronnen(Bereik.Onbeperkt)

            val zaak = TestTenants.alsTenant(BOSRAND) { bronnen.bron(BronSleutel("lees")).zaak(zaakId, bedrijf()) }

            assertThat(zaak.bron).isEqualTo(BronSleutel("lees"))
            val aanvraag = lees.takeRequest()
            assertThat(aanvraag.method).isEqualTo("POST")
            assertThat(aanvraag.path).endsWith("/zaken/_zoek")
            assertThat(aanvraag.body.readUtf8()).contains("12345678").contains(zaakId.toString())
            assertThat(aanvraag.path).doesNotContain("12345678")
            assertThat(lees.requestCount).isEqualTo(1)
            assertThat(hoofd.requestCount + catalogi.requestCount).isZero()
        }

    @Test
    fun `een uuid van bron A met de sleutel van bron B bevraagt alleen bron B en weigert`() =
        runTest {
            lees.enqueue(zoekAntwoord())
            val bronnen = bronnen(Bereik.Onbeperkt)

            TestTenants.alsTenant(BOSRAND) { assertThrows<GeenToegangException> { bronnen.bron(BronSleutel("lees")).zaak(zaakId, bedrijf()) } }

            assertThat(lees.requestCount).isEqualTo(1)
            assertThat(hoofd.requestCount).isZero()
        }

    @Test
    fun `een leesbron die een andere zaak teruggeeft dan gevraagd geeft geen toegang`() =
        runTest {
            val andere = UUID.fromString("a1b2c3d4-0000-4000-8000-0000000000ff")
            lees.enqueue(zoekAntwoord(zaakJson(typeB).replace(zaakId.toString(), andere.toString())))
            val bronnen = bronnen(Bereik.Onbeperkt)

            TestTenants.alsTenant(BOSRAND) { assertThrows<GeenToegangException> { bronnen.bron(BronSleutel("lees")).zaak(zaakId, bedrijf()) } }
        }

    @Test
    fun `onbekende sleutel, onbekende zaak, zaaktype buiten het bereik en andere bronorganisatie geven dezelfde weigering (ZB-F4)`() =
        runTest {
            val weigeringen = mutableListOf<GeenToegangException>()
            // onbekende sleutel
            val bronnen = bronnen(Bereik.Onbeperkt, leesBronorganisatie = "123456782")
            TestTenants.alsTenant(BOSRAND) { weigeringen += assertThrows<GeenToegangException> { bronnen.bron(BronSleutel("bestaat-niet")).zaak(zaakId, bedrijf()) } }
            // onbekende zaak (of geen passende rol): de bron geeft niets terug
            lees.enqueue(zoekAntwoord())
            TestTenants.alsTenant(BOSRAND) { weigeringen += assertThrows<GeenToegangException> { bronnen.bron(BronSleutel("lees")).zaak(zaakId, bedrijf()) } }
            // andere bronorganisatie
            lees.enqueue(zoekAntwoord(zaakJson(typeB, "999999999")))
            TestTenants.alsTenant(BOSRAND) { weigeringen += assertThrows<GeenToegangException> { bronnen.bron(BronSleutel("lees")).zaak(zaakId, bedrijf()) } }
            // zaaktype buiten het bereik van de leesbron
            lees.enqueue(zoekAntwoord(zaakJson(typeB, "123456782")))
            val beperkt = bronnen(Bereik.Beperkt(zaaktypen = setOf(typeA)), leesBronorganisatie = "123456782")
            TestTenants.alsTenant(BOSRAND) { weigeringen += assertThrows<GeenToegangException> { beperkt.bron(BronSleutel("lees")).zaak(zaakId, bedrijf()) } }

            assertThat(weigeringen).hasSize(4)
            assertThat(weigeringen.map { it.message }.toSet()).hasSize(1)
        }
}