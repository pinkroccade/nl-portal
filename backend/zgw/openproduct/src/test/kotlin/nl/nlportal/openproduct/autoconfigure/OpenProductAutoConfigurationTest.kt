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

import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.OpenProductDmnClient
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.openProductGeheimen
import nl.nlportal.openproduct.openProductTestTenant
import nl.nlportal.openproduct.service.OpenProductService
import nl.nlportal.openproduct.openProductKoppelingen
import nl.nlportal.openproduct.tenant.OpenProductConfiguratie
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.zakenapi.service.ZaakBronnen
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
    private val basis =
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OpenProductAutoConfiguration::class.java))
            .withUserConfiguration(AfhankelijkhedenConfiguration::class.java)

    private val metKoppeling = basis.withBean(TenantDirectory::class.java, { TestTenants.directory(openProductTestTenant(URL)) })
    private val zonderZaken =
        basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant(modules = mapOf("openproduct" to OpenProductConfiguratie(formulierHosts = listOf("formulieren.example.nl"))), koppelingen = openProductKoppelingen(URL, TestTenants.BOSRAND))) })
    private val zonderConfiguratie = basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant()) })
    private val zonderKoppeling =
        basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant(modules = mapOf("openproduct" to OpenProductConfiguratie(formulierHosts = listOf("formulieren.example.nl")), ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron()))) })

    @Test
    fun `clients en services zijn beschikbaar`() {
        metKoppeling.run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).hasSingleBean(OpenProductClient::class.java)
            assertThat(context).hasSingleBean(OpenProductTypeClient::class.java)
            assertThat(context).hasSingleBean(OpenProductDmnClient::class.java)
            assertThat(context).hasSingleBean(OpenProductService::class.java)
        }
    }

    @Test
    fun `een tenant met modules openproduct zonder de koppelingen weigert het opstarten`() {
        zonderKoppeling.run { context ->
            assertThat(context).hasFailed()
            assertThat(melding(context.startupFailure)).contains("koppelingen.openproduct", TestTenants.BOSRAND.value)
        }
    }

    @Test
    fun `een tenant met modules openproduct zonder modules zaken weigert het opstarten`() {
        zonderZaken.run { context ->
            assertThat(context).hasFailed()
            assertThat(melding(context.startupFailure)).contains("modules.zaken", TestTenants.BOSRAND.value)
        }
    }

    @Test
    fun `zonder tenantconfiguratie start gewoon`() {
        zonderConfiguratie.run { context ->
            assertThat(context).hasNotFailed()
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
        fun zaakBronnen(): ZaakBronnen = mock()

        @Bean
        fun taakService(): TaakService = mock()

        @Bean
        fun documentenApiService(): DocumentenApiService = mock()

        @Bean
        fun machtigingsbereik(): Machtigingsbereik = Machtigingsbereik { Bereik.Onbeperkt }

        @Bean
        fun objectsApiClient(): ObjectsApiClient = mock()
    }

    private companion object {
        const val URL = "http://openproduct.example/api"
    }
}