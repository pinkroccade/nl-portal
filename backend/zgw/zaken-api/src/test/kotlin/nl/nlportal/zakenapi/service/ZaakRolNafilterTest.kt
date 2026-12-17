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

import kotlinx.coroutines.test.runTest
import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.test.JwtBuilder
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
 * Het rol-nafilter van een leesbron (ZB-Z4, ZB-Z5): ook als de bron het rolfilter negeert en alles teruggeeft, toont de lijst en het detail
 * alleen zaken waarvan de ingelogde identiteit een rol `initiator` heeft; een falende rolcheck toont nooit en geeft geen stille lege lijst.
 */
class ZaakRolNafilterTest {
    private val typeB = UUID.fromString("22222222-2222-4222-8222-222222222222")
    private val eigenZaak = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000001")
    private val vreemdeZaak = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000002")
    private lateinit var hoofd: MockWebServer
    private lateinit var lees: MockWebServer
    private lateinit var catalogi: MockWebServer
    private val urls = mutableListOf<String>()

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

    private fun zaakJson(uuid: UUID) =
        """{"uuid":"$uuid","url":"${basis(lees)}/zaken/api/v1/zaken/$uuid","identificatie":"Z-$uuid","omschrijving":"o",""" +
            """"zaaktype":"${basis(catalogi)}/catalogi/api/v1/zaaktypen/$typeB","startdatum":"2026-01-01","einddatum":null,"status":null,"bron":"hoofd"}"""

    private fun rolJson(
        omschrijving: String,
        kvk: String,
    ) = """{"uuid":"${UUID.randomUUID()}","zaak":"x","omschrijvingGeneriek":"$omschrijving","betrokkeneIdentificatie":{"annIdentificatie":"$kvk"}}"""

    private fun pagina(vararg items: String) =
        MockResponse()
            .setHeader("Content-Type", "application/json")
            .setBody("""{"count":${items.size},"next":null,"previous":null,"results":[${items.joinToString(",")}]}""")

