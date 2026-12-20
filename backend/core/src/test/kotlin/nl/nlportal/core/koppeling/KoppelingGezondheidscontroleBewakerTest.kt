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
import nl.nlportal.core.modulestatus.ModuleState
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.testing.TestTenants
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * De actieve gezondheidscontrole (#667) en de circuit breaker en limiet van de koppeling mogen elkaar niet beïnvloeden: een falende
 * controle laat echte aanroepen niet openklappen, een open breaker houdt het herstel van de bron niet verborgen en de controle neemt
 * geen plek in de limiet in.
 */
class KoppelingGezondheidscontroleBewakerTest {
    private val bosrand = Oin("00000001234567890000")
    private val timeout = Duration.ofSeconds(2)

    // Een klein venster: twee aanroepen volstaan om te oordelen, zodat de test zonder tientallen verzoeken het gedrag toont.
    private val strengeBreaker =
        KoppelingResilienceInstellingen(vensterGrootte = 4, minimumAanroepen = 2, foutPercentage = 50f, wachttijdOpen = Duration.ofMinutes(5))

    private lateinit var bron: MockWebServer
    private lateinit var status: ModuleStatusRegistry

    @BeforeEach
    fun start() {
        bron = MockWebServer().apply { start() }
        status = ModuleStatusRegistry()
    }

    @AfterEach
    fun stop() {
        val _ = runCatching { bron.shutdown() }
    }

    private fun register(resilience: KoppelingResilienceInstellingen = strengeBreaker) =
        KoppelingRegister.bouw(
            mapOf(
                bosrand to
                    mapOf(
                        "zaken" to
                            Koppeling().apply {
                                url = bron.url("").toString().trimEnd('/')
                                auth.type = KoppelingAuthType.BEARER
                                auth.token = "geheim-token"
                            },
                    ),
            ),
            WebClient.builder(),
            resilience = resilience,
            status = status,
        )

    private fun KoppelingRegister.echteAanroep() = TestTenants.metTenant(bosrand) { current("zaken").get<Map<String, Any>>("/z") }

    private fun KoppelingRegister.controleer() = runBlocking { controleer(timeout) }

    private fun antwoord(code: Int) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody("{\"id\":\"z\"}")

    @Test
    fun `falende controles laten een echte aanroep niet openklappen`() {
        val register = register()
        repeat(4) { bron.enqueue(antwoord(503)) }
        repeat(4) { register.controleer() }
        bron.enqueue(antwoord(200))

        assertThat(register.echteAanroep()).containsEntry("id", "z")
    }

    @Test
    fun `een open circuit breaker verbergt het herstel van de bron niet voor de controle`() {
        val register = register()
        repeat(2) {
            bron.enqueue(antwoord(503))
            assertThatThrownBy { register.echteAanroep() }.isInstanceOf(KoppelingException::class.java)
        }
        bron.enqueue(antwoord(200))

        register.controleer()

        assertThat(status.controleStand(bosrand, "zaken")?.opeenvolgendeFouten).describedAs("de bron antwoordt weer").isZero()
        assertThat(status.gezondheid(bosrand, emptySet(), setOf("zaken")).status).isEqualTo(ModuleState.UP)
    }

    @Test
    fun `de controle neemt geen plek in de limiet op gelijktijdige aanroepen in`() {
        val register = register(strengeBreaker.copy(maxGelijktijdig = 1))
        bron.enqueue(antwoord(200).setHeadersDelay(1500, TimeUnit.MILLISECONDS))
        val traag = CompletableFuture.supplyAsync { register.echteAanroep() }
        assertThat(bron.takeRequest(2, TimeUnit.SECONDS)).describedAs("de trage echte aanroep bezet de enige plek").isNotNull
        bron.enqueue(antwoord(200))

        register.controleer()

        assertThat(status.controleStand(bosrand, "zaken")?.opeenvolgendeFouten).describedAs("de controle kreeg een plek").isZero()
        assertThat(status.gezondheid(bosrand, emptySet(), setOf("zaken")).status).isEqualTo(ModuleState.UP)
        assertThat(traag.get(5, TimeUnit.SECONDS)).containsEntry("id", "z")
    }
}