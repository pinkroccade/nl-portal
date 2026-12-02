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

import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.Properties

class RedisGeheugenMetingTest {
    private fun info(
        gebruikt: String?,
        maximum: String?,
    ) = Properties().apply {
        gebruikt?.let { setProperty("used_memory", it) }
        maximum?.let { setProperty("maxmemory", it) }
    }

    @Test
    fun `de verhouding is het gebruikte deel van maxmemory`() {
        assertThat(RedisGeheugen.van(info("128", "256"))!!.verhouding).isEqualTo(0.5)
    }

    @Test
    fun `zonder maxmemory is er geen verhouding, en onleesbare INFO geeft niets`() {
        assertThat(RedisGeheugen.van(info("128", "0"))!!.verhouding).isNaN()
        assertThat(RedisGeheugen.van(info("128", null))).isNull()
        assertThat(RedisGeheugen.van(info("x", "256"))).isNull()
    }

    @Test
    fun `de binder registreert de gauges en ververst pas na de verversingstijd`() {
        var nu = 0L
        var gebruikt = 100
        var aantalLezingen = 0
        val binder =
            RedisGeheugenMeting({
                aantalLezingen++
                info("$gebruikt", "200")
            }, Duration.ofSeconds(15), { nu })
        val registry = SimpleMeterRegistry().also { binder.bindTo(it) }

        assertThat(registry.get(RedisGeheugenMeting.VERHOUDING).gauge().value()).isEqualTo(0.5)
        assertThat(registry.get(RedisGeheugenMeting.GEBRUIKT).gauge().value()).isEqualTo(100.0)
        assertThat(registry.get(RedisGeheugenMeting.MAXIMUM).gauge().value()).isEqualTo(200.0)
        gebruikt = 180
        assertThat(registry.get(RedisGeheugenMeting.VERHOUDING).gauge().value()).describedAs("nog binnen de verversingstijd").isEqualTo(0.5)
        assertThat(aantalLezingen).isEqualTo(1)

        nu += Duration.ofSeconds(16).toNanos()

        assertThat(registry.get(RedisGeheugenMeting.VERHOUDING).gauge().value()).isEqualTo(0.9)
    }

    @Test
    fun `een fout bij het lezen is NaN en geen uitzondering bij het scrapen`() {
        val binder = RedisGeheugenMeting({ error("Redis weg") })
        val registry = SimpleMeterRegistry().also { binder.bindTo(it) }

        assertThat(registry.get(RedisGeheugenMeting.VERHOUDING).gauge().value()).isNaN()
    }
}