    /** Een bron die het rolfilter negeert: `_zoek` geeft beide zaken, `/rollen` antwoordt per zaak uit [rollen] (of met [rollenStatus] als fout). */
    private fun leesbron(
        rollen: Map<UUID, List<String>>,
        rollenStatus: Int = 200,
    ) {
        lees.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    urls += request.requestUrl.toString()
                    val pad = request.requestUrl!!.encodedPath
                    return when {
                        pad.endsWith("/zaken/_zoek") -> {
                            pagina(zaakJson(eigenZaak), zaakJson(vreemdeZaak))
                        }

                        pad.endsWith("/rollen") && rollenStatus != 200 -> {
                            MockResponse().setResponseCode(rollenStatus)
                        }

                        pad.endsWith("/rollen") -> {
                            val zaak = UUID.fromString(request.requestUrl!!.queryParameter("zaak")!!.substringAfterLast('/'))
                            pagina(*rollen[zaak].orEmpty().toTypedArray())
                        }

                        else -> {
                            MockResponse().setResponseCode(404)
                        }
                    }
                }
            }
    }

    private fun bronnen(
        rolNafilter: Boolean = true,
    ): ZaakBronnen {
        val configuratie =
            ZakenTestConfiguratie.metBronnen(
                ZakenTestConfiguratie.bron(),
                ZakenTestConfiguratie.bron(sleutel = "lees", zaken = "zakenapi-lees", catalogi = "catalogiapi-lees", rolNafilter = rolNafilter),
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
            Machtigingsbereik { Bereik.Onbeperkt },
        )
    }

    private val eigenRol = listOf(rolJson("initiator", "12345678"))
    private val vreemdeRol = listOf(rolJson("initiator", "87654321"))

    @Test
    fun `een bron die het rolfilter negeert, dan toont de lijst alleen de zaak met een eigen initiatorrol`() =
        runTest {
            leesbron(mapOf(eigenZaak to eigenRol, vreemdeZaak to vreemdeRol))
            val bronnen = bronnen()

            val pagina = TestTenants.alsTenant(BOSRAND) { bronnen.bron("lees").zaken(bedrijf(), ZaakVraag()) }

            assertThat(pagina.content.map { it.uuid }).containsExactly(eigenZaak)
            assertThat(pagina.totalElements).isEqualTo(1)
        }

    @Test
    fun `een zaak met alleen een andere rol-omschrijving of zonder rollen komt niet in de lijst`() =
        runTest {
            leesbron(mapOf(eigenZaak to listOf(rolJson("belanghebbende", "12345678")), vreemdeZaak to emptyList()))
            val bronnen = bronnen()

            val pagina = TestTenants.alsTenant(BOSRAND) { bronnen.bron("lees").zaken(bedrijf(), ZaakVraag()) }

            assertThat(pagina.content).isEmpty()
        }

    @Test
    fun `een falende rolcheck toont niets en geeft een KoppelingException, geen stille lege lijst`() =
        runTest {
            leesbron(emptyMap(), rollenStatus = 500)
            val bronnen = bronnen()

            TestTenants.alsTenant(BOSRAND) { assertThrows<KoppelingException> { bronnen.bron("lees").zaken(bedrijf(), ZaakVraag()) } }
        }

    @Test
    fun `het detail weigert een zaak zonder eigen rol en toont er een mét`() =
        runTest {
            leesbron(mapOf(eigenZaak to eigenRol, vreemdeZaak to vreemdeRol))
            val bronnen = bronnen()

            TestTenants.alsTenant(BOSRAND) {
                assertThat(bronnen.bron("lees").zaak(eigenZaak, bedrijf()).uuid).isEqualTo(eigenZaak)
                assertThrows<GeenToegangException> { bronnen.bron("lees").zaak(vreemdeZaak, bedrijf()) }
            }
        }

    @Test
    fun `een falende rolcheck bij het detail geeft geen zaak`() =
        runTest {
            leesbron(emptyMap(), rollenStatus = 500)
            val bronnen = bronnen()

            TestTenants.alsTenant(BOSRAND) { assertThrows<KoppelingException> { bronnen.bron("lees").zaak(eigenZaak, bedrijf()) } }
        }

    @Test
    fun `geen KvK-nummer in een URL naar de leesbron (ZB-Z5)`() =
        runTest {
            leesbron(mapOf(eigenZaak to eigenRol, vreemdeZaak to vreemdeRol))
            val bronnen = bronnen()

            TestTenants.alsTenant(BOSRAND) {
                bronnen.bron("lees").zaken(bedrijf(), ZaakVraag())
                bronnen.bron("lees").zaak(eigenZaak, bedrijf())
            }

            assertThat(urls).anyMatch { it.contains("/rollen") }
            assertThat(urls).noneMatch { it.contains("12345678") }
        }

    @Test
    fun `met rolNafilter uit gaat er geen rolaanvraag naar de leesbron`() =
        runTest {
            leesbron(mapOf(eigenZaak to eigenRol, vreemdeZaak to vreemdeRol))
            val bronnen = bronnen(rolNafilter = false)

            val pagina = TestTenants.alsTenant(BOSRAND) { bronnen.bron("lees").zaken(bedrijf(), ZaakVraag()) }

            assertThat(pagina.content).hasSize(2)
            assertThat(urls).noneMatch { it.contains("/rollen") }
        }

    @Test
    fun `het rol-nafilter raakt de hoofdbron niet`() =
        runTest {
            hoofd.enqueue(pagina(zaakJson(eigenZaak)))
            val bronnen = bronnen()

            val pagina = TestTenants.alsTenant(BOSRAND) { bronnen.bron(null).zaken(bedrijf(), ZaakVraag()) }

            assertThat(pagina.content).hasSize(1)
            assertThat(hoofd.requestCount).isEqualTo(1)
        }
}