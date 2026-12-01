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
package nl.nlportal.openklant.autoconfigure

import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.tenancy.NietGemigreerdeModule
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.VervallenProperties
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.openklant.client.OpenKlant2KlantinteractiesClient
import nl.nlportal.openklant.openKlantGeheimen
import nl.nlportal.openklant.openKlantTestTenant
import nl.nlportal.openklant.service.OpenKlant2Service
import nl.nlportal.openklant.tenant.OpenKlantConfiguratie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource

internal class OpenKlantAutoConfigurationTest {
    private val schakelaar = "nl-portal.config.openklant2.enabled=true"

    private val basis =
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OpenKlantAutoConfiguration::class.java, OpenKlantGraphqlAutoConfiguration::class.java))
            .withUserConfiguration(AfhankelijkhedenConfiguration::class.java)

    private val metKoppeling = basis.withBean(TenantDirectory::class.java, { TestTenants.directory(openKlantTestTenant(URL)) })
    private val zonderConfiguratie = basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant()) })
    private val zonderKoppeling =
        basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant(modules = mapOf("openklant" to OpenKlantConfiguratie()))) })

    @Test
    fun `client en service zijn beschikbaar`() {
        metKoppeling.withPropertyValues(schakelaar).run { context ->
            assertThat(context).hasSingleBean(OpenKlant2KlantinteractiesClient::class.java)
            assertThat(context).hasSingleBean(OpenKlant2Service::class.java)
        }
    }

    @Test
    fun `de module is gemigreerd en registreert geen NietGemigreerdeModule meer`() {
        metKoppeling.withPropertyValues(schakelaar).run { context -> assertThat(context).doesNotHaveBean(NietGemigreerdeModule::class.java) }
    }

    @Test
    fun `de oude properties zijn vervallen, in yml-schrijfwijze en als omgevingsvariabele`() {
        metKoppeling.withPropertyValues(schakelaar).run { context ->
            val vervallen = context.getBean(VervallenProperties::class.java)
            assertThat(vervallen.prefix).isEqualTo("nl-portal.config.openklant2.properties")
            listOf(
                mapOf("nl-portal.config.openklant2.properties.token" to "x"),
                mapOf("nl-portal.config.openklant2.properties.klantinteracties-api-url" to "http://oud"),
                mapOf("NLPORTAL_CONFIG_OPENKLANT2_PROPERTIES_TOKEN" to "x"),
                mapOf("NLPORTAL_CONFIG_OPENKLANT2_PROPERTIES_KLANTINTERACTIESAPIURL" to "http://oud"),
            ).forEach { oud ->
                val omgeving = StandardEnvironment().apply { propertySources.addFirst(bron(oud)) }
                val fout = assertThrows<IllegalStateException>(oud.keys.first()) { vervallen.controleer(omgeving) }
                assertThat(fout.message).contains("modules.openklant").doesNotContain("http://oud")
            }
            val schakelaarAlleen = StandardEnvironment().apply { propertySources.addFirst(MapPropertySource("nieuw", mapOf("nl-portal.config.openklant2.enabled" to "true"))) }
            vervallen.controleer(schakelaarAlleen)
        }
    }

    @Test
    fun `aan zonder een tenant met modules openklant weigert het opstarten`() {
        zonderConfiguratie.withPropertyValues(schakelaar).run { context ->
            assertThat(context).hasFailed()
            assertThat(melding(context.startupFailure)).contains("modules.openklant", "nl-portal.config.openklant2.enabled")
        }
    }

    @Test
    fun `een tenant met modules openklant zonder de koppeling openklant weigert het opstarten`() {
        zonderKoppeling.withPropertyValues(schakelaar).run { context ->
            assertThat(context).hasFailed()
            assertThat(melding(context.startupFailure)).contains("koppelingen.openklant", TestTenants.BOSRAND.value)
        }
    }

    @Test
    fun `uit zonder tenantconfiguratie start gewoon`() {
        zonderConfiguratie.run { context -> assertThat(context).hasNotFailed() }
    }

    private fun melding(fout: Throwable?) = generateSequence(fout) { it.cause }.map { it.message }.joinToString()

    private fun bron(waarden: Map<String, String>) =
        if (waarden.keys.all { it == it.uppercase() }) {
            SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, waarden.toMutableMap<String, Any>())
        } else {
            MapPropertySource("oud", waarden)
        }

    @Configuration
    internal class AfhankelijkhedenConfiguration {
        @Bean
        fun koppelingRegister(): KoppelingRegister {
            val tenant = openKlantTestTenant(URL)
            return TestTenants.register(tenant, geheimen = openKlantGeheimen(tenant))
        }
    }

    private companion object {
        const val URL = "http://openklant.example/klantinteracties/api/v1"
    }
}