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

class ConfiguratieReferentieRegelsProofTest {
    private val base = "nl.nlportal.architecture.fixtures"
    private val regels = ConfiguratieReferentieRegels("$base.refvio.referentie..", arrayOf("$base.refvio.app.."))

    private fun violating() = ClassFileImporter().importPackages("$base.refvio")

    private fun clean() = ClassFileImporter().importPackages("$base.refclean")

    @Test
    fun `a feature class that uses the reference module fails the rule`() {
        assertThatThrownBy { regels.geenRuntimeafhankelijkheid().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("Feature")
            .satisfies({ assertThat(it.message).doesNotContain("Tooling") })
    }

    @Test
    fun `the reference module itself and the exempt tooling package may use it`() {
        val tooling = ClassFileImporter().importPackages("$base.refvio.referentie", "$base.refvio.app")

        regels.geenRuntimeafhankelijkheid().check(tooling)
    }

    @Test
    fun `a module that does not use the reference module passes`() {
        regels.geenRuntimeafhankelijkheid().check(clean())
    }
}