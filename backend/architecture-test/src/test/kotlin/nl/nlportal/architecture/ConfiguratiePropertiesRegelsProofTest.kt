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

class ConfiguratiePropertiesRegelsProofTest {
    private val base = "nl.nlportal.architecture.fixtures"
    private val vrijgesteld = arrayOf("$base.configvio.core..")
    private val toegestaan = Vermelding("$base.configvio.feature.ToegestaneConfig", "cel-infrastructuur", "#866")

    private fun regels(vararg vermeldingen: Vermelding) = ConfiguratiePropertiesRegels(vrijgesteld, vermeldingen.toList())

    private fun violating() = ClassFileImporter().importPackages("$base.configvio")

    private fun clean() = ClassFileImporter().importPackages("$base.configclean")

    @Test
    fun `a new runtime-wide configuration class in a feature module fails the rule`() {
        assertThatThrownBy { regels().geenRuntimebredeConfiguratie().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("NieuweRuntimebredeConfig")
            .hasMessageContaining("ToegestaneConfig")
    }

    @Test
    fun `a class on the allowlist passes while an unlisted one still fails`() {
        assertThatThrownBy { regels(toegestaan).geenRuntimebredeConfiguratie().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("NieuweRuntimebredeConfig")
            .satisfies({ assertThat(it.message).doesNotContain("ToegestaneConfig") })
    }

    @Test
    fun `the exempt core package may hold configuration classes`() {
        assertThatThrownBy { regels(toegestaan).geenRuntimebredeConfiguratie().check(violating()) }
            .satisfies({ assertThat(it.message).doesNotContain("KernConfig") })
    }

    @Test
    fun `a module without configuration classes passes`() {
        regels().geenRuntimebredeConfiguratie().check(clean())
    }

    @Test
    fun `an allowlist entry whose class is gone or lost the annotation is reported as stale`() {
        val verwijderd = Vermelding("$base.configvio.feature.BestaatNietMeer", "reden", "#1")
        val zonderAnnotatie = Vermelding("$base.configvio.feature.NietMeerGeconfigureerd", "reden", "#2")
        val inKern = Vermelding("$base.configvio.core.KernConfig", "reden", "#3")

        val verouderd = regels(toegestaan, verwijderd, zonderAnnotatie, inKern).verouderdeVermeldingen(violating())

        assertThat(verouderd.map { it.klasse }).containsExactly(verwijderd.klasse, zonderAnnotatie.klasse, inKern.klasse)
    }

    @Test
    fun `an entry without reason or ticket is refused`() {
        assertThatThrownBy { Vermelding("a.B", " ", "#1") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { Vermelding("a.B", "reden", "") }.isInstanceOf(IllegalArgumentException::class.java)
    }
}