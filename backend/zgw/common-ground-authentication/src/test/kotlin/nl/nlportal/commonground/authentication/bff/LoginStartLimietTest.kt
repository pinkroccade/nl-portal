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

/**
 * De limiet op login-starts per tenant en herkomst-IP (#551), over HTTP, met een lage limiet. De testverbinding komt van localhost en dat is hier
 * de vertrouwde proxy (de ingress): het client-IP komt uit `X-Forwarded-For`, zoals achter een echte ingress.
 */
@SpringBootTest(
    classes = [BffTestApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "nl-portal.authentication.bff.login-start-limiet.maximum=3",
        "nl-portal.authentication.bff.login-start-limiet.maximum-per-tenant=7",
        "nl-portal.authentication.bff.login-start-limiet.venster=1m",
        "nl-portal.tenancy.trusted-proxies=127.0.0.1/32,::1/128",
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

    private fun start(
        tenant: TestTenant,
        clientIp: String = "198.51.100.1",
    ) = get(Browser(tenant), "${BffNamen.INLOGPAD}${tenant.oin}?inlogmiddel=digid", mapOf("X-Forwarded-For" to clientIp))

    @Test
    fun `een start boven de limiet krijgt 429 met een securityevent en maakt geen pre-auth-sessie`() {
        repeat(3) { assertThat(start(bosrand).status.value()).describedAs("start ${it + 1}").isEqualTo(302) }

        val browser = Browser(bosrand)
        val geweigerd = get(browser, "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid", mapOf("X-Forwarded-For" to "198.51.100.1"))

        assertThat(geweigerd.status.value()).isEqualTo(429)
        assertThat(browser.jar.keys).doesNotContain(BffNamen.FLOW_COOKIE)
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).containsExactly(GebeurtenisType.LOGIN_START_GEWEIGERD to Reden.LIMIET)
        assertThat(beveiligingsregels.single()).contains("reden=limiet", "oin=${bosrand.oin}")
    }

    @Test
    fun `achter een vertrouwde proxy heeft elk client-IP een eigen teller, ze delen niet die van de proxy`() {
        repeat(4) { start(bosrand, "198.51.100.1") }

        assertThat(start(bosrand, "198.51.100.1").status.value()).describedAs("het eerste IP is over de limiet").isEqualTo(429)
        assertThat(start(bosrand, "198.51.100.2").status.value()).describedAs("een tweede burger wordt niet geblokkeerd").isEqualTo(302)
    }

    @Test
    fun `een vervalste X-Forwarded-For links in de keten telt niet mee`() {
        // De ingress voegt het echte client-IP rechts toe; wat links staat is van de client zelf.
        repeat(4) { n -> start(bosrand, "10.9.9.$n, 198.51.100.1") }

        assertThat(start(bosrand, "10.9.9.99, 198.51.100.1").status.value()).isEqualTo(429)
        assertThat(start(bosrand, "10.9.9.99, 198.51.100.2").status.value()).isEqualTo(302)
    }

    @Test
    fun `IPv6-adressen in dezelfde 64-prefix delen een teller`() {
        repeat(4) { n -> start(bosrand, "2001:db8:1:2::$n") }

        assertThat(start(bosrand, "2001:db8:1:2:ffff::1").status.value()).isEqualTo(429)
        assertThat(start(bosrand, "2001:db8:1:3::1").status.value()).isEqualTo(302)
    }

    @Test
    fun `het vangnet per tenant begrenst een verspreide aanval en meldt het met een eigen reden`() {
        // Zeven starts van verschillende IP's blijven elk onder de limiet per IP (3), maar tellen samen mee voor de tenant (7).
        (1..7).forEach { assertThat(start(bosrand, "198.51.100.$it").status.value()).describedAs("start $it").isEqualTo(302) }

        assertThat(start(bosrand, "198.51.100.100").status.value()).isEqualTo(429)
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.reden }).containsExactly(Reden.LIMIET_TENANT)
        assertThat(start(wijdeveld, "198.51.100.100").status.value()).describedAs("een andere tenant heeft zijn eigen vangnet").isEqualTo(302)
    }

    @Test
    fun `een start boven de limiet per IP telt niet mee voor het vangnet van de tenant`() {
        repeat(20) { start(bosrand, "198.51.100.1") }

        assertThat(start(bosrand, "198.51.100.2").status.value()).isEqualTo(302)
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.reden }).doesNotContain(Reden.LIMIET_TENANT)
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
    fun `een login die al loopt wordt niet geraakt door de limiet, ook als de client er daarna overheen gaat`() {
        val browser = Browser(bosrand)
        bosrand.tokens.spec = TokenSpec()
        val begin = get(browser, "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid", mapOf("X-Forwarded-For" to "198.51.100.1"))
        assertThat(begin.status.value()).isEqualTo(302)
        val terug = idpAutoriseer(begin.responseHeaders.location!!, TokenSpec().subject)

        // Nu de limiet voor dit IP volledig opmaken; de callback van de lopende login telt niet als start.
        repeat(5) { start(bosrand, "198.51.100.1") }
        assertThat(start(bosrand, "198.51.100.1").status.value()).describedAs("over de limiet").isEqualTo(429)

        val callback = callback(browser, terug, bosrand.issuer)

        assertThat(callback.status.value()).isEqualTo(200)
        assertThat(browser.jar.keys).contains(BffNamen.SESSIE_COOKIE)
    }
}