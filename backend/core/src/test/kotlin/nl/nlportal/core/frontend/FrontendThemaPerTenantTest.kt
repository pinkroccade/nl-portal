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

import nl.nlportal.core.util.Mapper
import nl.nlportal.testing.TweeTenantsConfiguratie
import nl.nlportal.testing.TweeTenantsConfiguratie.Companion.BOSRAND_HOST
import nl.nlportal.testing.TweeTenantsConfiguratie.Companion.WIJDE_VELD_HOST
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.context.annotation.Import
import org.springframework.test.web.reactive.server.WebTestClient
import tools.jackson.databind.JsonNode

/**
 * Seam: `GET /api/public/frontend` met twee tenants op hun eigen host. Elke tenant krijgt het thema uit zijn eigen tenantbestand
 * (titel, logo, favicon, stijl); het JSON-contract `theme.logo` en `theme.style` blijft zoals de frontend het leest.
 */
@SpringBootTest(properties = ["nl-portal.test.eigen-tenants=true"])
@AutoConfigureWebTestClient(timeout = "36000")
@Import(TweeTenantsConfiguratie::class)
class FrontendThemaPerTenantTest(
    @Autowired private val client: WebTestClient,
) {
    @Test
    fun `elke tenant krijgt zijn eigen thema`() {
        val bosrand = theme(BOSRAND_HOST)
        val wijdeVeld = theme(WIJDE_VELD_HOST)

        assertThat(bosrand.requiredAt("/title").stringValue()).isEqualTo("Bosrand")
        assertThat(bosrand.requiredAt("/logo").stringValue()).isEqualTo("logo-bosrand")
        assertThat(bosrand.requiredAt("/favicon").stringValue()).isEqualTo("favicon-bosrand.ico")
        assertThat(bosrand.requiredAt("/style").stringValue()).isEqualTo(":root{--kleur:red}")

        assertThat(wijdeVeld.requiredAt("/title").stringValue()).isEqualTo("Wijde Veld")
        assertThat(wijdeVeld.requiredAt("/logo").stringValue()).isEqualTo("logo-wijdeveld")
        assertThat(wijdeVeld.requiredAt("/favicon").stringValue()).isEqualTo("favicon-wijdeveld.ico")
        assertThat(wijdeVeld.requiredAt("/style").stringValue()).isEqualTo(":root{--kleur:blue}")
    }

    @Test
    fun `de footerlinks van de tenant staan in het thema, een niet ingestelde link ontbreekt`() {
        val bosrand = theme(BOSRAND_HOST)
        val wijdeVeld = theme(WIJDE_VELD_HOST)

        assertThat(bosrand.requiredAt("/footer/privacy").stringValue()).isEqualTo("https://bosrand.example/privacy")
        assertThat(bosrand.requiredAt("/footer/telefoon").stringValue()).isEqualTo("tel:+31701234567")
        assertThat(bosrand.requiredAt("/footer").has("voorwaarden")).isFalse

        assertThat(wijdeVeld.has("footer")).isFalse
    }

    private fun theme(host: String): JsonNode {
        val body =
            client
                .get()
                .uri("/api/public/frontend")
                .header("Host", host)
                .exchange()
                .expectStatus()
                .isOk
                .expectBody()
                .returnResult()
                .responseBody
        return Mapper.get().readTree(body).requiredAt("/theme")
    }
}