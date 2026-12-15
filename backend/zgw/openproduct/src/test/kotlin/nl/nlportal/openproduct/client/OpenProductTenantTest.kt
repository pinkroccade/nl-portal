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
package nl.nlportal.openproduct.client

import kotlinx.coroutines.test.runTest
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.core.testing.TestTenants.WIJDE_VELD
import nl.nlportal.core.testing.TestTenants.alsTenant
import nl.nlportal.core.testing.TestTenants.register
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.openproduct.OPENPRODUCT_TEST_TOKEN
import nl.nlportal.openproduct.client.domain.OpenProductDmnRequest
import nl.nlportal.openproduct.client.domain.OpenProductDmnRequestMapping
import nl.nlportal.openproduct.openProductGeheimen
import nl.nlportal.openproduct.openProductTestTenant
import nl.nlportal.openproduct.service.OpenProductService
import nl.nlportal.zakenapi.service.ZakenApiService
import nl.nlportal.zgw.taak.service.TaakService
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import java.util.UUID

/**
 * Seam 1 van epic #499 voor OpenProduct: het BSN van een inwoner gaat alleen naar de koppeling van de tenant uit de context, met de
 * credentials van die koppeling; de DMN-engine heeft een eigen, optionele koppeling.
 */
class OpenProductTenantTest {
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

    private fun url(server: MockWebServer) = server.url("/").toString()

    private fun tenants(): Array<TenantDefinition> = arrayOf(openProductTestTenant(url(bosrandBron), oin = BOSRAND), openProductTestTenant(url(wijdeVeldBron), oin = WIJDE_VELD))

    private fun service(bereik: Bereik = Bereik.Onbeperkt): OpenProductService {
        val tenants = tenants()
        val register = register(*tenants, geheimen = openProductGeheimen(*tenants))
        return OpenProductService(
            openProductClient = OpenProductClient(register),
            openProductTypeClient = OpenProductTypeClient(register),
            zakenApiService = mock<ZakenApiService>(),
            machtigingsbereik = Machtigingsbereik { bereik },
            documentenApiService = mock<DocumentenApiService>(),
            taakService = mock<TaakService>(),
        )
    }

    private val bsn = "999990755"
    private val burger = JwtBuilder().vertegenwoordigdeBsn(bsn).buildAuthentication()
    private val leegResultaat = MockResponse().setHeader("Content-Type", "application/json").setBody("""{"count":0,"next":null,"previous":null,"results":[]}""")

    @Test
    fun `het BSN gaat alleen naar de koppeling van de eigen tenant, met de credentials van die koppeling`() =
        runTest {
            val service = service()
            bosrandBron.enqueue(leegResultaat)
            wijdeVeldBron.enqueue(leegResultaat)

            alsTenant(BOSRAND) { service.getProducten(burger, 1, 10) }

            assertThat(wijdeVeldBron.requestCount).isZero()
            val verzoek = bosrandBron.takeRequest()
            assertThat(verzoek.requestUrl!!.encodedPath).isEqualTo("/producten")
            assertThat(verzoek.requestUrl!!.queryParameter("eigenaren__bsn")).isEqualTo(bsn)
            assertThat(verzoek.getHeader("Authorization")).isEqualTo(OPENPRODUCT_TEST_TOKEN)
            assertThat(verzoek.getHeader("Accept-Crs")).isEqualTo("EPSG:4326")

            alsTenant(WIJDE_VELD) { service.getProducten(burger, 1, 10) }

            assertThat(bosrandBron.requestCount).isEqualTo(1)
            assertThat(wijdeVeldBron.takeRequest().requestUrl!!.queryParameter("eigenaren__bsn")).isEqualTo(bsn)
        }

    @Test
    fun `met een leeg bereik komt er niets terug en gaat er geen verzoek naar de bron`() =
        runTest {
            val service = service(Bereik.GEEN)

            alsTenant(BOSRAND) {
                assertThat(service.getProducten(burger, 1, 10).results).isEmpty()
                assertThat(service.getThemas(burger, 1, 10).results).isEmpty()
            }

            assertThat(bosrandBron.requestCount).isZero()
        }

