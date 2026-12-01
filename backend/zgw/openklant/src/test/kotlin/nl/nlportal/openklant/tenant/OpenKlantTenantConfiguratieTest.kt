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
package nl.nlportal.openklant.tenant

import nl.nlportal.core.tenancy.ModuleContext
import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.ServiceLoader

class OpenKlantTenantConfiguratieTest {
    private val spi = OpenKlantTenantConfiguratie()

    @Test
    fun `de SPI is geregistreerd onder de naam openklant`() {
        val namen = ServiceLoader.load(TenantModuleConfiguratie::class.java).map { it.naam }

        assertThat(namen).contains("openklant")
    }

    @Test
    fun `modules openklant met de koppeling openklant is geldig`() {
        assertThat(spi.valideer(OpenKlantConfiguratie(), ModuleContext(koppelingen = setOf("openklant")))).isEmpty()
    }

    @Test
    fun `modules openklant zonder de koppeling openklant wordt geweigerd zonder een waarde te noemen`() {
        val config = OpenKlantConfiguratie(digitaleAdressenReferentie = "geheime-referentie")

        val overtredingen = spi.valideer(config, ModuleContext(koppelingen = setOf("zakenapi")))

        assertThat(overtredingen).hasSize(1)
        assertThat(overtredingen.single().bericht).contains("openklant").doesNotContain("geheime-referentie")
    }
}