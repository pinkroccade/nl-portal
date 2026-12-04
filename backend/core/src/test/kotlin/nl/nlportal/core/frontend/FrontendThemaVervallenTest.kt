/*
 * Copyright 2015-2025 Den Haag, Ritense, the Netherlands.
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

import nl.nlportal.core.autoconfiguration.CoreAutoConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.core.env.SystemEnvironmentPropertySource
import org.springframework.mock.env.MockEnvironment

/** Seam: de vervallen registratie van de runtimebrede `nl-portal.frontend.theme`; een oude configuratie weigert het opstarten en verwijst naar het tenantbestand. */
class FrontendThemaVervallenTest {
    private val vervallen = CoreAutoConfiguration().frontendThemaVervallenProperties()

    @Test
    fun `de oude themaproperty weigert met een verwijzing naar het tenantbestand maar zonder waarde`() {
        val environment = MockEnvironment().withProperty("nl-portal.frontend.theme.logo", "geheimlogo")

        val fout = assertThrows<IllegalStateException> { vervallen.controleer(environment) }

        assertThat(fout.message).contains("'nl-portal.frontend.theme'", "tenantbestand", "thema")
        assertThat(fout.message).doesNotContain("geheimlogo")
    }

    @Test
    fun `de oude omgevingsvariabele weigert ook`() {
        val environment = MockEnvironment()
        environment.propertySources.addFirst(SystemEnvironmentPropertySource("systemEnvironment", mapOf("NLPORTAL_FRONTEND_THEME_STYLE" to "x")))

        assertThrows<IllegalStateException> { vervallen.controleer(environment) }
    }

    @Test
    fun `de overige frontend-properties blijven toegestaan`() {
        vervallen.controleer(MockEnvironment().withProperty("nl-portal.frontend.properties.theme-class", "test"))
    }
}
