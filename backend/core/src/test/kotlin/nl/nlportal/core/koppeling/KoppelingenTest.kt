/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.core.koppeling

import nl.nlportal.core.util.ModuleNotConfiguredException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.web.reactive.function.client.WebClient
import nl.nlportal.core.tenancy.Authenticatie
import nl.nlportal.core.tenancy.Betrouwbaarheidsniveau
import nl.nlportal.core.tenancy.Inlogmiddel
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.core.tenancy.Sessie
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.Thema

class KoppelingenTest {
    @Test
    fun `de resilience-instellingen hebben een bron van standaardwaarden`() {
        ApplicationContextRunner()
            .withUserConfiguration(ResilienceConfiguration::class.java)
            .withPropertyValues("nl-portal.koppeling-resilience.max-gelijktijdig=3")
            .run { context ->
                val instellingen = context.getBean(KoppelingResilienceInstellingen::class.java)
                assertEquals(3, instellingen.maxGelijktijdig)
                assertEquals(KoppelingResilienceInstellingen().timeout, instellingen.timeout)
            }
    }

    @Configuration
    @EnableConfigurationProperties(KoppelingResilienceInstellingen::class)
    class ResilienceConfiguration
}