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
package nl.nlportal.core.koppeling

import kotlinx.coroutines.runBlocking
import nl.nlportal.core.modulestatus.GezondheidscontroleProperties
import nl.nlportal.core.modulestatus.ModuleState
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.tenancy.Oin
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient
import java.time.Duration

/**
 * De actieve gezondheidscontrole (#667): het register roept per tenant en koppeling één lichte aanroep op de basis-URL en legt de
 * uitkomst vast. Een bron die uitvalt wordt na drie mislukkingen `degraded` en herstelt na één succes; een tweede tenant merkt er niets van.
 */
class KoppelingGezondheidscontroleTest {
    private val bosrand = Oin("00000001234567890000")
    private val wijdeVeld = Oin("00000009876543210000")
    private val timeout = Duration.ofSeconds(2)

    private lateinit var bron: MockWebServer
    private lateinit var andereBron: MockWebServer
    private lateinit var status: ModuleStatusRegistry

    @BeforeEach
    fun start() {
        bron = MockWebServer().apply { start() }
        andereBron = MockWebServer().apply { start() }
        status = ModuleStatusRegistry()
    }

    @AfterEach
    fun stop() {
        listOf(bron, andereBron).forEach { val _ = runCatching { it.shutdown() } }
    }

    private fun koppeling(server: MockWebServer) =
        Koppeling().apply {
            url = server.url("").toString().trimEnd('/')
            auth.type = KoppelingAuthType.BEARER
            auth.token = "geheim-token"
        }

    private val register by lazy {
        KoppelingRegister.bouw(
            mapOf(bosrand to mapOf("zaken" to koppeling(bron)), wijdeVeld to mapOf("zaken" to koppeling(andereBron))),
            WebClient.builder(),
            status = status,
        )
    }

    private fun gezondheid(oin: Oin) = status.gezondheid(oin, emptySet(), setOf("zaken"))

    private fun controleer() = runBlocking { register.controleer(timeout) }

    @Test
    fun `een bereikbare bron maakt de module up zonder dat er verkeer was`() {
        bron.enqueue(MockResponse().setResponseCode(200))

        controleer()

        assertThat(gezondheid(bosrand).status).isEqualTo(ModuleState.UP)
        assertThat(bron.takeRequest().method).isEqualTo("GET")
    }

    @Test
    fun `een 404 van de bron telt als bereikbaar`() {
        bron.enqueue(MockResponse().setResponseCode(404))

        controleer()

        assertThat(gezondheid(bosrand).status).isEqualTo(ModuleState.UP)
    }

    @Test
    fun `de controle legt geen passieve stand vast onder een eigen modulenaam`() {
        bron.enqueue(MockResponse().setResponseCode(200))

        controleer()

        assertThat(status.snapshot()).isEmpty()
    }

    @Test
    fun `een bron die uitvalt en herstelt wordt na drie mislukkingen degraded en na een succes weer up`() {
        repeat(2) { bron.enqueue(MockResponse().setResponseCode(503)) }
        repeat(2) { andereBron.enqueue(MockResponse().setResponseCode(200)) }
        controleer()
        controleer()
        assertThat(gezondheid(bosrand).status).isEqualTo(ModuleState.UP)

        bron.enqueue(MockResponse().setResponseCode(503))
        andereBron.enqueue(MockResponse().setResponseCode(200))
        controleer()

        assertThat(gezondheid(bosrand).status).isEqualTo(ModuleState.DEGRADED)
        assertThat(gezondheid(wijdeVeld).status).isEqualTo(ModuleState.UP)

        bron.enqueue(MockResponse().setResponseCode(200))
        andereBron.enqueue(MockResponse().setResponseCode(200))
        controleer()

        assertThat(gezondheid(bosrand).status).isEqualTo(ModuleState.UP)
        assertThat(gezondheid(bosrand).laatsteFout).isNotNull
    }

    @Test
    fun `een 401 van de bron is een storing met de oorzaak toegang geweigerd`() {
        repeat(3) { bron.enqueue(MockResponse().setResponseCode(401)) }
        repeat(3) { andereBron.enqueue(MockResponse().setResponseCode(200)) }

        repeat(3) { controleer() }

        assertThat(gezondheid(bosrand).status).isEqualTo(ModuleState.DEGRADED)
        assertThat(gezondheid(bosrand).laatsteFout?.oorzaak).isEqualTo(nl.nlportal.core.modulestatus.Oorzaak.TOEGANG_GEWEIGERD)
    }

    @Test
    fun `een bron die niet antwoordt binnen de timeout is onbereikbaar`() {
        bron.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        andereBron.enqueue(MockResponse().setResponseCode(200))
        val kort = Duration.ofMillis(200)

        runBlocking { register.controleer(kort) }

        assertThat(status.controleStand(bosrand, "zaken")?.opeenvolgendeFouten).isEqualTo(1)
        assertThat(gezondheid(bosrand).laatsteFout?.oorzaak).isEqualTo(nl.nlportal.core.modulestatus.Oorzaak.UNREACHABLE)
    }

    @Test
    fun `de controle stuurt geen eigen verzoekdata mee en lekt geen url in de status`() {
        bron.enqueue(MockResponse().setResponseCode(503))
        andereBron.enqueue(MockResponse().setResponseCode(200))

        controleer()

        val tekst = status.controleStand(bosrand, "zaken").toString() + gezondheid(bosrand).toString()
        assertThat(tekst).doesNotContain("localhost").doesNotContain("geheim-token")
    }

    @Test
    fun `de lus controleert elk interval en stopt na stop`() {
        repeat(50) {
            bron.enqueue(MockResponse().setResponseCode(200))
            andereBron.enqueue(MockResponse().setResponseCode(200))
        }
        val lus = GezondheidscontroleLus(register, GezondheidscontroleProperties(interval = Duration.ofMillis(100), timeout = timeout))

        lus.start()
        assertThat(lus.isRunning).isTrue()
        val begin = System.nanoTime()
        while ((gezondheid(bosrand).status != ModuleState.UP || gezondheid(wijdeVeld).status != ModuleState.UP) && System.nanoTime() - begin < Duration.ofSeconds(10).toNanos()) Thread.sleep(50)
        lus.stop()

        assertThat(gezondheid(bosrand).status).isEqualTo(ModuleState.UP)
        assertThat(gezondheid(wijdeVeld).status).isEqualTo(ModuleState.UP)
        assertThat(lus.isRunning).isFalse()
        Thread.sleep(300) // een aanroep die op het moment van stoppen al onderweg was, mag nog aankomen
        val na = bron.requestCount
        Thread.sleep(400)
        assertThat(bron.requestCount).isEqualTo(na)
    }
}