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
package nl.nlportal.documentenapi.health

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Stuurt het `PING`-commando van clamd (`zPING`, nul-afgesloten) en verwacht `PONG`. Met een eigen connect- en
 * leestimeout, zodat een hangende ClamAV de readiness-probe niet laat vastlopen: de timeout hoort onder de
 * `timeoutSeconds` van de probe te blijven.
 */
class ClamAVPing(
    private val host: String,
    private val port: Int,
    private val timeoutMs: Int = 2000,
) {
    fun isBereikbaar(): Boolean =
        try {
            Socket().use { socket ->
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                socket.getOutputStream().apply {
                    write("zPING\u0000".toByteArray())
                    flush()
                }
                String(socket.getInputStream().readNBytes(ANTWOORD.length)) == ANTWOORD
            }
        } catch (_: IOException) {
            false
        }

    private companion object {
        const val ANTWOORD = "PONG\u0000"
    }
}