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
import org.springframework.http.server.reactive.ServerHttpRequest
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress

/**
 * Het herkomst-IP van een verzoek, bedoeld voor limieten (#551). Achter de ingress is het adres van de verbinding altijd dat van de
 * proxy; zou je daarop tellen, dan delen alle burgers één teller. Daarom geldt:
 *
 *  - komt het verzoek niet van een vertrouwde proxy ([TrustedProxies]), dan telt alleen het adres van de verbinding en worden
 *    `X-Forwarded-For` en `Forwarded` genegeerd (een client kan ze vervalsen);
 *  - komt het wel van een vertrouwde proxy, dan loopt de keten van rechts naar links (de proxy voegt zijn eigen waarneming rechts toe):
 *    het eerste adres dat zelf geen vertrouwde proxy is, is de client. Een vervalst adres links in de keten telt dus niet. Is de hele
 *    keten vertrouwd, dan telt het meest linkse adres;
 *  - `X-Forwarded-For` gaat voor `Forwarded`: ingresscontrollers beheren die header, terwijl een door de client gezette `Forwarded`
 *    ongemoeid doorgaat. Zet de ingress dus `X-Forwarded-For`;
 *  - een onleesbare of ontbrekende waarde (`unknown`, een obfuscated `_id`, rommel) valt terug op het adres van de verbinding;
 *  - IPv6 telt per /64 (een client kan zelf miljarden adressen in zijn prefix kiezen), een IPv4-in-IPv6-adres als IPv4.
 *
 * Adressen worden nooit via DNS opgezocht: alleen letterlijke IPv4- en IPv6-adressen worden geaccepteerd.
 */
class HerkomstIp(
    private val vertrouwdeProxies: TrustedProxies,
) {
    fun van(request: ServerHttpRequest): String {
        val verbinding = request.remoteAddress?.address ?: return ONBEKEND
        if (!vertrouwdeProxies.trusts(InetSocketAddress(verbinding, 0))) return normaliseer(verbinding)
        val keten = keten(request)
        // Van rechts naar links: een onleesbare hop kan niet worden beoordeeld en valt terug op de verbinding; links van het eerste
        // onvertrouwde adres wordt niets gelezen, dus rommel daar (of een vervalst adres) doet niet mee.
        for (hop in keten.asReversed()) {
            val adres = hop ?: return normaliseer(verbinding)
            if (!vertrouwdeProxies.trusts(InetSocketAddress(adres, 0))) return normaliseer(adres)
        }
        return normaliseer(keten.firstOrNull() ?: verbinding)
    }

    /** De hops van de keten, van links naar rechts; null is een hop die geen letterlijk adres is. */
    private fun keten(request: ServerHttpRequest): List<InetAddress?> {
        val xff = request.headers["X-Forwarded-For"]
        if (!xff.isNullOrEmpty()) return xff.flatMap { it.split(',') }.map { parse(it) }
        val forwarded = request.headers["Forwarded"]
        if (!forwarded.isNullOrEmpty()) return forwarded.flatMap { it.split(',') }.map { hop -> forAdres(hop)?.let { parse(it) } }
        return emptyList()
    }

    /** De `for=`-waarde van één hop van `Forwarded` (RFC 7239), zonder aanhalingstekens. */
    private fun forAdres(hop: String): String? =
        hop
            .split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("for=", ignoreCase = true) }
            ?.substring(4)
            ?.trim()
            ?.removeSurrounding("\"")

    /** Een letterlijk IPv4- of IPv6-adres, met optioneel `[..]` en poort; anders null. */
    private fun parse(ruw: String): InetAddress? {
        var tekst = ruw.trim()
        if (tekst.startsWith("[")) {
            val einde = tekst.indexOf(']')
            if (einde < 0) return null
            tekst = tekst.substring(1, einde)
        } else if (tekst.count { it == ':' } == 1) {
            tekst = tekst.substringBefore(':')
        }
        tekst = tekst.substringBefore('%')
        val ipv4 = IPV4.matches(tekst)
        val ipv6 = ':' in tekst && IPV6_TEKENS.matches(tekst)
        if (!ipv4 && !ipv6) return null
        return try {
            InetAddress.getByName(tekst)
        } catch (e: java.net.UnknownHostException) {
            null
        }
    }

    private fun normaliseer(adres: InetAddress): String =
        when (adres) {
            is Inet4Address -> {
                adres.hostAddress
            }

            is Inet6Address -> {
                val bytes = adres.address
                if (adres.isIPv4CompatibleAddress) {
                    bytes.copyOfRange(12, 16).joinToString(".") { (it.toInt() and 0xff).toString() }
                } else {
                    (0 until 8 step 2).joinToString(":", postfix = "::/64") { "%x".format(((bytes[it].toInt() and 0xff) shl 8) or (bytes[it + 1].toInt() and 0xff)) }
                }
            }

            else -> {
                ONBEKEND
            }
        }

    companion object {
        const val ONBEKEND = "onbekend"
        private val IPV4 = Regex("^(?:[0-9]{1,3}[.]){3}[0-9]{1,3}$")
        private val IPV6_TEKENS = Regex("^[0-9A-Fa-f:.]+$")
    }
}