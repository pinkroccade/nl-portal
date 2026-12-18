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

import nl.nlportal.core.koppeling.GeenToegangException
import java.util.UUID
import kotlinx.coroutines.test.runTest
import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.documentenapi.client.DocumentenApiClient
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

/**
 * Eén toegangsbeslissing voor lijst, detail en download (#1111): hetzelfde bereik en dezelfde rolquery op alle drie de paden.
 * De tests draaien tegen een nagebootste bron en toetsen wat er naar de bron gaat.
 */
class ZaakToegangTest {
    private val typeA = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val typeB = UUID.fromString("22222222-2222-4222-8222-222222222222")
    private val typeC = UUID.fromString("33333333-3333-4333-8333-333333333333")
    private val zaakId = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000001")
    private val kvk = "12345678"
    private lateinit var bron: MockWebServer

    @BeforeEach
    fun start() {
        bron = MockWebServer().apply { start() }
    }

    @AfterEach
    fun stop() {
        val _ = runCatching { bron.shutdown() }
    }

    private fun bedrijf(): PortalAuthentication = JwtBuilder().vertegenwoordigdeKvk(kvk).buildAuthentication()

    private fun catalogi() = "https://catalogi.example.nl/catalogi/api/v1/zaaktypen"

    private fun service(
        bereik: Bereik,
        kvk: Boolean = false,
    ): ZaakBron {
        val tenant: TenantDefinition =
            TestTenants.tenant(
                BOSRAND,
                koppelingen =
                    mapOf(
                        "zakenapi" to TestTenants.zgwKoppeling(bron.url("/").toString().trimEnd('/'), "bosrand", "zaken-secret", oin = BOSRAND),
                        "catalogiapi" to TestTenants.zgwKoppeling("https://catalogi.example.nl", "bosrand", "catalogi-secret", oin = BOSRAND),
                    ),
                modules = mapOf(ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron(nnpKvkQueryIdentificatoren = kvk)),
            )
        val register = TestTenants.register(tenant)
        val client = ZakenApiClient(register, TestTenants.directory(tenant), CatalogiApiClient(register), ZakenTestConfiguratie.HOOFDBRON)
        return ZgwZaakBron(client, mock<DocumentenApiService>(), mock<DocumentenApiClient>(), mock<ObjectenApiService>(), StandaardZaakToegang(client, Machtigingsbereik { bereik }), CatalogusCache())
    }

    private fun pagina() =
        MockResponse()
            .setHeader("Content-Type", "application/json")
            .setBody("""{"count":0,"next":null,"previous":null,"results":[]}""")

    private val rollen = mutableListOf<String>()

    /** Antwoordt op rollen, zaak en zaakinformatieobject, en onthoudt de query van elke rollenaanvraag. */
    private fun dispatcher(zaaktype: UUID) {
        bron.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val pad = request.requestUrl!!.encodedPath
                    return when {
                        pad.endsWith("/rollen") -> {
                            rollen += request.requestUrl!!.query.orEmpty()
                            MockResponse()
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"count":1,"next":null,"previous":null,"results":[{"uuid":"$zaakId","zaak":"x"}]}""")
                        }

                        pad.contains("/zaakinformatieobjecten/") -> {
                            MockResponse()
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"uuid":"$zaakId","informatieobject":"https://d.example.nl/io/$zaakId","zaak":"https://z.example.nl/zaken/$zaakId"}""")
                        }

