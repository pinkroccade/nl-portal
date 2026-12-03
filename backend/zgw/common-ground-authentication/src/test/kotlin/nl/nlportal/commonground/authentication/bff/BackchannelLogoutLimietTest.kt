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

/** De limiet op het back-channel-logout-endpoint (#551): per tenant en herkomst-IP, vóór het token wordt gelezen of een JWKS wordt opgehaald. */
@SpringBootTest(
    classes = [BffTestApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "nl-portal.authentication.bff.logout-limiet.maximum=3",
        "nl-portal.authentication.bff.logout-limiet.maximum-per-tenant=5",
        "nl-portal.tenancy.trusted-proxies=127.0.0.1/32,::1/128",
    ],
)
@AutoConfigureWebTestClient
class BackchannelLogoutLimietTest : BffTestBasis() {
    private val bosrand = BffTestOmgeving.bosrand
    private val wijdeveld = BffTestOmgeving.wijdeveld

    private companion object {
        var verschuiving: Duration = Duration.ZERO
    }

    @BeforeEach
    fun nieuweTeller() {
        verschuiving += Duration.ofMinutes(10)
        BffTestOmgeving.klok.advance(verschuiving)
    }

    private fun stuur(
        tenant: TestTenant,
        clientIp: String,
        logoutToken: String = "geen-jwt",
    ) = verstuur(
        Browser(tenant),
        "POST",
        BffNamen.BACKCHANNEL_LOGOUT,
        headers = mapOf("X-Forwarded-For" to clientIp),
        body = "logout_token=$logoutToken",
        inhoudstype = "application/x-www-form-urlencoded",
    )

    @Test
    fun `boven de limiet per IP volgt een 429 met een securityevent, zonder het token te lezen`() {
        repeat(3) { assertThat(stuur(bosrand, "198.51.100.1").status.value()).describedAs("verzoek ${it + 1}").isEqualTo(400) }
        BffTestOmgeving.gebeurtenissen.clear()

        assertThat(stuur(bosrand, "198.51.100.1").status.value()).isEqualTo(429)

        assertThat(BffTestOmgeving.gebeurtenissen.map { it.type to it.reden }).containsExactly(GebeurtenisType.LOGOUT_TOKEN_GEWEIGERD to Reden.LIMIET)
        assertThat(stuur(bosrand, "198.51.100.2").status.value()).describedAs("een ander IP wordt niet geraakt").isEqualTo(400)
    }

    @Test
    fun `het vangnet per tenant begrenst een verspreide aanval en meldt het met een eigen reden`() {
        (1..5).forEach { assertThat(stuur(bosrand, "198.51.100.$it").status.value()).describedAs("verzoek $it").isEqualTo(400) }
        BffTestOmgeving.gebeurtenissen.clear()

        assertThat(stuur(bosrand, "198.51.100.99").status.value()).isEqualTo(429)

        assertThat(BffTestOmgeving.gebeurtenissen.map { it.reden }).containsExactly(Reden.LIMIET_TENANT)
        assertThat(stuur(wijdeveld, "198.51.100.99").status.value()).describedAs("een andere tenant heeft zijn eigen vangnet").isEqualTo(400)
    }
}