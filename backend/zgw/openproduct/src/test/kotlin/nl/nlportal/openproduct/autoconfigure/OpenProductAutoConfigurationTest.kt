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
package nl.nlportal.openproduct.autoconfigure

import nl.nlportal.commonground.authentication.AuthenticationMachtigingsDienstService
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.VervallenProperties
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.OpenProductDmnClient
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.openProductGeheimen
import nl.nlportal.openproduct.openProductTestTenant
import nl.nlportal.openproduct.service.OpenProductService
import nl.nlportal.openproduct.tenant.OpenProductConfiguratie
import nl.nlportal.zakenapi.service.ZakenApiService
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.taak.service.TaakService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource

internal class OpenProductAutoConfigurationTest {
    private val schakelaars =
        arrayOf(
            "nl-portal.config.openproduct.enabled=true",
            "nl-portal.config.objectenapi.enabled=true",
            "nl-portal.config.taak.enabled=true",
            "nl-portal.config.zakenapi.enabled=true",
            "nl-portal.config.documentenapis.enabled=true",
        )

    private val basis =
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OpenProductAutoConfiguration::class.java))
            .withUserConfiguration(AfhankelijkhedenConfiguration::class.java)

    private val metKoppeling = basis.withBean(TenantDirectory::class.java, { TestTenants.directory(openProductTestTenant(URL)) })
    private val zonderConfiguratie = basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant()) })
    private val zonderKoppeling =
        basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant(modules = mapOf("openproduct" to OpenProductConfiguratie()))) })

    @Test
    fun `clients en services zijn beschikbaar`() {
        metKoppeling.withPropertyValues(*schakelaars).run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).hasSingleBean(OpenProductClient::class.java)
            assertThat(context).hasSingleBean(OpenProductTypeClient::class.java)
            assertThat(context).hasSingleBean(OpenProductDmnClient::class.java)
            assertThat(context).hasSingleBean(OpenProductService::class.java)
        }
    }

    @Test
    fun `de oude properties zijn vervallen, in yml-schrijfwijze en als omgevingsvariabele`() {
        metKoppeling.withPropertyValues(*schakelaars).run { context ->
            val vervallen = context.getBean(VervallenProperties::class.java)
            assertThat(vervallen.prefix).isEqualTo("nl-portal.config.openproduct.properties")
            listOf(
                mapOf("nl-portal.config.openproduct.properties.token" to "x"),
                mapOf("nl-portal.config.openproduct.properties.product-api-url" to "http://oud"),
                mapOf("nl-portal.config.openproduct.properties.dmn.secret" to "x"),
                mapOf("NLPORTAL_CONFIG_OPENPRODUCT_PROPERTIES_TOKEN" to "x"),
                mapOf("NLPORTAL_CONFIG_OPENPRODUCT_PROPERTIES_PRODUCTTYPEAPIURL" to "http://oud"),
                mapOf("NLPORTAL_CONFIG_OPENPRODUCT_PROPERTIES_PREFILL_TYPEURL" to "http://oud"),
            ).forEach { oud ->
                val omgeving = StandardEnvironment().apply { propertySources.addFirst(bron(oud)) }
                val fout = assertThrows<IllegalStateException>(oud.keys.first()) { vervallen.controleer(omgeving) }
                assertThat(fout.message).contains("modules.openproduct").doesNotContain("http://oud")
            }
            val schakelaarAlleen = StandardEnvironment().apply { propertySources.addFirst(MapPropertySource("nieuw", mapOf("nl-portal.config.openproduct.enabled" to "true"))) }
            vervallen.controleer(schakelaarAlleen)
        }
    }

    @Test
    fun `aan zonder een tenant met modules openproduct weigert het opstarten`() {
        zonderConfiguratie.withPropertyValues(*schakelaars).run { context ->
            assertThat(context).hasFailed()
            assertThat(melding(context.startupFailure)).contains("modules.openproduct", "nl-portal.config.openproduct.enabled")
        }
    }

    @Test
    fun `een tenant met modules openproduct zonder de koppelingen weigert het opstarten`() {
        zonderKoppeling.withPropertyValues(*schakelaars).run { context ->
            assertThat(context).hasFailed()
            assertThat(melding(context.startupFailure)).contains("koppelingen.openproduct", TestTenants.BOSRAND.value)
        }
    }

    @Test
    fun `uit zonder tenantconfiguratie start gewoon`() {
        zonderConfiguratie.run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).doesNotHaveBean(OpenProductService::class.java)
        }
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
            val tenant = openProductTestTenant(URL)
            return TestTenants.register(tenant, geheimen = openProductGeheimen(tenant))
        }

        @Bean
        fun zakenApiService(): ZakenApiService = mock()

        @Bean
        fun taakService(): TaakService = mock()

        @Bean
        fun documentenApiService(): DocumentenApiService = mock()

        @Bean
        fun authenticationMachtigingsDienstService(): AuthenticationMachtigingsDienstService = mock()

        @Bean
        fun objectsApiClient(): ObjectsApiClient = mock()
    }

    private companion object {
        const val URL = "http://openproduct.example/api"
    }
}