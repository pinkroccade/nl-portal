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

import nl.nlportal.core.tenancy.TrustedProxies
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.server.reactive.ServerHttpRequest
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.time.Clock
import java.time.Duration
import java.util.Properties

/**
 * De login-limiet achter een echte ingresscontroller (#811). Deze test voert wat ingress-nginx op kind écht doorgaf (verbindingsadres en
 * `X-Forwarded-For` van twee clients met een eigen IP, vastgelegd door `mise run bff:ingress-limiet`) door [HerkomstIp] en
 * [InlogStartLimiet] met het ingress-IP als vertrouwde proxy, zoals `backend.trustedProxies` dat zet. De andere tests gebruiken alleen
 * zelfgemaakte headers en `127.0.0.1`.
 *
 * Zonder de waarnemingen (omgevingsvariabele `NLPORTAL_INGRESS_WAARNEMINGEN`) slaat de test zichzelf over: hij hoort bij de mise-taak, niet bij `backend:test`.
 */
class IngressHerkomstTest {
    private lateinit var waarnemingen: Properties

    @BeforeEach
    fun laad() {
        val pad = System.getenv("NLPORTAL_INGRESS_WAARNEMINGEN")
        assumeTrue(!pad.isNullOrBlank(), "geen ingress-waarnemingen; draai `mise run bff:ingress-limiet`")
        waarnemingen = Properties().apply { File(pad).reader().use { load(it) } }
    }

    private fun ingress() = waarnemingen.getProperty("ingress")

    private fun verzoek(xff: String): ServerHttpRequest =
        MockServerHttpRequest
            .get("/oauth2/authorization/00000099000000000001")
            .remoteAddress(InetSocketAddress(InetAddress.getByName(ingress()), 4711))
            .header("X-Forwarded-For", xff)
            .build()

    private fun metVertrouwdeIngress() = HerkomstIp(TrustedProxies(listOf("${ingress()}/32")))

    @Test
    fun `met de ingress als vertrouwde proxy krijgen twee clients met een verschillend IP twee verschillende herkomsten`() {
        val herkomst = metVertrouwdeIngress()

        val a = herkomst.van(verzoek(waarnemingen.getProperty("clientA.xff")))
        val b = herkomst.van(verzoek(waarnemingen.getProperty("clientB.xff")))

        assertThat(a).isEqualTo(waarnemingen.getProperty("clientA.ip"))
        assertThat(b).isEqualTo(waarnemingen.getProperty("clientB.ip"))
        assertThat(a).isNotEqualTo(b)
    }

    @Test
    fun `zonder vertrouwde proxy vallen dezelfde twee clients samen op het adres van de ingress`() {
        val herkomst = HerkomstIp(TrustedProxies(emptyList()))

        val a = herkomst.van(verzoek(waarnemingen.getProperty("clientA.xff")))
        val b = herkomst.van(verzoek(waarnemingen.getProperty("clientB.xff")))

        assertThat(a).isEqualTo(ingress()).isEqualTo(b)
    }

    @Test
    fun `een X-Forwarded-For die de client zelf meestuurt telt niet, want de ingress overschrijft hem of voegt het echte adres rechts toe`() {
        val herkomst = metVertrouwdeIngress()

        assertThat(herkomst.van(verzoek(waarnemingen.getProperty("vervalst.xff")))).isEqualTo(waarnemingen.getProperty("clientA.ip"))
    }

    @Test
    fun `de login-limiet houdt per client een eigen teller`() {
        val herkomst = metVertrouwdeIngress()
        val limiet = InlogStartLimiet(GeheugenEenmaligeOpslag(Clock.systemUTC()), 2, 100, Duration.ofMinutes(1))
        val oin = "00000099000000000001"
        val a = herkomst.van(verzoek(waarnemingen.getProperty("clientA.xff")))
        val b = herkomst.van(verzoek(waarnemingen.getProperty("clientB.xff")))

        val uitkomstenA = (1..3).map { limiet.beoordeel(oin, a).block() }
        val uitkomstB = limiet.beoordeel(oin, b).block()

        assertThat(uitkomstenA).containsExactly(LimietUitkomst.TOEGESTAAN, LimietUitkomst.TOEGESTAAN, LimietUitkomst.IP)
        assertThat(uitkomstB).describedAs("client B deelt de teller van client A niet").isEqualTo(LimietUitkomst.TOEGESTAAN)
    }
}