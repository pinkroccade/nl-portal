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

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.tenancy.Oin
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono

/** De breaker- en limietmetrics dragen de tags `oin` en `koppeling`, zodat een storing per gemeente te vinden is. */
class KoppelingBewakerMetricsTest {
    private val oinA = Oin("00000099000000000001")
    private val oinB = Oin("00000099000000000002")
    private val registry = SimpleMeterRegistry()

    private fun bewaker(oin: Oin) = KoppelingBewaker("zaken", "${oin.value}/zaken", KoppelingResilienceInstellingen(vensterGrootte = 2, minimumAanroepen = 2)).also { it.bindMetrics(registry, oin) }

    private fun staat(oin: Oin) =
        registry
            .get("nlportal.koppeling.circuitbreaker.state")
            .tags("oin", oin.value, "koppeling", "zaken")
            .gauge()
            .value()

    @Test
    fun `de breaker-metrics dragen de tag oin en koppeling`() {
        bewaker(oinA)

        assertThat(staat(oinA)).isZero()
        assertThat(
            registry
                .get("nlportal.koppeling.bulkhead.available.calls")
                .tags("oin", oinA.value, "koppeling", "zaken")
                .gauge()
                .value(),
        ).isEqualTo(25.0)
        assertThat(registry.find("nlportal.koppeling.bulkhead.available.calls").tags("oin", oinA.value, "soort", "stroom").gauge()).isNotNull()
    }

    @Test
    fun `een open breaker bij tenant A laat de breaker van tenant B gesloten`() {
        val a = bewaker(oinA)
        bewaker(oinB)

        repeat(2) {
            val _ = runCatching { a.beschermd(Mono.error<String>(KoppelingException.gesynthetiseerd("zaken", KoppelingFoutsoort.TIMEOUT))).block() }
        }

        assertThat(staat(oinA)).isEqualTo(2.0)
        assertThat(staat(oinB)).isZero()
    }

    @Test
    fun `de stroom-limiet en de foutpercentage-gauge geven echte waarden`() {
        bewaker(oinA)

        assertThat(
            registry
                .get("nlportal.koppeling.bulkhead.available.calls")
                .tags("oin", oinA.value, "soort", "stroom")
                .gauge()
                .value(),
        ).isEqualTo(10.0)
        assertThat(
            registry
                .get("nlportal.koppeling.circuitbreaker.failure.rate")
                .tags("oin", oinA.value, "koppeling", "zaken")
                .gauge()
                .value(),
        ).isEqualTo(-1.0)
    }

    @Test
    fun `het register legt de metrics van alle tenants en koppelingen vast met hun oin`() {
        val register =
            TestTenants.register(
                TestTenants.tenant(oinA, koppelingen = mapOf("zaken" to TestTenants.koppeling("http://bron-a.example"))),
                TestTenants.tenant(oinB, koppelingen = mapOf("zaken" to TestTenants.koppeling("http://bron-b.example", oin = oinB))),
            )

        register.bindMetrics(registry)

        assertThat(staat(oinA)).isZero()
        assertThat(staat(oinB)).isZero()
    }
}