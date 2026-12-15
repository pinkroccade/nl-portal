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
package nl.nlportal.besluiten.client

import kotlinx.coroutines.test.runTest
import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.core.testing.TestTenants.WIJDE_VELD
import nl.nlportal.core.util.ModuleNotConfiguredException
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Base64
import java.util.UUID

/**
 * Seam 1 van epic #499 voor de Besluiten API: elke aanroep gaat alleen naar de koppeling van de tenant uit de context, met de
 * credentials van die koppeling. Een besluit hoort bij een zaak van een inwoner; een aanroep naar de bron van een andere tenant
 * mag dus nooit voorkomen.
 */
class BesluitenApiTenantTest {
    private lateinit var bosrandBron: MockWebServer
    private lateinit var wijdeVeldBron: MockWebServer

    @BeforeEach
    fun start() {
        bosrandBron = MockWebServer().apply { start() }
        wijdeVeldBron = MockWebServer().apply { start() }
    }

    @AfterEach
    fun stop() {
        listOf(bosrandBron, wijdeVeldBron).forEach { val _ = runCatching { it.shutdown() } }
    }

    private fun url(server: MockWebServer) = server.url("/").toString().trimEnd('/')

    private fun client() =
        BesluitenApiClient(
            TestTenants.register(
                TestTenants.tenant(BOSRAND, koppelingen = mapOf("besluitenapi" to TestTenants.zgwKoppeling(url(bosrandBron), "bosrand", "besluiten-secret"))),
                TestTenants.tenant(WIJDE_VELD, koppelingen = mapOf("besluitenapi" to TestTenants.zgwKoppeling(url(wijdeVeldBron), "wijdeveld", "besluiten-secret", oin = WIJDE_VELD))),
            ),
        )

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun clientClaim(authorization: String?): String? {
        val payload = authorization!!.removePrefix("Bearer ").split(".")[1]
        return Regex(""""client_id":"([^"]+)"""").find(String(Base64.getUrlDecoder().decode(payload)))?.groupValues?.get(1)
    }

    private val leegResultaat = """{"count":0,"next":null,"previous":null,"results":[]}"""

    @Test
    fun `besluiten bij een zaak worden alleen bij de koppeling van de eigen tenant opgehaald, met de credentials van die koppeling`() =
        runTest {
            val client = client()
            val zaak = "https://zaken.example.nl/zaken/api/v1/zaken/${UUID.randomUUID()}"
            bosrandBron.enqueue(json(leegResultaat))
            wijdeVeldBron.enqueue(json(leegResultaat))

            TestTenants.alsTenant(BOSRAND) { client.getBesluiten(null, null, null, zaak) }

            assertThat(wijdeVeldBron.requestCount).isZero()
            val verzoek = bosrandBron.takeRequest()
            assertThat(verzoek.requestUrl!!.encodedPath).isEqualTo("/besluiten/api/v1/besluiten")
            assertThat(verzoek.requestUrl!!.queryParameter("zaak")).isEqualTo(zaak)
            assertThat(verzoek.getHeader("Accept-Crs")).isEqualTo("EPSG:4326")
            assertThat(clientClaim(verzoek.getHeader("Authorization"))).isEqualTo("bosrand")

            TestTenants.alsTenant(WIJDE_VELD) { client.getBesluiten(null, null, null, zaak) }

            assertThat(bosrandBron.requestCount).isEqualTo(1)
            assertThat(clientClaim(wijdeVeldBron.takeRequest().getHeader("Authorization"))).isEqualTo("wijdeveld")
        }

    @Test
    fun `besluiten bij een zaak lezen alle pagina's, ook als de bron er meer dan een geeft`() =
        runTest {
            val client = client()
            val zaak = "https://zaken.example.nl/zaken/api/v1/zaken/${UUID.randomUUID()}"
            bosrandBron.enqueue(json("""{"count":2,"next":"${bosrandBron.url("/besluiten/api/v1/besluiten?page=2")}","results":[{"url":"b1","identificatie":"i","verantwoordelijkeOrganisatie":"o","besluittype":"t","datum":"2024-01-01","toelichting":null,"bestuursorgaan":null,"ingangsdatum":"2024-01-01","vervaldatum":null,"vervalreden":"r","vervalredenWeergave":"r","publicatiedatum":null,"verzenddatum":null,"uiterlijkeReactiedatum":null}]}"""))
            bosrandBron.enqueue(json("""{"count":2,"next":null,"results":[{"url":"b2","identificatie":"i","verantwoordelijkeOrganisatie":"o","besluittype":"t","datum":"2024-01-01","toelichting":null,"bestuursorgaan":null,"ingangsdatum":"2024-01-01","vervaldatum":null,"vervalreden":"r","vervalredenWeergave":"r","publicatiedatum":null,"verzenddatum":null,"uiterlijkeReactiedatum":null}]}"""))

            val besluiten = TestTenants.alsTenant(BOSRAND) { client.getBesluiten(null, null, null, zaak) }

            assertThat(besluiten.map { it.url }).containsExactly("b1", "b2")
        }

    /** Een bron die blijft doorverwijzen: elke pagina heeft een `next`, dus de lijst loopt tot de paginagrens van de client. */
    private fun eindelozeBron(pad: String) {
        bosrandBron.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val nummer = (request.requestUrl!!.queryParameter("page") ?: "1").toInt()
                    return json("""{"count":1000,"next":"${bosrandBron.url("$pad?page=${nummer + 1}")}","results":[]}""")
                }
            }
    }

    @Test
    fun `besluiten bij een bron met meer pagina's dan de grens geven een fout in plaats van een stil afgekapte lijst`() =
        runTest {
            eindelozeBron("/besluiten/api/v1/besluiten")

            val fout = TestTenants.alsTenant(BOSRAND) { assertThrows<KoppelingException> { client().getBesluiten(null, null, null, "https://zaken.example.nl/zaken/api/v1/zaken/1") } }

            assertThat(fout.soort).isEqualTo(KoppelingFoutsoort.PAGINA_LIMIET)
            assertThat(bosrandBron.requestCount).isEqualTo(KoppelingClient.MAX_PAGINAS)
        }

    @Test
    fun `besluiten uit een enkele pagina blijven ongewijzigd`() =
        runTest {
            bosrandBron.enqueue(json(leegResultaat))

            val besluiten = TestTenants.alsTenant(BOSRAND) { client().getBesluiten(null, null, null, null) }

            assertThat(besluiten).isEmpty()
            assertThat(bosrandBron.requestCount).isEqualTo(1)
        }

    @Test
    fun `een 404 op de eerste pagina van besluiten blijft een KoppelingException`() =
        runTest {
            bosrandBron.enqueue(MockResponse().setResponseCode(404))

            assertThrows<KoppelingException> { TestTenants.alsTenant(BOSRAND) { client().getBesluiten(null, null, null, null) } }
        }

    @Test
    fun `audittrail en besluitdocumenten gaan alleen naar de eigen tenant`() =
        runTest {
            val client = client()
            val besluit = UUID.randomUUID()
            val besluitUrl = "https://besluiten.example.nl/besluiten/api/v1/besluiten/$besluit"
            wijdeVeldBron.enqueue(json("[]"))
            wijdeVeldBron.enqueue(json("""[{"url":"u","informatieobject":"i","besluit":"$besluitUrl"}]"""))

            TestTenants.alsTenant(WIJDE_VELD) {
                assertThat(client.getBesluitAuditTrails(besluit)).isEmpty()
                assertThat(client.getBesluitDocumenten(besluitUrl, null).single().informatieobject).isEqualTo("i")
            }

            assertThat(bosrandBron.requestCount).isZero()
            assertThat(wijdeVeldBron.takeRequest().path).isEqualTo("/besluiten/api/v1/besluiten/$besluit/audittrail")
            val documenten = wijdeVeldBron.takeRequest().requestUrl!!
            assertThat(documenten.encodedPath).isEqualTo("/besluiten/api/v1/besluitinformatieobjecten")
            assertThat(documenten.queryParameter("besluit")).isEqualTo(besluitUrl)
        }

    @Test
    fun `een tenant zonder koppeling roept niets aan en faalt gesloten`() =
        runTest {
            val register = TestTenants.register(TestTenants.tenant(WIJDE_VELD), TestTenants.tenant(BOSRAND, koppelingen = mapOf("besluitenapi" to TestTenants.zgwKoppeling(url(bosrandBron), "bosrand", "besluiten-secret"))))
            val client = BesluitenApiClient(register)

            TestTenants.alsTenant(WIJDE_VELD) {
                assertThrows<ModuleNotConfiguredException> { client.getBesluiten(null, null, null, null) }
                assertThrows<ModuleNotConfiguredException> { client.getBesluitAuditTrails(UUID.randomUUID()) }
            }

            assertThat(bosrandBron.requestCount).isZero()
        }

    @Test
    fun `een 404 van de bron komt als KoppelingException zonder de URL van de bron te noemen`() =
        runTest {
            bosrandBron.enqueue(MockResponse().setResponseCode(404))

            val fout = TestTenants.alsTenant(BOSRAND) { assertThrows<KoppelingException> { client().getBesluitAuditTrails(UUID.randomUUID()) } }

            assertThat(fout.correlatieId).isNotBlank()
        }
}