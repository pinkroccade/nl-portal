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
package nl.nlportal.openproduct.tenant

import nl.nlportal.core.tenancy.ModuleContext
import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.ServiceLoader

class OpenProductTenantConfiguratieTest {
    private val spi = OpenProductTenantConfiguratie()

    @Test
    fun `de SPI is geregistreerd onder de naam openproduct`() {
        val namen = ServiceLoader.load(TenantModuleConfiguratie::class.java).map { it.naam }

        assertThat(namen).contains("openproduct")
    }

    @Test
    fun `modules openproduct met de koppelingen voor producten en producttypen is geldig, de DMN-koppeling is optioneel`() {
        val context = ModuleContext(koppelingen = setOf("openproduct", "openproduct-producttypen"))

        assertThat(spi.valideer(OpenProductConfiguratie(), context)).isEmpty()
    }

    @Test
    fun `modules openproduct zonder een van de koppelingen wordt geweigerd zonder een waarde te noemen`() {
        val config = OpenProductConfiguratie(prefillObjectTypeUrl = "http://geheim.example/objecttype")

        val overtredingen = spi.valideer(config, ModuleContext(koppelingen = setOf("openproduct")))

        assertThat(overtredingen).hasSize(1)
        assertThat(overtredingen.single().bericht).contains("openproduct-producttypen").doesNotContain("geheim.example")
        assertThat(spi.valideer(config, ModuleContext(koppelingen = setOf("zakenapi")))).hasSize(2)
    }
}