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
package nl.nlportal.app

import nl.nlportal.documentenapi.service.VirusscanVerplichting
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.boot.health.contributor.Health
import org.springframework.boot.health.contributor.ReactiveHealthIndicator
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalManagementPort
import org.springframework.context.annotation.Bean
import org.springframework.test.web.reactive.server.WebTestClient
import reactor.core.publisher.Mono

private const val SHIPPED = "spring.config.import=file:src/main/resources/config/application.yml"
private const val SLEUTELMAP = "NL_PORTAL_SLEUTELMAP=build/test-sleutels"
private const val TENANTS = "NL_PORTAL_TENANTS_DIRECTORY=src/test/resources/tenants"
private const val BROKER = "KEYCLOAK_BROKER_URL=http://localhost:9999"

private const val CLAMAV_AAN = "nl-portal.config.virusscan.clamav.enabled=true"
private const val CLAMAV_HOST = "nl-portal.config.virusscan.clamav.properties.host-name=localhost"
private const val CLAMAV_POORT = "nl-portal.config.virusscan.clamav.properties.port=1"

/** Een gezonde Redis, zodat alleen ClamAV de readiness bepaalt. */
@TestConfiguration
class GezondeRedisVoorClamAV {
    @Bean
    fun redisHealthIndicator(): ReactiveHealthIndicator = ReactiveHealthIndicator { Mono.just(Health.up().build()) }
}

/** Verplichte virusscan met onbereikbare ClamAV: readiness is `503`, liveness blijft `UP` (#887). */
@SpringBootTest(
    classes = [TestApplication::class, GezondeRedisVoorClamAV::class, ClamAVReadinessVerplichtIT.Verplicht::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [SHIPPED, SLEUTELMAP, TENANTS, BROKER, "management.health.redis.enabled=true", CLAMAV_AAN, CLAMAV_HOST, CLAMAV_POORT],
)
@Tag("integration")
class ClamAVReadinessVerplichtIT(
    @LocalManagementPort private val managementPort: Int,
) {
    @TestConfiguration
    class Verplicht {
        @Bean
        fun virusscanVerplicht() = VirusscanVerplichting { true }
    }

    private val client get() = WebTestClient.bindToServer().baseUrl("http://localhost:$managementPort").build()

    @Test
    fun `met verplichte virusscan en ClamAV onbereikbaar is readiness niet UP en blijft liveness UP`() {
        client
            .get()
            .uri("/actuator/health/readiness")
            .exchange()
            .expectStatus()
            .isEqualTo(503)
        client
            .get()
            .uri("/actuator/health/liveness")
            .exchange()
            .expectStatus()
            .isOk
    }
}

/** Zonder verplichte virusscan raakt een onbereikbare ClamAV de readiness niet (#887). */
@SpringBootTest(
    classes = [TestApplication::class, GezondeRedisVoorClamAV::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [SHIPPED, SLEUTELMAP, TENANTS, BROKER, "management.health.redis.enabled=true", CLAMAV_AAN, CLAMAV_HOST, CLAMAV_POORT],
)
@Tag("integration")
class ClamAVReadinessNietVerplichtIT(
    @LocalManagementPort private val managementPort: Int,
) {
    private val client get() = WebTestClient.bindToServer().baseUrl("http://localhost:$managementPort").build()

    @Test
    fun `zonder verplichte virusscan is readiness UP bij onbereikbare ClamAV`() {
        client
            .get()
            .uri("/actuator/health/readiness")
            .exchange()
            .expectStatus()
            .isOk
    }
}