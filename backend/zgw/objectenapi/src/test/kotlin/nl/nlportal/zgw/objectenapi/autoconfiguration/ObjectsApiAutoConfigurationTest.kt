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
package nl.nlportal.zgw.objectenapi.autoconfiguration

import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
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

internal class ObjectsApiAutoConfigurationTest {
    private val basis =
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ObjectsApiAutoConfiguration::class.java))
            .withUserConfiguration(TenancyConfiguration::class.java)

    private val metKoppeling =
        basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant(koppelingen = mapOf("objectenapi" to TestTenants.koppeling("http://objecten.example")))) })
    private val zonderKoppeling = basis.withBean(TenantDirectory::class.java, { TestTenants.directory(TestTenants.tenant()) })

    @Test
    fun `client en service zijn altijd beschikbaar`() {
        metKoppeling.run { context ->
            assertThat(context).hasSingleBean(ObjectsApiClient::class.java)
            assertThat(context).hasSingleBean(ObjectenApiService::class.java)
        }
    }

    @Test
    fun `zonder een tenant met de koppeling objectenapi start gewoon`() {
        zonderKoppeling.run { context -> assertThat(context).hasNotFailed() }
    }

    private fun bron(waarden: Map<String, String>) =
        if (waarden.keys.all { it == it.uppercase() }) {
            SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, waarden.toMutableMap<String, Any>())
        } else {
            MapPropertySource("oud", waarden)
        }

    @Configuration
    internal class TenancyConfiguration {
        @Bean
        fun koppelingRegister(): KoppelingRegister = TestTenants.register()
    }
}