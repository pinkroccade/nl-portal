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
package nl.nlportal.architecture

import com.tngtech.archunit.core.importer.ClassFileImporter
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** Bewijst dat elke faalbeleidsregel een overtreding vangt, een nette klasse laat staan en dat de ratchet klopt. */
class FaalbeleidRegelsProofTest {
    private val base = "nl.nlportal.architecture.fixtures"
    private val koppeling = arrayOf("$base.faalclean.koppeling..")
    private val regels = FaalbeleidRegels(koppelingPackages = koppeling)

    private fun violating() = ClassFileImporter().importPackages("$base.faalvio")

    private fun clean() = ClassFileImporter().importPackages("$base.faalclean")

    @Test
    fun `the catch rule fails on a class that catches a KoppelingException`() {
        assertThatThrownBy { regels.noCatchOfKoppelingException().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("VangtKoppelingFout")
            .hasMessageContaining("OpDeRatchet")
    }

    @Test
    fun `the catch rule passes for clean classes and for the koppeling package itself`() {
        regels.noCatchOfKoppelingException().check(clean())
    }

    @Test
    fun `a class on the catch ratchet is exempt`() {
        val ratchet = FaalbeleidRegels(koppelingPackages = koppeling, catchRatchet = listOf("$base.faalvio.service.VangtKoppelingFout", "$base.faalvio.service.OpDeRatchet"))

        ratchet.noCatchOfKoppelingException().check(violating())
    }

    @Test
    fun `the status rule fails on a service that uses ResponseStatusException`() {
        assertThatThrownBy { regels.noResponseStatusExceptionInServices().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("GooitStatus")
            .hasMessageContaining("OpDeRatchet")
    }

    @Test
    fun `the status rule also fails on a client that uses ResponseStatusException`() {
        assertThatThrownBy { regels.noResponseStatusExceptionInServices().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("GooitStatusInClient")
    }

    @Test
    fun `the status rule passes for a client that throws a domain error`() {
        regels.noResponseStatusExceptionInServices().check(clean())
    }

    @Test
    fun `the status rule passes for a service that throws a domain error`() {
        regels.noResponseStatusExceptionInServices().check(clean())
    }

    @Test
    fun `a class on the status ratchet is exempt`() {
        val ratchet = FaalbeleidRegels(koppelingPackages = koppeling, statusRatchet = listOf("$base.faalvio.service.GooitStatus", "$base.faalvio.service.OpDeRatchet", "$base.faalvio.client.GooitStatusInClient"))

        ratchet.noResponseStatusExceptionInServices().check(violating())
    }

    @Test
    fun `the enum rule fails on a class and an object that implement BekendeFout`() {
        assertThatThrownBy { regels.alleenEnumsImplementerenBekendeFout().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("OpenFout")
            .hasMessageContaining("LosFout")
    }

    @Test
    fun `the enum rule passes for an enum that implements BekendeFout`() {
        regels.alleenEnumsImplementerenBekendeFout().check(clean())
    }

    @Test
    fun `the interface BekendeFout itself is left out of the enum rule`() {
        val metInterface = ClassFileImporter().importPackages("$base.faalclean", "nl.nlportal.core.fout")

        regels.alleenEnumsImplementerenBekendeFout().check(metInterface)
    }

    @Test
    fun `an entry without a violation or without a class is reported as stale`() {
        val ratchet =
            FaalbeleidRegels(
                koppelingPackages = koppeling,
                catchRatchet = listOf("$base.faalvio.service.VangtKoppelingFout", "$base.faalclean.service.Schoon", "$base.bestaat.niet.Meer"),
                statusRatchet = listOf("$base.faalvio.service.GooitStatus", "$base.faalclean.service.Schoon"),
            )
        val alles = ClassFileImporter().importPackages("$base.faalvio", "$base.faalclean")

        assertThat(ratchet.verouderd(alles))
            .containsExactlyInAnyOrder("catch: $base.faalclean.service.Schoon", "catch: $base.bestaat.niet.Meer", "status: $base.faalclean.service.Schoon")
    }
}