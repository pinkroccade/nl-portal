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
package nl.nlportal.core.frontend

import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.atomic.AtomicReference
import nl.nlportal.core.frontend.domain.ModuleGezondheidStatus
import nl.nlportal.core.frontend.service.ModuleGezondheid
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.util.Mapper
import nl.nlportal.testing.TweeTenantsConfiguratie
import nl.nlportal.testing.TweeTenantsConfiguratie.Companion.BOSRAND_HOST
import nl.nlportal.testing.TweeTenantsConfiguratie.Companion.WIJDE_VELD_HOST
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.reactive.server.WebTestClient
import tools.jackson.databind.JsonNode

/**
 * Seam: `GET /api/public/frontend` met twee tenants op hun eigen host. Per module `enabled` en `status`, een `ETag` dat met de
 * inhoud meebeweegt (304 bij een ongewijzigd antwoord) en de module-gebonden toggles die de modulestatus volgen (#665).
 */
@SpringBootTest(properties = ["nl-portal.test.eigen-tenants=true"])
@AutoConfigureWebTestClient(timeout = "36000")
@Import(FrontendModuleStatusTest.Opstelling::class, TweeTenantsConfiguratie::class)
class FrontendModuleStatusTest(
    @Autowired private val client: WebTestClient,
) {
    @TestConfiguration
    class Opstelling {
        @Bean
        fun voorbeeldModule() = ModuleFlag("voorbeeld", zonderBronnen = true)

        @Bean
        fun openproductModule() = ModuleFlag("openproduct", zonderBronnen = true)

        @Bean
        fun moduleGezondheid() = ModuleGezondheid { module, _ -> if (module == "voorbeeld") gezondheid.get() else ModuleGezondheidStatus.UP }
    }

    @BeforeEach
    fun begin() {
        gezondheid.set(ModuleGezondheidStatus.UP)
        schrijfVlaggen(voorbeeldVoor = TestTenants.BOSRAND.value, openproductVoor = TestTenants.BOSRAND.value)
        await().atMost(Duration.ofSeconds(10)).untilAsserted {
            assertThat(module(WIJDE_VELD_HOST, "voorbeeld").requiredAt("/enabled").booleanValue()).isFalse()
            assertThat(module(BOSRAND_HOST, "voorbeeld").requiredAt("/enabled").booleanValue()).isTrue()
        }
    }

    @Test
    fun `elke tenant ziet zijn eigen modules met enabled en status`() {
        assertThat(module(BOSRAND_HOST, "voorbeeld").toString()).isEqualTo("""{"enabled":true,"status":"up"}""")
        assertThat(module(WIJDE_VELD_HOST, "voorbeeld").toString()).isEqualTo("""{"enabled":false,"status":"unknown"}""")
    }

    @Test
    fun `een module die aan staat maar slecht gezond is, is degraded`() {
        gezondheid.set(ModuleGezondheidStatus.DEGRADED)

        assertThat(module(BOSRAND_HOST, "voorbeeld").toString()).isEqualTo("""{"enabled":true,"status":"degraded"}""")
    }

    @Test
    fun `het antwoord bevat alleen de uitkomst en geen flagdefinitie, context of foutdetails`() {
        val tekst = antwoord(BOSRAND_HOST).body

        assertThat(tekst).doesNotContain("variants", "defaultVariant", "targeting", "permission.", "tenant", "00000099")
    }

    @Test
    fun `een ongewijzigd antwoord geeft 304 op If-None-Match`() {
        val etag = antwoord(BOSRAND_HOST).etag

        assertThat(etag).isNotBlank()
        client
            .get()
            .uri("/api/public/frontend")
            .header("Host", BOSRAND_HOST)
            .header(HttpHeaders.IF_NONE_MATCH, etag)
            .exchange()
            .expectStatus()
            .isNotModified
            .expectHeader()
            .valueEquals(HttpHeaders.ETAG, etag)
            .expectBody()
            .isEmpty
    }

    @Test
    fun `een statuswijziging geeft een andere ETag`() {
        val voor = antwoord(BOSRAND_HOST).etag

        gezondheid.set(ModuleGezondheidStatus.DEGRADED)

        assertThat(antwoord(BOSRAND_HOST).etag).isNotEqualTo(voor)
        client
            .get()
            .uri("/api/public/frontend")
            .header("Host", BOSRAND_HOST)
            .header(HttpHeaders.IF_NONE_MATCH, voor)
            .exchange()
            .expectStatus()
            .isOk
    }

    @Test
    fun `een flagwijziging geeft een andere ETag`() {
        val voor = antwoord(BOSRAND_HOST).etag

        schrijfVlaggen(voorbeeldVoor = TestTenants.WIJDE_VELD.value, openproductVoor = TestTenants.BOSRAND.value)

        await().atMost(Duration.ofSeconds(10)).untilAsserted {
            assertThat(antwoord(BOSRAND_HOST).etag).isNotEqualTo(voor)
        }
    }

    @Test
    fun `de ETag is per tenant afgeleid van zijn eigen inhoud`() {
        assertThat(antwoord(BOSRAND_HOST).etag).isNotEqualTo(antwoord(WIJDE_VELD_HOST).etag)
    }

    @Test
    fun `de toggle openProductEnabled volgt de modulestatus van openproduct`() {
        // De ops-flag staat voor beide tenants aan; de module alleen voor Bosrand.
        assertThat(toggle(BOSRAND_HOST, "openProductEnabled")).isTrue()
        assertThat(toggle(WIJDE_VELD_HOST, "openProductEnabled")).isFalse()
    }

    private data class Antwoord(
        val etag: String,
        val body: String,
    )

    private fun antwoord(host: String): Antwoord {
        val result =
            client
                .get()
                .uri("/api/public/frontend")
                .header("Host", host)
                .exchange()
                .expectStatus()
                .isOk
                .expectBody(String::class.java)
                .returnResult()
        return Antwoord(result.responseHeaders.getFirst(HttpHeaders.ETAG).orEmpty(), result.responseBody.orEmpty())
    }

    private fun json(host: String): JsonNode = Mapper.get().readTree(antwoord(host).body)

    private fun module(
        host: String,
        naam: String,
    ): JsonNode = json(host).requiredAt("/modules/$naam")

    private fun toggle(
        host: String,
        naam: String,
    ): Boolean = json(host).requiredAt("/toggles/$naam").booleanValue()

    companion object {
        private val gezondheid = AtomicReference(ModuleGezondheidStatus.UP)
        private val vlaggen: Path = Files.createTempFile("module-status-flags", ".flagd.json")

        private fun schrijfVlaggen(
            voorbeeldVoor: String,
            openproductVoor: String,
        ) {
            Files.writeString(
                vlaggen,
                """
                {
                  "${'$'}schema": "https://flagd.dev/schema/v0/flags.json",
                  "flags": {
                    "permission.voorbeeld.enabled": ${doelgroep(voorbeeldVoor)},
                    "permission.openproduct.enabled": ${doelgroep(openproductVoor)},
                    "ops.frontend.open-product": {
                      "state": "ENABLED",
                      "variants": { "on": true, "off": false },
                      "defaultVariant": "on"
                    }
                  }
                }
                """.trimIndent(),
            )
        }

        private fun doelgroep(tenant: String) = """{ "state": "ENABLED", "variants": { "on": true, "off": false }, "defaultVariant": "off", "targeting": { "if": [{ "==": [{ "var": "tenant" }, "$tenant"] }, "on", "off"] } }"""

        @JvmStatic
        @DynamicPropertySource
        fun featureFlagProperties(registry: DynamicPropertyRegistry) {
            schrijfVlaggen(voorbeeldVoor = TestTenants.BOSRAND.value, openproductVoor = TestTenants.BOSRAND.value)
            registry.add("nl-portal.feature-flags.file") { vlaggen.toString() }
            registry.add("nl-portal.feature-flags.poll-interval-ms") { 200 }
        }
    }
}