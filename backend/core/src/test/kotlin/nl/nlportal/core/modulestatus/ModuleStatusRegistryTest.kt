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

import nl.nlportal.core.tenancy.Oin
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ModuleStatusRegistryTest {
    private val A = Oin("00000099000000000001")
    private val B = Oin("00000099000000000002")

    private var nu = Instant.parse("2026-11-11T10:00:00Z")
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: java.time.ZoneId?) = this

            override fun instant() = nu
        }
    private val registry = ModuleStatusRegistry(clock)

    @Test
    fun `lege registry geeft lege lijst`() {
        assertEquals(emptyList<ModuleStatus>(), registry.snapshot())
    }

    @Test
    fun `module met alleen bereikbare API's is UP`() {
        registry.recordSuccess(A, "zaken", "zakenapi")

        val status = registry.snapshot().single()

        assertEquals(ModuleState.UP, status.status)
        assertNull(status.reden)
    }

    @Test
    fun `onbereikbare API maakt de module DEGRADED met reden en laatste fout`() {
        registry.recordSuccess(A, "zaken", "zakenapi")
        registry.recordFailure(A, "zaken", "documentenapi", Oorzaak.UNREACHABLE)

        val status = registry.snapshot().single()

        assertEquals(ModuleState.DEGRADED, status.status)
        assertEquals(Oorzaak.UNREACHABLE, status.reden)
        assertEquals(
            LaatsteFout(Oorzaak.UNREACHABLE, nu),
            status.oins
                .single()
                .apis
                .single { it.api == "documentenapi" }
                .laatsteFout,
        )
    }

    @Test
    fun `niet geconfigureerd weegt zwaarder dan onbereikbaar`() {
        registry.recordFailure(A, "zaken", "a", Oorzaak.UNREACHABLE)
        registry.recordFailure(A, "zaken", "b", Oorzaak.NOT_CONFIGURED)

        val status = registry.snapshot().single()

        assertEquals(ModuleState.NOT_CONFIGURED, status.status)
        assertEquals(Oorzaak.NOT_CONFIGURED, status.reden)
    }

    @Test
    fun `herstel zet de API weer op bereikbaar maar bewaart de laatste fout`() {
        registry.recordFailure(A, "zaken", "zakenapi", Oorzaak.UNREACHABLE)
        val storing = nu
        nu = nu.plusSeconds(60)
        registry.recordSuccess(A, "zaken", "zakenapi")

        val api =
            registry
                .snapshot()
                .single()
                .oins
                .single()
                .apis
                .single()

        assertEquals(true, api.bereikbaar)
        assertEquals(nu, api.laatstGecontroleerd)
        assertEquals(LaatsteFout(Oorzaak.UNREACHABLE, storing), api.laatsteFout)
        assertEquals(ModuleState.UP, registry.snapshot().single().status)
    }

    @Test
    fun `aangezette module zonder verkeer is UNKNOWN`() {
        val status = registry.snapshot(mapOf("taak" to true)).single()

        assertEquals(ModuleState.UNKNOWN, status.status)
        assertNull(status.reden)
        assertEquals(emptyList<OinModuleStatus>(), status.oins)
    }

    @Test
    fun `modules en API's staan gesorteerd`() {
        listOf("h", "g", "f", "e", "d", "c").forEach { registry.recordSuccess(A, "zaken", it) }
        registry.recordSuccess(A, "zaken", "b")
        registry.recordSuccess(A, "zaken", "a")
        registry.recordSuccess(A, "berichten", "x")

        val snapshot = registry.snapshot(mapOf("taak" to true))

        assertEquals(listOf("berichten", "taak", "zaken"), snapshot.map { it.module })
        assertEquals(
            listOf("a", "b", "c", "d", "e", "f", "g", "h"),
            snapshot
                .last()
                .oins
                .single()
                .apis
                .map { it.api },
        )
    }

    @Test
    fun `een herstelde API telt niet meer mee voor de reden`() {
        registry.recordFailure(A, "zaken", "a", Oorzaak.NOT_CONFIGURED)
        registry.recordFailure(A, "zaken", "b", Oorzaak.UNREACHABLE)
        registry.recordSuccess(A, "zaken", "a")

        val status = registry.snapshot().single()

        assertEquals(ModuleState.DEGRADED, status.status)
        assertEquals(Oorzaak.UNREACHABLE, status.reden)
    }

    @Test
    fun `een succes na een fout wist de reden en zet de module op UP`() {
        registry.recordFailure(A, "zaken", "a", Oorzaak.UNREACHABLE)
        registry.recordSuccess(A, "zaken", "a")

        val status = registry.snapshot().single()

        assertEquals(ModuleState.UP, status.status)
        assertNull(status.reden)
    }

    @Test
    fun `uitgezette module is DISABLED, ook met eerdere storing`() {
        registry.recordFailure(A, "zaken", "a", Oorzaak.UNREACHABLE)

        val status = registry.snapshot(mapOf("zaken" to false, "taak" to false)).first { it.module == "zaken" }

        assertEquals(ModuleState.DISABLED, status.status)
    }

    @Test
    fun `module uit de configuratie met aan-vlag zonder verkeer is geen DISABLED`() {
        assertEquals(ModuleState.UNKNOWN, registry.snapshot(mapOf("taak" to true)).single().status)
        assertEquals(ModuleState.DISABLED, registry.snapshot(mapOf("taak" to false)).single().status)
    }

    @Test
    fun `een storing bij tenant A laat de stand van tenant B werkend en de module UP`() {
        registry.recordFailure(A, "zaken", "zakenapi", Oorzaak.UNREACHABLE)
        registry.recordSuccess(B, "zaken", "zakenapi")

        val status = registry.snapshot().single()

        assertEquals(ModuleState.UP, status.status)
        assertEquals(ModuleState.DEGRADED, status.oins.single { it.oin == A.value }.status)
        assertEquals(ModuleState.UP, status.oins.single { it.oin == B.value }.status)
    }

    @Test
    fun `de module is DEGRADED als alle tenants met verkeer gestoord zijn`() {
        registry.recordFailure(A, "zaken", "zakenapi", Oorzaak.UNREACHABLE)
        registry.recordFailure(B, "zaken", "zakenapi", Oorzaak.UNREACHABLE)

        assertEquals(ModuleState.DEGRADED, registry.snapshot().single().status)
    }
}