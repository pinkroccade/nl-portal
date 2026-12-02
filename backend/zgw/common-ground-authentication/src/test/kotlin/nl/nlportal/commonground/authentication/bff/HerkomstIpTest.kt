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

import nl.nlportal.core.tenancy.TrustedProxies
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.http.server.reactive.ServerHttpRequest
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import java.net.InetAddress
import java.net.InetSocketAddress

class HerkomstIpTest {
    private val ingress = "10.0.0.5"
    private val herkomst = HerkomstIp(TrustedProxies(listOf("10.0.0.0/24")))

    private fun verzoek(
        van: String,
        configureer: (MockServerHttpRequest.BaseBuilder<*>) -> Unit = {},
    ): ServerHttpRequest {
        val builder = MockServerHttpRequest.get("/x").remoteAddress(InetSocketAddress(InetAddress.getByName(van), 4711))
        configureer(builder)
        return builder.build()
    }

    @Test
    fun `zonder vertrouwde proxy telt het adres van de verbinding en worden doorstuurheaders genegeerd`() {
        val request = verzoek("203.0.113.9") { it.header("X-Forwarded-For", "198.51.100.1").header("Forwarded", "for=198.51.100.2") }

        assertThat(herkomst.van(request)).isEqualTo("203.0.113.9")
    }

    @Test
    fun `van een vertrouwde proxy telt het client-adres uit X-Forwarded-For, dus twee clients zijn twee herkomsten`() {
        val a = verzoek(ingress) { it.header("X-Forwarded-For", "198.51.100.1") }
        val b = verzoek(ingress) { it.header("X-Forwarded-For", "198.51.100.2") }

        assertThat(herkomst.van(a)).isEqualTo("198.51.100.1")
        assertThat(herkomst.van(b)).isEqualTo("198.51.100.2")
    }

    @Test
    fun `een vervalst adres links in de keten telt niet, het rechtste niet-vertrouwde adres wel`() {
        val request = verzoek(ingress) { it.header("X-Forwarded-For", "1.2.3.4, 198.51.100.7, 10.0.0.9") }

        assertThat(herkomst.van(request)).isEqualTo("198.51.100.7")
    }

    @Test
    fun `een vervalste header van een onvertrouwde bron wordt genegeerd`() {
        val request = verzoek("203.0.113.50") { it.header("X-Forwarded-For", "1.2.3.4") }

        assertThat(herkomst.van(request)).isEqualTo("203.0.113.50")
    }

    @Test
    fun `Forwarded wordt gelezen als er geen X-Forwarded-For is, met poort en IPv6`() {
        assertThat(herkomst.van(verzoek(ingress) { it.header("Forwarded", "for=198.51.100.3:5000;proto=https") })).isEqualTo("198.51.100.3")
        assertThat(herkomst.van(verzoek(ingress) { it.header("Forwarded", "for=\"[2001:db8:cafe:1:2:3:4:5]:4711\"") })).isEqualTo("2001:db8:cafe:1::/64")
    }

    @Test
    fun `X-Forwarded-For gaat voor Forwarded, want een Forwarded van de client gaat ongemoeid door de ingress`() {
        val request = verzoek(ingress) { it.header("X-Forwarded-For", "198.51.100.1").header("Forwarded", "for=1.2.3.4") }

        assertThat(herkomst.van(request)).isEqualTo("198.51.100.1")
    }

    @Test
    fun `IPv6 telt per 64, een IPv4-in-IPv6-adres als IPv4`() {
        val a = herkomst.van(verzoek(ingress) { it.header("X-Forwarded-For", "2001:db8:1:2:aaaa::1") })
        val b = herkomst.van(verzoek(ingress) { it.header("X-Forwarded-For", "2001:db8:1:2:bbbb::9") })
        val ander = herkomst.van(verzoek(ingress) { it.header("X-Forwarded-For", "2001:db8:1:3::1") })

        assertThat(a).isEqualTo("2001:db8:1:2::/64").isEqualTo(b)
        assertThat(ander).isNotEqualTo(a)
        assertThat(herkomst.van(verzoek(ingress) { it.header("X-Forwarded-For", "::ffff:198.51.100.4") })).isEqualTo("198.51.100.4")
    }

    @Test
    fun `onleesbare waarden vallen terug op het adres van de verbinding en veroorzaken geen DNS-opzoeking`() {
        listOf("unknown", "_hidden", "example.com", "", "1.2.3.4, rommel", "[::1").forEach {
            assertThat(herkomst.van(verzoek(ingress) { b -> b.header("X-Forwarded-For", it) })).describedAs(it).isEqualTo(ingress)
        }
        assertThat(herkomst.van(verzoek(ingress) { it.header("Forwarded", "for=_hidden") })).isEqualTo(ingress)
    }

    @Test
    fun `is de hele keten vertrouwd dan telt het meest linkse adres`() {
        assertThat(herkomst.van(verzoek(ingress) { it.header("X-Forwarded-For", "10.0.0.8, 10.0.0.9") })).isEqualTo("10.0.0.8")
    }

    @Test
    fun `zonder verbindingsadres is de herkomst onbekend`() {
        assertThat(herkomst.van(MockServerHttpRequest.get("/x").build())).isEqualTo("onbekend")
    }
}