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
package nl.nlportal.core.modulegate

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.boot.test.context.runner.ApplicationContextRunner

/** Een `ModuleFlag` zonder bronnen leest in de frontend als `up`, ook bij een storing (#1175, #1189): het opstarten weigert dat, tenzij de module het uitdrukkelijk zegt. */
class ModuleFlagControleTest {
    @Test
    fun `a flag with sources passes`() {
        ModuleFlagControle.controleer(listOf(ModuleFlag("zaken", bronnen = setOf("zakenapi"))))
    }

    @Test
    fun `a flag that declares it has no sources passes`() {
        ModuleFlagControle.controleer(listOf(ModuleFlag("intern", zonderBronnen = true)))
    }

    @Test
    fun `a flag without sources and without the explicit declaration fails with the module name`() {
        val fout = assertThrows<IllegalStateException> { ModuleFlagControle.controleer(listOf(ModuleFlag("zaken", bronnen = setOf("zakenapi")), ModuleFlag("nieuw"))) }

        assertThat(fout.message).contains("'nieuw'").contains("bronnen").contains("zonderBronnen")
        assertThat(fout.message).doesNotContain("'zaken'")
    }

    @Test
    fun `a flag that names sources and declares it has none is contradictory`() {
        val fout = assertThrows<IllegalStateException> { ModuleFlagControle.controleer(listOf(ModuleFlag("raar", bronnen = setOf("raar"), zonderBronnen = true))) }

        assertThat(fout.message).contains("'raar'")
    }

    @Test
    fun `all offending modules are named in one message`() {
        val fout = assertThrows<IllegalStateException> { ModuleFlagControle.controleer(listOf(ModuleFlag("een"), ModuleFlag("twee"))) }

        assertThat(fout.message).contains("'een'").contains("'twee'")
    }

    @Test
    fun `the application context does not start with a flag without sources`() {
        ApplicationContextRunner()
            .withBean(ModuleFlag::class.java, { ModuleFlag("nieuw") })
            .withBean(ModuleFlagControle::class.java)
            .run { context ->
                assertThat(context).hasFailed()
                assertThat(context.startupFailure).hasStackTraceContaining("ModuleFlag 'nieuw'")
            }
    }

    @Test
    fun `the application context starts when every flag has sources`() {
        ApplicationContextRunner()
            .withBean(ModuleFlag::class.java, { ModuleFlag("zaken", bronnen = setOf("zakenapi")) })
            .withBean(ModuleFlagControle::class.java)
            .run { context -> assertThat(context).hasNotFailed() }
    }
}