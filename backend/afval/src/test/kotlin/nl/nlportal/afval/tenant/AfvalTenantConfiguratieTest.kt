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
package nl.nlportal.afval.tenant

import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.ServiceLoader

internal class AfvalTenantConfiguratieTest {
    private val spi = AfvalTenantConfiguratie()

    @Test
    fun `de SPI is geregistreerd onder de naam afval`() {
        val namen = ServiceLoader.load(TenantModuleConfiguratie::class.java).map { it.naam }

        assertThat(namen).contains("afval")
        assertThat(spi.naam).isEqualTo("afval")
        assertThat(spi.klasse).isEqualTo(AfvalConfiguratie::class)
    }

    @Test
    fun `afval vraagt om een gemeentecode zodra de tenant de koppeling afval of een afvalblok heeft`() {
        assertThat(spi.vereistGemeentecode(setOf("brp", "afval"), null)).isTrue
        assertThat(spi.vereistGemeentecode(emptySet(), AfvalConfiguratie())).isTrue
        assertThat(spi.vereistGemeentecode(setOf("afval"), AfvalConfiguratie())).isTrue
    }

    @Test
    fun `afval vraagt niet om een gemeentecode voor een tenant zonder afval`() {
        assertThat(spi.vereistGemeentecode(setOf("brp", "zaken"), null)).isFalse
        assertThat(spi.vereistGemeentecode(emptySet(), null)).isFalse
    }

    @Test
    fun `zonder contactUrl is de configuratie geldig`() {
        assertThat(spi.valideer(AfvalConfiguratie())).isEmpty()
        assertThat(spi.valideer(AfvalConfiguratie(contactUrl = null))).isEmpty()
    }

    @Test
    fun `een absolute https-URL met host is geldig`() {
        assertThat(spi.valideer(AfvalConfiguratie("https://www.example.nl/contact"))).isEmpty()
        assertThat(spi.valideer(AfvalConfiguratie("https://example.nl"))).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(
        strings =
            [
                "http://www.example.nl/contact",
                "/contact",
                "javascript:alert(1)",
                "https:///contact",
                "https:www.example.nl/contact",
                "https://gebruiker:wachtwoord@www.example.nl/contact",
                "https://@www.example.nl/contact",
                "",
            ],
    )
    fun `een contactUrl die geen absolute https-URL met host en zonder userinfo is geeft één overtreding zonder de waarde te noemen`(url: String) {
        val overtredingen = spi.valideer(AfvalConfiguratie(url))

        assertThat(overtredingen).hasSize(1)
        assertThat(overtredingen.single().pad).isEqualTo("contactUrl")
        assertThat(overtredingen.single().bericht).doesNotContain(url.ifEmpty { "\u0000" })
    }
}