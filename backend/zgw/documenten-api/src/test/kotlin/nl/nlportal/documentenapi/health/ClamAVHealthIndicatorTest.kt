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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.health.contributor.Status
import java.net.ServerSocket
import kotlin.concurrent.thread

internal class ClamAVHealthIndicatorTest {
    /** Een nep-clamd: leest het commando en antwoordt met [antwoord] (of sluit zonder antwoord bij null). */
    private fun metClamd(
        antwoord: String?,
        blok: (port: Int) -> Unit,
    ) {
        ServerSocket(0).use { server ->
            val ontvangen =
                thread {
                    val _ =
                        runCatching {
                            server.accept().use { verbinding ->
                                val commando = ByteArray(6)
                                verbinding.getInputStream().readNBytes(commando, 0, commando.size)
                                if (antwoord != null && String(commando) == "zPING\u0000") {
                                    verbinding.getOutputStream().write(antwoord.toByteArray())
                                }
                            }
                        }
                }
            blok(server.localPort)
            ontvangen.join(2000)
        }
    }

    private fun indicator(
        port: Int,
        vereist: Boolean = true,
    ) = ClamAVHealthIndicator(ClamAVPing("localhost", port, timeoutMs = 500)) { vereist }

    @Test
    fun `clamd die PONG antwoordt is UP`() {
        metClamd("PONG\u0000") { port ->
            assertThat(indicator(port).health().status).isEqualTo(Status.UP)
        }
    }

    @Test
    fun `clamd die niet bereikbaar is, is DOWN`() {
        val vrijePoort = ServerSocket(0).use { it.localPort }
        assertThat(indicator(vrijePoort).health().status).isEqualTo(Status.DOWN)
    }

    @Test
    fun `clamd die iets anders antwoordt dan PONG is DOWN`() {
        metClamd("ERROR\u0000") { port ->
            assertThat(indicator(port).health().status).isEqualTo(Status.DOWN)
        }
    }

    @Test
    fun `zonder verplichte virusscan is een onbereikbare clamd geen reden voor DOWN`() {
        val vrijePoort = ServerSocket(0).use { it.localPort }
        assertThat(indicator(vrijePoort, vereist = false).health().status).isEqualTo(Status.UP)
    }

    @Test
    fun `de health-uitkomst bevat geen host of poort`() {
        val vrijePoort = ServerSocket(0).use { it.localPort }
        val tekst = indicator(vrijePoort).health().toString()
        assertThat(tekst).doesNotContain("localhost").doesNotContain(vrijePoort.toString())
    }
}