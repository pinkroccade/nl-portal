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
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.graphql.test.tester.GraphQlTester
import org.springframework.graphql.test.tester.HttpGraphQlTester
import org.springframework.test.context.ContextConfiguration
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * `getZaken` over twee bronnen via GraphQL, met een leesbron die faalt, te traag is of `ordering` negeert: de hoofdbron blijft zichtbaar
 * en de leesbron staat in `ontbrekendeBronnen` met een gesloten reden (epic #1086, ZB-F1). Draait op MockWebServer zoals de andere ITs
 * van deze module; het bewijst het gedrag van onze code, niet dat RX hetzelfde doet.
 */
@SpringBootTest
@ContextConfiguration(initializers = [ZakenFlagInitializer::class])
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient(timeout = "36000")
internal class ZaakBronnenFalendIT(
    @Autowired private val httpGraphQlTester: HttpGraphQlTester,
    @Autowired private val moduleGate: ModuleGate,
) {
    @TestConfiguration
    class Tenants : ZakenTestTenantConfiguratie({ basis(hoofd) }, { tenant() })

    @BeforeEach
    fun zetVlaggenAan() = ZakenFlagFile.vlaggen.herstel(moduleGate)

    @AfterEach
    fun herstel() {
        ZakenFlagFile.vlaggen.herstel(moduleGate)
        listOf(hoofd, lees).forEach { it.dispatcher = antwoord { pagina() } }
    }

    @Test
    @WithBurgerUser("123")
    fun `een falende leesbron laat de hoofdbron zien en meldt de leesbron als niet bereikbaar`() {
        hoofd.dispatcher = antwoord { pagina(zaak(1, "2026-03-01")) }
        lees.dispatcher = antwoord { MockResponse().setResponseCode(500) }

        zaken()
            .path("getZaken.content[*].identificatie")
            .entityList(String::class.java)
            .containsExactly("Z1")
            .path("getZaken.ontbrekendeBronnen[*].reden")
            .entityList(String::class.java)
            .containsExactly("NIET_BEREIKBAAR")
            .path("getZaken.ontbrekendeBronnen[0].bronlabel")
            .entity(String::class.java)
            .isEqualTo("Vergunningsysteem")
    }

    @Test
    @WithBurgerUser("123")
    fun `een trage leesbron wordt na de deadline overgeslagen en de lijst wacht niet`() {
        hoofd.dispatcher = antwoord { pagina(zaak(1, "2026-03-01")) }
        lees.dispatcher = antwoord { pagina(zaak(2, "2026-03-02")).setHeadersDelay(5, TimeUnit.SECONDS) }

        val begin = System.nanoTime()
        zaken()
            .path("getZaken.content[*].identificatie")
            .entityList(String::class.java)
            .containsExactly("Z1")
            .path("getZaken.ontbrekendeBronnen[*].reden")
            .entityList(String::class.java)
            .containsExactly("TE_TRAAG")
        check(Duration.ofNanos(System.nanoTime() - begin) < Duration.ofSeconds(4)) { "de lijst wachtte op de trage bron" }
    }

    @Test
    @WithBurgerUser("123")
    fun `een leesbron die ordering negeert en meer zaken heeft wordt gemeld in plaats van stil afgekapt`() {
        hoofd.dispatcher = antwoord { pagina(zaak(1, "2026-03-01")) }
        lees.dispatcher = antwoord { pagina(zaak(2, "2026-01-01"), zaak(3, "2026-02-01"), totaal = 10, next = "${lees.url("/")}zaken/api/v1/zaken/_zoek?page=2") }

        zaken(pageSize = 2)
            .path("getZaken.content[*].identificatie")
            .entityList(String::class.java)
            .containsExactly("Z1")
            .path("getZaken.ontbrekendeBronnen[*].reden")
            .entityList(String::class.java)
            .containsExactly("TE_GROOT")
    }

    @Test
    @WithBurgerUser("123")
    fun `twee gezonde bronnen geven een samengevoegde lijst zonder ontbrekende bronnen`() {
        hoofd.dispatcher = antwoord { pagina(zaak(1, "2026-03-01")) }
        lees.dispatcher = antwoord { pagina(zaak(2, "2026-04-01")) }

        zaken()
            .path("getZaken.content[*].identificatie")
            .entityList(String::class.java)
            .containsExactly("Z2", "Z1")
            .path("getZaken.ontbrekendeBronnen")
            .entityList(Any::class.java)
            .hasSize(0)
    }

    private fun zaken(pageSize: Int = 20): GraphQlTester.Traversable =
        httpGraphQlTester
            .document("query { getZaken(page: 1, pageSize: $pageSize) { content { identificatie } ontbrekendeBronnen { bronlabel correlatieId reden } } }")
            .execute()
            .errors()
            .verify()

    companion object {
        private val hoofd = MockWebServer().also { it.start() }
        private val lees = MockWebServer().also { it.start() }
        private val catalogi =
            MockWebServer().also {
                it.start()
                it.dispatcher = antwoord { MockResponse().setHeader("Content-Type", "application/json").setBody("""{"identificatie":"x","omschrijving":"o","isEindstatus":false}""") }
            }
        private const val TYPE = "496f51fd-ccdb-406e-805a-e7602ae78a2b"

        @JvmStatic
        @AfterAll
        fun sluit() = listOf(hoofd, lees, catalogi).forEach { val _ = runCatching { it.shutdown() } }

        private fun antwoord(maakAntwoord: () -> MockResponse) =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = maakAntwoord()
            }

        private fun basis(server: MockWebServer) = server.url("/").toString().trimEnd('/')

        private fun zaak(
            nummer: Int,
            startdatum: String,
        ): String {
            val uuid = java.util.UUID(0L, nummer.toLong())
            val server = if (nummer == 1) hoofd else lees
            return """{"uuid":"$uuid","url":"${basis(server)}/zaken/api/v1/zaken/$uuid","identificatie":"Z$nummer","omschrijving":"o",""" +
                """"zaaktype":"${basis(catalogi)}/catalogi/api/v1/zaaktypen/$TYPE","startdatum":"$startdatum","einddatum":null,"status":null}"""
        }

        private fun pagina(
            vararg zaken: String,
            totaal: Int = zaken.size,
            next: String? = null,
        ) = MockResponse()
            .setHeader("Content-Type", "application/json")
            .setBody("""{"count":$totaal,"next":${next?.let { "\"$it\"" } ?: "null"},"previous":null,"results":[${zaken.joinToString(",")}]}""")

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
                                ZakenTestConfiguratie.bron(sleutel = "lees", zaken = "zakenapi-lees", catalogi = "catalogiapi-lees", label = "Vergunningsysteem", deadline = Duration.ofSeconds(1)),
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