    @Test
    fun `een thema buiten het bereik geeft GeenToegangException`() =
        runTest {
            val service = service(Bereik.GEEN)
            val nu = "2026-01-01T00:00:00Z"
            val themaBody =
                """{"uuid":"${UUID.randomUUID()}","naam":"t","aanmaak_datum":"$nu","update_datum":"$nu",""" +
                    """"producttypen":[{"uuid":"${UUID.randomUUID()}","code":"c","uniforme_product_naam":"u","aanmaak_datum":"$nu","update_datum":"$nu"}]}"""
            bosrandBron.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(themaBody))

            assertThrows<GeenToegangException> { alsTenant(BOSRAND) { service.getThema(burger, UUID.randomUUID()) } }
        }

    @Test
    fun `zonder tenant in de context gaat er geen verzoek naar een bron`() =
        runTest {
            val service = service()

            assertThrows<RuntimeException> { service.getProducten(burger, 1, 10) }

            assertThat(bosrandBron.requestCount).isZero()
            assertThat(wijdeVeldBron.requestCount).isZero()
        }

    @Test
    fun `een 404 van de bron geeft bij een product op id null, een 500 een KoppelingException`() =
        runTest {
            val service = service()
            bosrandBron.enqueue(MockResponse().setResponseCode(404))
            bosrandBron.enqueue(MockResponse().setResponseCode(500))

            assertThat(alsTenant(BOSRAND) { service.getProduct(burger, UUID.randomUUID()) }).isNull()
            assertThrows<KoppelingException> { alsTenant(BOSRAND) { service.getProduct(burger, UUID.randomUUID()) } }
        }

    @Test
    fun `de DMN-beslissing gaat via de koppeling openproduct-dmn en een URL buiten die koppeling wordt geweigerd`() =
        runTest {
            val dmnBron = MockWebServer().apply { start() }
            try {
                val tenant =
                    openProductTestTenant(url(bosrandBron)).let {
                        val dmn = it.koppelingen.getValue("openproduct").copy(url = url(dmnBron).trimEnd('/'))
                        it.copy(koppelingen = it.koppelingen + (OpenProductDmnClient.MODULE to dmn))
                    }
                val client = OpenProductDmnClient(register(tenant, geheimen = openProductGeheimen(tenant)))
                dmnBron.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("""[{"uitkomst":{"value":"ja","type":"String"}}]"""))
                val verzoek = OpenProductDmnRequest(key = "beslissing", mapping = OpenProductDmnRequestMapping(variables = emptyMap()))

                val uitkomst = alsTenant(BOSRAND) { client.getDecision(url(dmnBron) + "engine-rest/decision/beslissing", verzoek) }

                assertThat(uitkomst).hasSize(1)
                assertThat(dmnBron.takeRequest().requestUrl!!.encodedPath).isEqualTo("/engine-rest/decision/beslissing/evaluate")

                assertThrows<KoppelingException> { alsTenant(BOSRAND) { client.getDecision("http://ander.example/decision", verzoek) } }
                assertThat(dmnBron.requestCount).isEqualTo(1)
            } finally {
                dmnBron.shutdown()
            }
        }

    @Test
    fun `zonder de koppeling openproduct-dmn faalt een beslissing duidelijk zonder verzoek`() =
        runTest {
            val tenant = openProductTestTenant(url(bosrandBron))
            val client = OpenProductDmnClient(register(tenant, geheimen = openProductGeheimen(tenant)))
            val verzoek = OpenProductDmnRequest(key = "beslissing", mapping = OpenProductDmnRequestMapping(variables = emptyMap()))

            assertThrows<RuntimeException> { alsTenant(BOSRAND) { client.getDecision(url(bosrandBron), verzoek) } }

            assertThat(bosrandBron.requestCount).isZero()
        }
}