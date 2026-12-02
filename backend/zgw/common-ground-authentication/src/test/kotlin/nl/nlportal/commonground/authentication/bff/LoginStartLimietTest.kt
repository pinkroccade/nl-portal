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
package nl.nlportal.commonground.authentication.bff

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import java.time.Duration

/** De limiet op login-starts per tenant en IP (#551), over HTTP, met een lage limiet. */
@SpringBootTest(
    classes = [BffTestApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "nl-portal.authentication.bff.login-start-limiet.maximum=3",
        "nl-portal.authentication.bff.login-start-limiet.venster=1m",
    ],
)
@AutoConfigureWebTestClient
class LoginStartLimietTest : BffTestBasis() {
    private val bosrand = BffTestOmgeving.bosrand
    private val wijdeveld = BffTestOmgeving.wijdeveld

    private companion object {
        var verschuiving: Duration = Duration.ZERO
    }

    @BeforeEach
    fun nieuweTeller() {
        // Een nieuw venster: de basisklasse zet de klok terug op nu, dus elke test schuift verder dan de vorige (de tellers van eerdere tests verlopen dan eerst).
        verschuiving += Duration.ofMinutes(10)
        BffTestOmgeving.klok.advance(verschuiving)
    }

    private fun start(tenant: TestTenant) = get(Browser(tenant), "${BffNamen.INLOGPAD}${tenant.oin}?inlogmiddel=digid")

    @Test
    fun `een start boven de limiet krijgt 429 met een securityevent en maakt geen pre-auth-sessie`() {
        repeat(3) { assertThat(start(bosrand).status.value()).describedAs("start ${it + 1}").isEqualTo(302) }

        val browser = Browser(bosrand)
        val geweigerd = get(browser, "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid")

        assertThat(geweigerd.status.value()).isEqualTo(429)
        assertThat(browser.jar.keys).doesNotContain(BffNamen.FLOW_COOKIE)
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).containsExactly(GebeurtenisType.LOGIN_START_GEWEIGERD to Reden.LIMIET)
        assertThat(beveiligingsregels.single()).contains("reden=limiet", "oin=${bosrand.oin}")
    }

    @Test
    fun `de teller is per tenant, een andere tenant heeft zijn eigen limiet`() {
        repeat(4) { start(bosrand) }

        assertThat(start(bosrand).status.value()).isEqualTo(429)
        assertThat(start(wijdeveld).status.value()).isEqualTo(302)
    }

    @Test
    fun `na het venster mag de client weer starten`() {
        repeat(4) { start(bosrand) }
        assertThat(start(bosrand).status.value()).isEqualTo(429)

        BffTestOmgeving.klok.advance(Duration.ofMinutes(1).plusSeconds(1))

        assertThat(start(bosrand).status.value()).isEqualTo(302)
    }

    @Test
    fun `een geslaagde login wordt niet geraakt door de limiet`() {
        slaagt(log(bosrand))
    }
}