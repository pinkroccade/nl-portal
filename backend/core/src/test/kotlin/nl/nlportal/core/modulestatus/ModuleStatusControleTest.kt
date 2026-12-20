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
package nl.nlportal.core.modulestatus

import nl.nlportal.core.testing.TestTenants
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** De actieve gezondheidscontrole (#667): drempel tegen flapperen, per tenant, naast de passieve stand. */
class ModuleStatusControleTest {
    private val nu = Instant.parse("2026-12-19T10:00:00Z")
    private val registry = ModuleStatusRegistry(Clock.fixed(nu, ZoneOffset.UTC))
    private val bosrand = TestTenants.BOSRAND
    private val wijdeVeld = TestTenants.WIJDE_VELD

    private fun gezondheid(
        oin: nl.nlportal.core.tenancy.Oin = bosrand,
        bronnen: Set<String> = emptySet(),
        koppelingen: Set<String> = setOf("zaken"),
    ) = registry.gezondheid(oin, bronnen, koppelingen)

    @Test
    fun `zonder controle en zonder verkeer is de gezondheid onbekend`() {
        assertThat(gezondheid().status).isEqualTo(ModuleState.UNKNOWN)
        assertThat(gezondheid().laatsteFout).isNull()
    }

    @Test
    fun `een geslaagde controle maakt een module zonder verkeer up`() {
        registry.recordControle(bosrand, "zaken", null)

        assertThat(gezondheid().status).isEqualTo(ModuleState.UP)
    }

    @Test
    fun `na drie opeenvolgende mislukkingen is de module degraded, daarvoor nog up`() {
        registry.recordControle(bosrand, "zaken", null)
        registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE)
        registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE)
        assertThat(gezondheid().status).isEqualTo(ModuleState.UP)

        registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE)

        assertThat(gezondheid().status).isEqualTo(ModuleState.DEGRADED)
        assertThat(gezondheid().laatsteFout).isEqualTo(LaatsteFout(Oorzaak.UNREACHABLE, nu))
    }

    @Test
    fun `een succes herstelt de module direct en bewaart de laatste fout`() {
        repeat(3) { registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE) }

        registry.recordControle(bosrand, "zaken", null)

        assertThat(gezondheid().status).isEqualTo(ModuleState.UP)
        assertThat(gezondheid().laatsteFout?.oorzaak).isEqualTo(Oorzaak.UNREACHABLE)
    }

    @Test
    fun `een succes tussendoor zet de teller van opeenvolgende mislukkingen terug`() {
        repeat(2) { registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE) }
        registry.recordControle(bosrand, "zaken", null)
        repeat(2) { registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE) }

        assertThat(gezondheid().status).isEqualTo(ModuleState.UP)
    }

    @Test
    fun `de drempel is instelbaar`() {
        val streng = ModuleStatusRegistry(Clock.fixed(nu, ZoneOffset.UTC), drempel = 1)

        streng.recordControle(bosrand, "zaken", Oorzaak.TOEGANG_GEWEIGERD)

        assertThat(streng.gezondheid(bosrand, emptySet(), setOf("zaken")).status).isEqualTo(ModuleState.DEGRADED)
    }

    @Test
    fun `de controle van de ene tenant raakt de andere niet`() {
        repeat(3) { registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE) }
        registry.recordControle(wijdeVeld, "zaken", null)

        assertThat(gezondheid(bosrand).status).isEqualTo(ModuleState.DEGRADED)
        assertThat(gezondheid(wijdeVeld).status).isEqualTo(ModuleState.UP)
    }

    @Test
    fun `een controle van een andere koppeling telt niet mee`() {
        repeat(3) { registry.recordControle(bosrand, "kvk", Oorzaak.UNREACHABLE) }

        assertThat(gezondheid(koppelingen = setOf("zaken")).status).isEqualTo(ModuleState.UNKNOWN)
    }

    @Test
    fun `de slechtste koppeling van de module bepaalt de gezondheid`() {
        registry.recordControle(bosrand, "openproduct", null)
        repeat(3) { registry.recordControle(bosrand, "openproduct-producttypen", Oorzaak.UNREACHABLE) }

        assertThat(gezondheid(koppelingen = setOf("openproduct", "openproduct-producttypen")).status).isEqualTo(ModuleState.DEGRADED)
    }

    @Test
    fun `een mislukte passieve aanroep maakt de module ook degraded, ook zonder controle`() {
        registry.recordFailure(bosrand, "zakenapi", "zaken", Oorzaak.UNREACHABLE)

        assertThat(gezondheid(bronnen = setOf("zakenapi")).status).isEqualTo(ModuleState.DEGRADED)
        assertThat(gezondheid(wijdeVeld, bronnen = setOf("zakenapi")).status).isEqualTo(ModuleState.UNKNOWN)
    }

    @Test
    fun `een niet geconfigureerde bron is geen storing`() {
        registry.recordFailure(bosrand, "zakenapi", "zaken", Oorzaak.NOT_CONFIGURED)

        assertThat(gezondheid(bronnen = setOf("zakenapi")).status).isEqualTo(ModuleState.UNKNOWN)
    }

    @Test
    fun `de laatste fout is de meest recente van controle en passieve aanroepen`() {
        var tijd = nu
        val klok =
            object : Clock() {
                override fun getZone() = ZoneOffset.UTC

                override fun withZone(zone: java.time.ZoneId?) = this

                override fun instant() = tijd
            }
        val eigen = ModuleStatusRegistry(klok)
        eigen.recordFailure(bosrand, "zakenapi", "zaken", Oorzaak.TOEGANG_GEWEIGERD)
        tijd = nu.plusSeconds(30)
        eigen.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE)

        val stand = eigen.gezondheid(bosrand, setOf("zakenapi"), setOf("zaken"))

        assertThat(stand.laatsteFout).isEqualTo(LaatsteFout(Oorzaak.UNREACHABLE, nu.plusSeconds(30)))
    }
}