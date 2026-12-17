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
package nl.nlportal.zaken.graphql

import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.core.tenancy.TenantKoppelingAuth
import nl.nlportal.core.tenancy.TenantKoppelingAuthType
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.documentenapi.configuratie.DocumentApiConfiguratie
import nl.nlportal.documentenapi.configuratie.DocumentenApiConfiguratie
import nl.nlportal.machtigingsbereik.MachtigingsbereikTenantConfiguratie
import nl.nlportal.portal.authentication.test.WithBurgerUser
import nl.nlportal.zaken.ZAKEN_TEST_MACHTIGINGSBEREIK
import nl.nlportal.zaken.ZakenFlagFile
import nl.nlportal.zaken.ZakenFlagInitializer
import nl.nlportal.zaken.ZakenTestTenantConfiguratie
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.graphql.test.tester.HttpGraphQlTester
import org.springframework.test.context.ContextConfiguration

/**
 * De foutcode van `getZaak` per weigering (ZB-F4): een onbekende bronsleutel, een inwoner zonder rol bij de hoofdbron, een zaak die de
 * leesbron niet aan de inwoner geeft of waarvan het zaaktype is uitgesloten, geven dezelfde `extensions.code` en dezelfde melding, nooit
 * `ONBEKENDE_FOUT`. Een bron die faalt is een andere uitkomst (`KOPPELING_FOUT`): dat is een storing en geen weigering. Op MockWebServer.
 */
