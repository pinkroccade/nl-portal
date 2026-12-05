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
package nl.nlportal.documentenapi.autoconfigure

import nl.nlportal.documentenapi.service.VirusscanVerplichting
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.health.contributor.HealthIndicator
import org.springframework.boot.health.contributor.Status
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.net.ServerSocket

internal class ClamAVReadinessConfigurationTest {
    private val onbereikbaarePoort = ServerSocket(0).use { it.localPort }

    private val runner =
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ClamAVReadinessConfiguration::class.java))
            .withPropertyValues(
                "nl-portal.config.virusscan.clamav.enabled=true",
                "nl-portal.config.virusscan.clamav.properties.host-name=localhost",
                "nl-portal.config.virusscan.clamav.properties.port=$onbereikbaarePoort",
            )

    @Test
    fun `de indicator heet clamav, zodat de readiness-groep hem kan opnemen`() {
        runner.run { context -> assertThat(context.getBeansOfType(HealthIndicator::class.java)).containsKey("clamavHealthIndicator") }
    }

    @Test
    fun `verplichte virusscan met onbereikbare ClamAV geeft DOWN`() {
        runner.withBean(VirusscanVerplichting::class.java, { VirusscanVerplichting { true } }).run { context ->
            assertThat(context.getBean("clamavHealthIndicator", HealthIndicator::class.java).health()?.status).isEqualTo(Status.DOWN)
        }
    }

    @Test
    fun `niet verplichte virusscan of geen verplichting telt ClamAV niet mee`() {
        runner.withBean(VirusscanVerplichting::class.java, { VirusscanVerplichting { false } }).run { context ->
            assertThat(context.getBean("clamavHealthIndicator", HealthIndicator::class.java).health()?.status).isEqualTo(Status.UP)
        }
        runner.run { context ->
            assertThat(context.getBean("clamavHealthIndicator", HealthIndicator::class.java).health()?.status).isEqualTo(Status.UP)
        }
    }

    @Test
    fun `zonder ClamAV bestaat de indicator wel, zodat de readiness-groep geldig blijft, en is UP`() {
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ClamAVReadinessConfiguration::class.java))
            .withBean(VirusscanVerplichting::class.java, { VirusscanVerplichting { true } })
            .run { context ->
                assertThat(context.getBean("clamavHealthIndicator", HealthIndicator::class.java).health()?.status).isEqualTo(Status.UP)
            }
    }
}