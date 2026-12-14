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
import nl.nlportal.core.modulestatus.Oorzaak
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.testing.TestTenants
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ModuleGezondheidUitRegisterTest {
    private val registry = ModuleStatusRegistry()
    private val gezondheid = ModuleGezondheid.uitRegister { registry }

    @Test
    fun `zonder verkeer of na een succes is de module up`() {
        assertThat(gezondheid.status("zaken", TestTenants.BOSRAND)).isEqualTo(ModuleGezondheidStatus.UP)

        registry.recordSuccess(TestTenants.BOSRAND, "zaken", "zakenapi")

        assertThat(gezondheid.status("zaken", TestTenants.BOSRAND)).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `een onbereikbare API maakt de module degraded voor die tenant en niet voor de andere`() {
        registry.recordFailure(TestTenants.BOSRAND, "zaken", "zakenapi", Oorzaak.UNREACHABLE)

        assertThat(gezondheid.status("zaken", TestTenants.BOSRAND)).isEqualTo(ModuleGezondheidStatus.DEGRADED)
        assertThat(gezondheid.status("zaken", TestTenants.WIJDE_VELD)).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `een bron die de toegang weigert maakt de module degraded, een module zonder aanroep blijft up`() {
        registry.recordFailure(TestTenants.BOSRAND, "zaken", "zakenapi", Oorzaak.TOEGANG_GEWEIGERD)

        assertThat(gezondheid.status("zaken", TestTenants.BOSRAND)).isEqualTo(ModuleGezondheidStatus.DEGRADED)
        assertThat(gezondheid.status("kvk", TestTenants.BOSRAND)).isEqualTo(ModuleGezondheidStatus.UP)
    }
}
/**
 * Karakterisering van de gezondheid vóór #1175: wat `uitRegister` leverde per modulenaam. Het register legt de stand vast onder de
 * bron-api (`zakenapi`, `documenten-api`), de frontend vraagt op de modulenaam van de gate (`zaken`, `documentenapis`).
 */
class ModuleGezondheidKarakteriseringTest {
    private val registry = ModuleStatusRegistry()
    private val gezondheid = ModuleGezondheid.uitRegister { registry }

    @Test
    fun `een storing onder de bron-api is niet zichtbaar op de frontendmodule`() {
        registry.recordFailure(TestTenants.BOSRAND, "zakenapi", "zakenapi", Oorzaak.UNREACHABLE)
        registry.recordFailure(TestTenants.BOSRAND, "documenten-api", "documenten", Oorzaak.UNREACHABLE)

        assertThat(gezondheid.status("zaken", TestTenants.BOSRAND)).isEqualTo(ModuleGezondheidStatus.UP)
        assertThat(gezondheid.status("documentenapis", TestTenants.BOSRAND)).isEqualTo(ModuleGezondheidStatus.UP)
    }

    @Test
    fun `NOT_CONFIGURED leest als up`() {
        registry.recordFailure(TestTenants.BOSRAND, "zaken", "zakenapi", Oorzaak.NOT_CONFIGURED)

        assertThat(gezondheid.status("zaken", TestTenants.BOSRAND)).isEqualTo(ModuleGezondheidStatus.UP)
    }
}
