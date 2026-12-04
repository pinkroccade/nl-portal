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
package nl.nlportal.core.tenancy

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.core.env.SystemEnvironmentPropertySource
import org.springframework.mock.env.MockEnvironment

/** Seam: `controleer` weigert de oude module-schakelaars `nl-portal.config.<module>.enabled` (#162) en verwijst naar de permission-flag. */
class VervallenSchakelaarsTest {
    @Test
    fun `zonder oude schakelaars slaagt de controle`() {
        VervallenSchakelaars.controleer(MockEnvironment().withProperty("nl-portal.config.kvk.properties.url", "x").withProperty("nl-portal.support.ping-endpoint.enabled", "true"))
    }

    @Test
    fun `een oude schakelaar weigert met de oude sleutel en de permission-flag`() {
        val fout = assertThrows<IllegalStateException> { VervallenSchakelaars.controleer(MockEnvironment().withProperty("nl-portal.config.kvk.enabled", "true")) }

        assertThat(fout.message).contains("nl-portal.config.kvk.enabled", "permission.kvk.enabled")
    }

    @Test
    fun `de melding noemt de echte flag of zegt dat er geen vervanger is`() {
        val zaken = assertThrows<IllegalStateException> { VervallenSchakelaars.controleer(MockEnvironment().withProperty("nl-portal.config.zakenapi.enabled", "true")) }
        val objecten = assertThrows<IllegalStateException> { VervallenSchakelaars.controleer(MockEnvironment().withProperty("nl-portal.config.objectenapi.enabled", "true")) }

        assertThat(zaken.message).contains("permission.zaken.enabled")
        assertThat(objecten.message).contains("geen vervanger").doesNotContain("permission.objectenapi")
    }

    @Test
    fun `ook een schakelaar die op false staat weigert`() {
        assertThrows<IllegalStateException> { VervallenSchakelaars.controleer(MockEnvironment().withProperty("nl-portal.config.zakenapi.enabled", "false")) }
    }

    @Test
    fun `een oude schakelaar met koppelteken of cijfer in de naam weigert`() {
        assertThrows<IllegalStateException> { VervallenSchakelaars.controleer(MockEnvironment().withProperty("nl-portal.config.haalcentraal-brp.enabled", "true")) }
        assertThrows<IllegalStateException> { VervallenSchakelaars.controleer(MockEnvironment().withProperty("nl-portal.config.openklant2.enabled", "true")) }
    }

    @Test
    fun `de omgevingsvariabele-schrijfwijze telt ook`() {
        val environment = MockEnvironment()
        environment.propertySources.addFirst(SystemEnvironmentPropertySource("systemEnvironment", mapOf("NLPORTAL_CONFIG_DOCUMENTENAPIS_ENABLED" to "true")))

        val fout = assertThrows<IllegalStateException> { VervallenSchakelaars.controleer(environment) }

        assertThat(fout.message).contains("permission.documentenapis.enabled")
    }

    @Test
    fun `de virusscan blijft een opstartinstelling`() {
        VervallenSchakelaars.controleer(MockEnvironment().withProperty("nl-portal.config.virusscan.clamav.enabled", "true"))
    }
}