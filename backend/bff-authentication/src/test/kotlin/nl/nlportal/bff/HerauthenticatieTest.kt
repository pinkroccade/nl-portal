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
package nl.nlportal.bff

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

/**
 * Elke nieuwe login begint met een OIDC `end_session` met `id_token_hint` naar de IdP (ADR 0034): de ingebouwde Keycloak-mapper zet een
 * sessienotitie alleen als de claim aanwezig is, dus een hergebruikte Keycloak-sessie houdt anders `acr` en BSN van de eerdere login.
 * De proef in `keycloak/proef/` bewijst het effect tegen Keycloak; deze test bewijst dat de BFF de logout stuurt.
 */
class HerauthenticatieTest : BffTestBasis() {
    private val bosrand = BffTestOmgeving.bosrand

    private fun eindeSessieVerzoek() =
        generateSequence { runCatching { BffTestOmgeving.provider.takeRequest(200, TimeUnit.MILLISECONDS) }.getOrNull() }
            .firstOrNull { it.requestUrl?.encodedPath == "/bosrand/endsession" }

    private fun parameters(query: String?) =
        query
            .orEmpty()
            .split("&")
            .filter { it.isNotEmpty() }
            .associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("=", ""), Charsets.UTF_8) }

    @Test
    fun `een nieuwe login beeindigt eerst de IdP-sessie van de eerdere login met id_token_hint`() {
        val browser = Browser(bosrand)
        slaagt(log(bosrand, browser = browser))
        eindeSessieVerzoek() // leeg wat de eerste login veroorzaakte

        val start = get(browser, "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid")

        assertThat(start.status.value()).isEqualTo(302)
        val verzoek = eindeSessieVerzoek()
        assertThat(verzoek).describedAs("end_session vóór de nieuwe login").isNotNull
        val p = parameters(verzoek!!.requestUrl?.encodedQuery)
        assertThat(p["id_token_hint"]).startsWith("eyJ")
        assertThat(p["client_id"]).isEqualTo(bosrand.clientId)
        assertThat(verzoek.getHeader("Cookie")).describedAs("geen browsercookies naar de IdP").isNull()
        assertThat(start.responseHeaders.location.toString()).contains("prompt=login")
    }

    @Test
    fun `zonder portaalsessie is er geen hint en gaat de login zonder end_session door`() {
        val browser = Browser(bosrand)

        val start = get(browser, "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid")

        assertThat(start.status.value()).isEqualTo(302)
        assertThat(eindeSessieVerzoek()).isNull()
    }

    private fun metSessie(): Browser {
        val browser = Browser(bosrand)
        slaagt(log(bosrand, browser = browser))
        return browser
    }

    @ParameterizedTest
    @ValueSource(ints = [400, 401, 403, 404])
    fun `een IdP die de hint weigert (4xx) laat de login niet starten, want de sessie is dan niet aantoonbaar beeindigd`(status: Int) {
        // Gemeten tegen Keycloak 26.8.2 (keycloak/integratietest/end-session.test.mjs): een 400 komt bij een rommelhint, een hint met
        // een ongeldige handtekening en een hint met een andere client_id, en beeindigt de sessie dan niet. Een verlopen hint, een hint
        // van een al beeindigde sessie en een geldige hint geven 200.
        val browser = metSessie()
        BffTestOmgeving.endSessionStoring.set(status)

        val start = get(browser, "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid")

        assertThat(start.status.value()).isEqualTo(503)
        val gebeurtenis = BffTestOmgeving.gebeurtenissen.single { it.type == GebeurtenisType.LOGIN_START_GEWEIGERD }
        assertThat(gebeurtenis.reden).isEqualTo(Reden.END_SESSION)
        assertThat(logregels).noneMatch { it.contains("eyJ") }
    }

    @Test
    fun `een IdP-storing (5xx) laat de login niet starten, met een securityevent en zonder hint in de log`() {
        val browser = metSessie()
        BffTestOmgeving.endSessionStoring.set(503)

        val start = get(browser, "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid")

        assertThat(start.status.value()).isEqualTo(503)
        val gebeurtenis = BffTestOmgeving.gebeurtenissen.single { it.type == GebeurtenisType.LOGIN_START_GEWEIGERD }
        assertThat(gebeurtenis.reden).isEqualTo(Reden.END_SESSION)
        assertThat(logregels).noneMatch { it.contains("eyJ") }
    }

    @Test
    fun `een onbereikbare IdP laat de login niet starten`() {
        val browser = metSessie()
        BffTestOmgeving.endSessionStoring.set(BffTestOmgeving.VERBINDING_WEG)

        val start = get(browser, "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid")

        assertThat(start.status.value()).isEqualTo(503)
        assertThat(BffTestOmgeving.gebeurtenissen.map { it.reden }).contains(Reden.END_SESSION)
    }

    @Test
    fun `zonder portaalsessie doet een IdP-storing er niet toe`() {
        BffTestOmgeving.endSessionStoring.set(503)

        val start = get(Browser(bosrand), "${BffNamen.INLOGPAD}${bosrand.oin}?inlogmiddel=digid")

        assertThat(start.status.value()).isEqualTo(302)
    }
}