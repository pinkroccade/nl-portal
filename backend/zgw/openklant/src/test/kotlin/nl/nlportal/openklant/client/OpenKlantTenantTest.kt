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
package nl.nlportal.openklant.client

import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.core.testing.TestTenants.WIJDE_VELD
import nl.nlportal.core.testing.TestTenants.alsTenant
import nl.nlportal.openklant.openKlantService
import nl.nlportal.openklant.openKlantTestTenant
import nl.nlportal.openklant.runAlsTenant
import nl.nlportal.openklant.graphql.domain.OnderwerpObjectIndentificatorType
import nl.nlportal.openklant.tenant.OpenKlantConfiguratie
import nl.nlportal.openklant.OPENKLANT_TEST_TOKEN
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import nl.nlportal.core.koppeling.KoppelingException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Seam 1 van epic #499 voor OpenKlant: het BSN van een inwoner gaat alleen naar de koppeling van de tenant uit de context, met de
 * credentials van die koppeling, en de instellingen (`modules.openklant`) volgen dezelfde tenant.
 */
class OpenKlantTenantTest {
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

    private fun url(server: MockWebServer) = server.url("/klantinteracties/api/v1").toString()

    private fun service(
        bosrand: OpenKlantConfiguratie = OpenKlantConfiguratie(),
        wijdeVeld: OpenKlantConfiguratie = OpenKlantConfiguratie(),
    ) = openKlantService(
        openKlantTestTenant(url(bosrandBron), bosrand, BOSRAND),
        openKlantTestTenant(url(wijdeVeldBron), wijdeVeld, WIJDE_VELD),
    )

    private val bsn = "999990755"
    private val burger = JwtBuilder().vertegenwoordigdeBsn(bsn).buildAuthentication()
    private val leegResultaat = MockResponse().setHeader("Content-Type", "application/json").setBody("""{"count":0,"next":null,"previous":null,"results":[]}""")

    @Test
    fun `het BSN gaat alleen naar de koppeling van de eigen tenant, met de credentials van die koppeling`() =
        runAlsTenant {
            val service = service()
            bosrandBron.enqueue(leegResultaat)
            wijdeVeldBron.enqueue(leegResultaat)

            alsTenant(BOSRAND) { service.findPartijByAuthentication(burger) }

            assertThat(wijdeVeldBron.requestCount).isZero()
            val verzoek = bosrandBron.takeRequest()
            assertThat(verzoek.requestUrl!!.encodedPath).isEqualTo("/klantinteracties/api/v1/partijen")
            assertThat(verzoek.requestUrl!!.query).contains(bsn)
            assertThat(verzoek.getHeader("Authorization")).isEqualTo(OPENKLANT_TEST_TOKEN)
            assertThat(verzoek.getHeader("Accept-Crs")).isEqualTo("EPSG:4326")

            alsTenant(WIJDE_VELD) { service.findPartijByAuthentication(burger) }

            assertThat(bosrandBron.requestCount).isEqualTo(1)
            assertThat(wijdeVeldBron.takeRequest().requestUrl!!.query).contains(bsn)
        }

    @Test
    fun `de instellingen van de tenant bepalen de referentie van de digitale adressen`() =
        runAlsTenant {
            val service = service(bosrand = OpenKlantConfiguratie(digitaleAdressenReferentie = "portaal-bosrand"))
            bosrandBron.enqueue(leegResultaat)
            wijdeVeldBron.enqueue(leegResultaat)

            alsTenant(BOSRAND) { service.findDigitaleAdressen(burger) }
            alsTenant(WIJDE_VELD) { service.findDigitaleAdressen(burger) }

            assertThat(bosrandBron.takeRequest().requestUrl!!.queryParameter("referentie")).isEqualTo("portaal-bosrand")
            assertThat(wijdeVeldBron.takeRequest().requestUrl!!.queryParameter("referentie")).isNull()
        }

    @Test
    fun `het codeRegister van een zaak komt uit de instellingen van de tenant`() =
        runAlsTenant {
            val config = OpenKlantConfiguratie(klantContactCodeRegister = OpenKlantConfiguratie.KlantContactCodeRegister(zaak = "open-zaak", product = "open-product"))
            val service = service(bosrand = config)
            bosrandBron.enqueue(leegResultaat)

            alsTenant(BOSRAND) {
                service.findKlantContacten(burger, OnderwerpObjectIndentificatorType.ZAAK, UUID.randomUUID())
            }

            assertThat(bosrandBron.takeRequest().requestUrl!!.queryParameter("onderwerpobject__onderwerpobjectidentificatorCodeRegister")).isEqualTo("open-zaak")
        }

    @Test
    fun `een bron die faalt geeft een fout en lekt geen antwoord van een andere tenant`() =
        runAlsTenant {
            val service = service()
            bosrandBron.enqueue(MockResponse().setResponseCode(500))

            assertThrows<KoppelingException> { alsTenant(BOSRAND) { service.findPartijByAuthentication(burger) } }
            assertThat(wijdeVeldBron.requestCount).isZero()
        }
}