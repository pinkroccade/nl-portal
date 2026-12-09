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

/**
 * Bewijst dat de regel voor bekende fouten een gewone klasse en een object afwijst en een enum laat staan, ook als een
 * enumitem een eigen body heeft. De fixtures implementeren een eigen fixture-interface in plaats van het echte type
 * `BekendeFout`; de regel krijgt de naam van die interface mee.
 */
class BekendeFoutRegelsProofTest {
    private val base = "nl.nlportal.architecture.fixtures"
    private val rules = BekendeFoutRegels(bekendeFout = "$base.foutclean.FixtureFout")

    private fun alles() = ClassFileImporter().importPackages("$base.foutvio", "$base.foutclean")

    private fun schoon() = ClassFileImporter().importPackages("$base.foutclean")

    @Test
    fun `a plain class and an object implementing the interface are rejected`() {
        assertThatThrownBy { rules.alleenEnumsImplementerenBekendeFout().check(alles()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("GewoneFout")
            .hasMessageContaining("FoutObject")
    }

    @Test
    fun `an enum implementing the interface passes`() {
        rules.alleenEnumsImplementerenBekendeFout().check(schoon())
    }

    @Test
    fun `an enum item with its own body is not reported as a violation`() {
        // De compiler maakt van een item met body een anonieme subklasse zonder de enumvlag; zonder die subklasse bewijst deze test niets.
        assertThat(schoon()).anyMatch { it.name == "$base.foutclean.SchoneFoutMetBody\$EEN" && !it.isEnum }

        rules.alleenEnumsImplementerenBekendeFout().check(schoon())
    }

    @Test
    fun `the rule fails when no class implements the interface`() {
        val zonderImplementeerders = BekendeFoutRegels(bekendeFout = "$base.foutclean.BestaatNiet")

        assertThatThrownBy { zonderImplementeerders.alleenEnumsImplementerenBekendeFout().check(alles()) }.isInstanceOf(AssertionError::class.java)
    }
}