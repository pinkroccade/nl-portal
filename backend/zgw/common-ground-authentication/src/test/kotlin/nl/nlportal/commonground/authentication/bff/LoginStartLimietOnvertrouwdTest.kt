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
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import java.time.Duration

/**
 * Zonder vertrouwde proxy telt alleen het adres van de verbinding: een client kan zijn herkomst niet kiezen met `X-Forwarded-For` of
 * `Forwarded`, en dus ook geen limiet omzeilen door per verzoek een ander adres te claimen (#551).
 */
@SpringBootTest(
    classes = [BffTestApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "nl-portal.authentication.bff.login-start-limiet.maximum=3",
        "nl-portal.authentication.bff.login-start-limiet.maximum-per-tenant=50",
    ],
)
@AutoConfigureWebTestClient
class LoginStartLimietOnvertrouwdTest : BffTestBasis() {
    private val bosrand = BffTestOmgeving.bosrand

    @Test
    fun `een vervalste doorstuurheader van een onvertrouwde bron levert geen eigen teller op`() {
        BffTestOmgeving.klok.advance(Duration.ofDays(1))
        val start = { n: Int ->
            get(Browser(bosrand), "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid", mapOf("X-Forwarded-For" to "203.0.113.$n", "Forwarded" to "for=198.51.100.$n"))
        }

        repeat(3) { assertThat(start(it).status.value()).isEqualTo(302) }

        assertThat(start(99).status.value()).describedAs("elk verzoek van dezelfde verbinding telt, wat de header ook zegt").isEqualTo(429)
    }
}