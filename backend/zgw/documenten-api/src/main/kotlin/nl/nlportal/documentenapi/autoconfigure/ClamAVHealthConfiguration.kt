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

import nl.nlportal.documentenapi.client.ClamAVVirusScanConfig
import nl.nlportal.documentenapi.health.ClamAVHealthIndicator
import nl.nlportal.documentenapi.health.ClamAVPing
import nl.nlportal.documentenapi.service.VirusscanVerplichting
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.health.contributor.HealthIndicator
import org.springframework.context.annotation.Bean

/**
 * De health-groep `virusscan` noemt `clamav` altijd (#887) en Spring Boot weigert een groep met een onbekende indicator, dus de
 * indicator bestaat ook zonder ClamAV. Hij is alleen DOWN bij een ClamAV die aan staat, verplicht is (zie [VirusscanVerplichting]) en niet antwoordt; in elk ander geval is hij UP.
 * Hij staat bewust niet in de readiness-groep: alleen uploads hangen van ClamAV af, niet het hele portaal.
 */
@AutoConfiguration
@EnableConfigurationProperties(ClamAVVirusScanConfig::class)
class ClamAVHealthConfiguration {
    @Bean
    fun clamavHealthIndicator(
        config: ClamAVVirusScanConfig,
        verplichting: ObjectProvider<VirusscanVerplichting>,
    ): HealthIndicator =
        ClamAVHealthIndicator(ClamAVPing(config.properties.hostName, config.properties.port)) {
            config.enabled && verplichting.getIfAvailable()?.verplicht() == true
        }
}