@SpringBootTest
@ContextConfiguration(initializers = [ZakenFlagInitializer::class])
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient(timeout = "36000")
internal class ZaakBronnenFoutcodesIT(
    @Autowired private val httpGraphQlTester: HttpGraphQlTester,
    @Autowired private val moduleGate: ModuleGate,
) {
    @TestConfiguration
    class Tenants : ZakenTestTenantConfiguratie({ basis(hoofd) }, { tenant() })

    private data class Fout(
        val code: Any?,
        val melding: String?,
    )

    @BeforeEach
    fun zetVlaggenAan() = ZakenFlagFile.vlaggen.herstel(moduleGate)

    @AfterEach
    fun herstel() {
        ZakenFlagFile.vlaggen.herstel(moduleGate)
        listOf(hoofd, lees).forEach { it.dispatcher = antwoord { leeg() } }
    }

    @Test
    @WithBurgerUser("123")
    fun `onbekende sleutel, geen rol bij de hoofdbron, onbekende zaak en uitgesloten zaaktype bij de leesbron geven dezelfde code en melding`() {
        hoofd.dispatcher = antwoord { leeg() }
        lees.dispatcher = antwoord { leeg() }
        val onbekendeSleutel = getZaak(bron = "bestaat-niet")
        val geenRolHoofdbron = getZaak(bron = null)
        val onbekendeZaakLeesbron = getZaak(bron = "lees")
        lees.dispatcher = antwoord { pagina(zaak(UITGESLOTEN_TYPE)) }
        val uitgeslotenLeesbron = getZaak(bron = "lees")

        val weigeringen = listOf(onbekendeSleutel, geenRolHoofdbron, onbekendeZaakLeesbron, uitgeslotenLeesbron)
        assertThat(weigeringen).hasSize(4).containsOnly(Fout("GEEN_TOEGANG", "Geen toegang"))
    }

    @Test
    @WithBurgerUser("123")
    fun `een leesbron die faalt is KOPPELING_FOUT en geen weigering en geen ONBEKENDE_FOUT`() {
        lees.dispatcher = antwoord { MockResponse().setResponseCode(500) }

        val fout = getZaak(bron = "lees")

        assertThat(fout.code).isEqualTo("KOPPELING_FOUT")
    }

    private fun getZaak(bron: String?): Fout {
        var fout: Fout? = null
        val argument = bron?.let { """, bron: "$it"""" }.orEmpty()
        httpGraphQlTester
            .document("""query { getZaak(id: "$ZAAK_ID"$argument) { uuid } }""")
            .execute()
            .errors()
            .satisfy { fouten ->
                assertThat(fouten).hasSize(1)
                fout = Fout(fouten.single().extensions["code"], fouten.single().message)
            }
        return checkNotNull(fout)
    }

    companion object {
        private val hoofd = MockWebServer().also { it.start() }
        private val lees = MockWebServer().also { it.start() }
        private val catalogi =
            MockWebServer().also {
                it.start()
                it.dispatcher = antwoord { MockResponse().setHeader("Content-Type", "application/json").setBody("""{"identificatie":"x","omschrijving":"o","isEindstatus":false}""") }
            }
        private const val ZAAK_ID = "5d479908-fbb7-49c2-98c9-9afecf8de79a"
        private const val UITGESLOTEN_TYPE = "c2d3e114-bbe4-478d-80de-e8a8c8f8a948"

        @JvmStatic
        @AfterAll
        fun sluit() = listOf(hoofd, lees, catalogi).forEach { val _ = runCatching { it.shutdown() } }

        private fun antwoord(maakAntwoord: () -> MockResponse) =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = maakAntwoord()
            }

        private fun basis(server: MockWebServer) = server.url("/").toString().trimEnd('/')

        private fun leeg() = pagina()

        private fun zaak(zaaktype: String) =
            """{"uuid":"$ZAAK_ID","url":"${basis(lees)}/zaken/api/v1/zaken/$ZAAK_ID","identificatie":"Z1","omschrijving":"o",""" +
                """"zaaktype":"${basis(catalogi)}/catalogi/api/v1/zaaktypen/$zaaktype","startdatum":"2026-01-01","einddatum":null,"status":null}"""

        private fun pagina(vararg zaken: String) =
            MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("""{"count":${zaken.size},"next":null,"previous":null,"results":[${zaken.joinToString(",")}]}""")

        private fun tenant() =
            TestTenants.tenant(
                koppelingen =
                    mapOf(
                        "zakenapi" to TestTenants.zgwKoppeling(basis(hoofd), "valtimo_client", "zaken-secret"),
                        "catalogiapi" to TestTenants.zgwKoppeling(basis(catalogi), "valtimo_client", "catalogi-secret"),
                        "zakenapi-lees" to TestTenants.zgwKoppeling(basis(lees), "valtimo_client", "zaken-secret"),
                        "catalogiapi-lees" to TestTenants.zgwKoppeling(basis(catalogi), "valtimo_client", "catalogi-secret"),
                        "besluitenapi" to TestTenants.zgwKoppeling(basis(catalogi), "valtimo_client", "besluiten-secret"),
                        "objectenapi" to TestTenants.koppeling(basis(catalogi)),
                        "documenten-api" to
                            TestTenants.koppeling(
                                basis(catalogi),
                                auth = TenantKoppelingAuth(TenantKoppelingAuthType.ZGW_JWT, clientId = "test-client", secret = TestTenants.geheim("documenten-secret")),
                            ),
                    ),
                modules =
                    mapOf(
                        ZakenTenantConfiguratie.NAAM to
                            ZakenTestConfiguratie.metBronnen(
                                ZakenTestConfiguratie.bron(label = "Zaken"),
                                ZakenTestConfiguratie.bron(sleutel = "lees", zaken = "zakenapi-lees", catalogi = "catalogiapi-lees", label = "Vergunningsysteem", uitgeslotenZaaktypen = listOf(UITGESLOTEN_TYPE)),
                                hoofdbron = ZakenTestConfiguratie.HOOFDBRON,
                            ),
                        MachtigingsbereikTenantConfiguratie.NAAM to ZAKEN_TEST_MACHTIGINGSBEREIK,
                        "documenten-api" to
                            DocumentenApiConfiguratie(
                                standaardDocumentApi = "documenten-api",
                                documentApis = mapOf("documenten-api" to DocumentApiConfiguratie(rsin = "051845623", documentTypeUrl = "http://localhost/catalogi/api/v1/informatieobjecttypen/1")),
                            ),
                    ),
            )
    }
}