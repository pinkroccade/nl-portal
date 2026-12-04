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

// De geleverde application.yml vraagt deze drie waarden uit de omgeving; de testwaarden komen uit de testconfiguratie.
private const val SLEUTELMAP = "NL_PORTAL_SLEUTELMAP=build/test-sleutels"
private const val TENANTS = "NL_PORTAL_TENANTS_DIRECTORY=src/test/resources/tenants"
private const val BROKER = "KEYCLOAK_BROKER_URL=http://localhost:9999"

/**
 * Redis (de sessieopslag) hoort in de readiness-probe en niet in de liveness-probe (#840): de groepen komen uit de
 * geleverde application.yml en de indicator is de echte `redis` van Spring Boot, gericht op een onbereikbare Redis.
 */
@SpringBootTest(
    classes = [TestApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        SHIPPED,
        SLEUTELMAP, TENANTS, BROKER,
        "management.health.redis.enabled=true",
        "spring.data.redis.host=localhost",
        "spring.data.redis.port=1",
        "spring.data.redis.ssl.enabled=false",
    ],
)
@Tag("integration")
class RedisReadinessOnbereikbaarIT(
    @LocalManagementPort private val managementPort: Int,
) {
    private val client get() = WebTestClient.bindToServer().baseUrl("http://localhost:$managementPort").build()

    @Test
    fun `met Redis onbereikbaar is readiness niet UP en blijft liveness UP`() {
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

/** Met een gezonde indicator onder de naam `redis` is readiness `UP`: de readiness-groep bevat die indicator. */
@SpringBootTest(
    classes = [TestApplication::class, RedisReadinessBereikbaarIT.GezondeRedis::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [SHIPPED, SLEUTELMAP, TENANTS, BROKER, "management.health.redis.enabled=true"],
)
@Tag("integration")
class RedisReadinessBereikbaarIT(
    @LocalManagementPort private val managementPort: Int,
) {
    @TestConfiguration
    class GezondeRedis {
        @Bean
        fun redisHealthIndicator(): ReactiveHealthIndicator = ReactiveHealthIndicator { Mono.just(Health.up().build()) }
    }

    private val client get() = WebTestClient.bindToServer().baseUrl("http://localhost:$managementPort").build()

    @Test
    fun `met Redis bereikbaar is readiness UP zonder details`() {
        client
            .get()
            .uri("/actuator/health/readiness")
            .exchange()
            .expectStatus()
            .isOk
            .expectBody()
            .jsonPath("$.status")
            .isEqualTo("UP")
            .jsonPath("$.components")
            .doesNotExist()
        client
            .get()
            .uri("/actuator/health/liveness")
            .exchange()
            .expectStatus()
            .isOk
    }
}