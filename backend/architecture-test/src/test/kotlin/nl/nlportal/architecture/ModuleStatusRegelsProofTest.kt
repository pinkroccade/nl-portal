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

/** Bewijst dat de modulestatusregel een overtreding vangt, core en een lezer laat staan en dat de ratchet klopt. */
class ModuleStatusRegelsProofTest {
    private val base = "nl.nlportal.architecture.fixtures"
    private val regels = ModuleStatusRegels(corePackages = arrayOf("$base.statusclean.core.."))

    private fun violating() = ClassFileImporter().importPackages("$base.statusvio")

    private fun clean() = ClassFileImporter().importPackages("$base.statusclean")

    @Test
    fun `the rule fails on a class that records a success or a failure outside core`() {
        assertThatThrownBy { regels.alleenCoreLegtStatusVast().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("LegtSuccesVast")
            .hasMessageContaining("LegtFoutVast")
    }

    @Test
    fun `the rule passes for core and for a class that only reads the status`() {
        regels.alleenCoreLegtStatusVast().check(clean())
    }

    @Test
    fun `a class on the ratchet list is exempt`() {
        val ratchet = ModuleStatusRegels(corePackages = arrayOf("$base.statusclean.core.."), ratchet = listOf("$base.statusvio.LegtSuccesVast", "$base.statusvio.LegtFoutVast", "$base.statusvio.OpDeRatchet"))

        ratchet.alleenCoreLegtStatusVast().check(violating())
    }

    @Test
    fun `an entry without a violation or without a class is reported as stale`() {
        val ratchet = ModuleStatusRegels(corePackages = arrayOf("$base.statusclean.core.."), ratchet = listOf("$base.statusvio.LegtSuccesVast", "$base.statusclean.Schoon", "$base.bestaat.niet.Meer"))
        val alles = ClassFileImporter().importPackages("$base.statusvio", "$base.statusclean")

        assertThat(ratchet.verouderd(alles)).containsExactlyInAnyOrder("$base.statusclean.Schoon", "$base.bestaat.niet.Meer")
    }
}