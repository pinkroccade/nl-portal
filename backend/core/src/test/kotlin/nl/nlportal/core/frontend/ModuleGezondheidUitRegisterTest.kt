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
package nl.nlportal.core.frontend

import nl.nlportal.core.frontend.domain.ModuleGezondheidStatus
import nl.nlportal.core.frontend.service.ModuleGezondheid
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.modulestatus.Oorzaak
import nl.nlportal.core.testing.TestTenants
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * De gezondheid van een frontendmodule uit de stand van zijn bronnen (#1175). Het register legt de stand vast onder de bron
 * (`zakenapi`, `documenten-api`, `openproduct`), de gate en de frontend kennen de modulenaam (`zaken`, `documentenapis`); de
 * koppeling ertussen is [ModuleFlag.bronnen]. De opstelling spiegelt de echte modules.
 */
class ModuleGezondheidUitRegisterTest {
    private val registry = ModuleStatusRegistry()
    private val modules =
        listOf(
            ModuleFlag("zaken", bronnen = setOf("zakenapi", "catalogiapi", "objectenapi")),
            ModuleFlag("documentenapis", bronnen = setOf("documenten-api")),
            ModuleFlag("openproduct", bronnen = setOf("openproduct")),
            ModuleFlag("zonderbronnen"),
            ModuleFlag("kvk", koppelingen = setOf("kvk"), bronnen = setOf("kvk")),
        )
    private val gezondheid = ModuleGezondheid.uitRegister({ modules }) { registry }

    private fun status(module: String) = gezondheid.status(module, TestTenants.BOSRAND)

    @Test
    fun `zonder aanroep of na een succes is de module up`() {
        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.UP)

        registry.recordSuccess(TestTenants.BOSRAND, "zakenapi", "zakenapi")

        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `een storing in de zaken-api maakt de zakenmodule degraded voor die tenant en niet voor de andere`() {
        registry.recordFailure(TestTenants.BOSRAND, "zakenapi", "zakenapi", Oorzaak.UNREACHABLE)

        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.DEGRADED)
        assertThat(gezondheid.status("zaken", TestTenants.WIJDE_VELD)).isEqualTo(ModuleGezondheidStatus.UP)
        assertThat(status("documentenapis")).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `een storing in de documenten-api maakt de documentenmodule degraded, ook onder een eigen api-naam`() {
        registry.recordFailure(TestTenants.BOSRAND, "documenten-api", "zaakdocumenten", Oorzaak.UNREACHABLE)

        assertThat(status("documentenapis")).isEqualTo(ModuleGezondheidStatus.DEGRADED)
        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `een bron die de toegang weigert maakt de module degraded`() {
        registry.recordFailure(TestTenants.BOSRAND, "zakenapi", "zakenapi", Oorzaak.TOEGANG_GEWEIGERD)

        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.DEGRADED)
    }

    @Test
    fun `een module is degraded zodra een van zijn bronnen faalt`() {
        registry.recordSuccess(TestTenants.BOSRAND, "zakenapi", "zakenapi")
        registry.recordFailure(TestTenants.BOSRAND, "objectenapi", "objectenapi", Oorzaak.UNREACHABLE)

        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.DEGRADED)
    }

    @Test
    fun `bij openproduct met drie api's telt een falende api`() {
        registry.recordSuccess(TestTenants.BOSRAND, "openproduct", "openproduct")
        registry.recordSuccess(TestTenants.BOSRAND, "openproduct", "openproduct-producttypen")
        registry.recordFailure(TestTenants.BOSRAND, "openproduct", "openproduct-dmn", Oorzaak.UNREACHABLE)

        assertThat(status("openproduct")).isEqualTo(ModuleGezondheidStatus.DEGRADED)
    }

    @Test
    fun `een herstelde api maakt de module weer up`() {
        registry.recordFailure(TestTenants.BOSRAND, "zakenapi", "zakenapi", Oorzaak.UNREACHABLE)
        registry.recordSuccess(TestTenants.BOSRAND, "zakenapi", "zakenapi")

        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `NOT_CONFIGURED leest als up, ook naast een gezonde bron`() {
        registry.recordFailure(TestTenants.BOSRAND, "catalogiapi", "catalogiapi", Oorzaak.NOT_CONFIGURED)
        registry.recordSuccess(TestTenants.BOSRAND, "zakenapi", "zakenapi")

        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `een storing blijft zichtbaar naast een niet geconfigureerde api van dezelfde bron`() {
        registry.recordFailure(TestTenants.BOSRAND, "openproduct", "openproduct-dmn", Oorzaak.NOT_CONFIGURED)
        registry.recordFailure(TestTenants.BOSRAND, "openproduct", "openproduct", Oorzaak.UNREACHABLE)

        assertThat(status("openproduct")).isEqualTo(ModuleGezondheidStatus.DEGRADED)
    }

    @Test
    fun `een storing onder de naam van een andere module of van een module zonder bronnen raakt de module niet`() {
        registry.recordFailure(TestTenants.BOSRAND, "kvk", "kvk", Oorzaak.UNREACHABLE)

        assertThat(status("zaken")).isEqualTo(ModuleGezondheidStatus.UP)
        assertThat(status("zonderbronnen")).isEqualTo(ModuleGezondheidStatus.UP)
        assertThat(status("onbekend")).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `drie mislukte controles maken de module degraded en een succes herstelt, per tenant`() {
        repeat(3) { registry.recordControle(TestTenants.BOSRAND, "kvk", Oorzaak.UNREACHABLE) }

        assertThat(status("kvk")).isEqualTo(ModuleGezondheidStatus.DEGRADED)
        assertThat(gezondheid.status("kvk", TestTenants.WIJDE_VELD)).isEqualTo(ModuleGezondheidStatus.UP)

        registry.recordControle(TestTenants.BOSRAND, "kvk", null)

        assertThat(status("kvk")).isEqualTo(ModuleGezondheidStatus.UP)
    }
}