                        else -> {
                            MockResponse()
                                .setHeader("Content-Type", "application/json")
                                .setBody(
                                    """{"uuid":"$zaakId","url":"https://z.example.nl/zaken/$zaakId","identificatie":"Z1","omschrijving":"o",""" +
                                        """"zaaktype":"${catalogi()}/$zaaktype","startdatum":"2026-01-01","einddatum":null,"status":null}""",
                                )
                        }
                    }
                }
            }
    }

    @Test
    fun `het bereik en de gevraagde zaaktypen worden doorsneden, niet overschreven`() =
        runTest {
            bron.enqueue(pagina())
            val service = service(Bereik.Beperkt(zaaktypen = setOf(typeA, typeB)))

            TestTenants.alsTenant(BOSRAND) { service.zaken(bedrijf(), ZaakVraag(zaakTypeUUIDs = listOf(typeB, typeC))) }

            val body = bron.takeRequest().body.readUtf8()
            assertThat(body).contains("$typeB").doesNotContain("$typeA").doesNotContain("$typeC")
        }

    @Test
    fun `een lege doorsnede geeft geen zaken en bevraagt de bron niet`() =
        runTest {
            val service = service(Bereik.Beperkt(zaaktypen = setOf(typeA)))

            val pagina = TestTenants.alsTenant(BOSRAND) { service.zaken(bedrijf(), ZaakVraag(zaakTypeUUIDs = listOf(typeB))) }

            assertThat(pagina.content).isEmpty()
            assertThat(bron.requestCount).isZero()
        }

    @Test
    fun `gevraagde zaaktypen zonder bereikbeperking blijven het filter`() =
        runTest {
            bron.enqueue(pagina())
            val service = service(Bereik.Onbeperkt)

            TestTenants.alsTenant(BOSRAND) { service.zaken(bedrijf(), ZaakVraag(zaakTypeUUIDs = listOf(typeB))) }

            assertThat(bron.takeRequest().body.readUtf8()).contains("$typeB")
        }

    @Test
    fun `een lege lijst gevraagde zaaktypen geeft geen zaken`() =
        runTest {
            val service = service(Bereik.Onbeperkt)

            val pagina = TestTenants.alsTenant(BOSRAND) { service.zaken(bedrijf(), ZaakVraag(zaakTypeUUIDs = emptyList())) }

            assertThat(pagina.content).isEmpty()
            assertThat(bron.requestCount).isZero()
        }

    @Test
    fun `detail en download stellen dezelfde rolquery`() =
        runTest {
            dispatcher(typeA)
            val service = service(Bereik.Onbeperkt)

            TestTenants.alsTenant(BOSRAND) {
                service.zaak(zaakId, bedrijf())
                service.documentInhoud(zaakId.toString(), bedrijf())
            }

            assertThat(rollen).hasSize(2)
            assertThat(rollen[1]).isEqualTo(rollen[0])
            assertThat(rollen[0]).contains("omschrijvingGeneriek=initiator")
        }

    @Test
    fun `detail en download weigeren hetzelfde zaaktype buiten het bereik`() =
        runTest {
            dispatcher(typeB)
            val service = service(Bereik.Beperkt(zaaktypen = setOf(typeA)))

            TestTenants.alsTenant(BOSRAND) {
                assertThrows<GeenToegangException> { service.zaak(zaakId, bedrijf()) }
                assertThrows<GeenToegangException> { service.documentInhoud(zaakId.toString(), bedrijf()) }
            }
        }

    @Test
    fun `de KvK-vlag aan geeft in detail en download dezelfde rolquery op kvkNummer`() =
        runTest {
            dispatcher(typeA)
            val service = service(Bereik.Onbeperkt, kvk = true)

            TestTenants.alsTenant(BOSRAND) {
                service.zaak(zaakId, bedrijf())
                service.documentInhoud(zaakId.toString(), bedrijf())
            }

            assertThat(rollen).hasSize(2)
            assertThat(rollen[1]).isEqualTo(rollen[0])
            assertThat(rollen[0]).contains("betrokkeneIdentificatie__nietNatuurlijkPersoon__kvkNummer=$kvk").doesNotContain("annIdentificatie")
        }

    @Test
    fun `de KvK-vlag uit geeft in detail en download dezelfde rolquery op annIdentificatie`() =
        runTest {
            dispatcher(typeA)
            val service = service(Bereik.Onbeperkt)

            TestTenants.alsTenant(BOSRAND) {
                service.zaak(zaakId, bedrijf())
                service.documentInhoud(zaakId.toString(), bedrijf())
            }

            assertThat(rollen[1]).isEqualTo(rollen[0])
            assertThat(rollen[0]).contains("betrokkeneIdentificatie__nietNatuurlijkPersoon__annIdentificatie=$kvk")
        }
}