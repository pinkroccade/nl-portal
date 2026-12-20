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
package nl.nlportal.core.modulestatus

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.test.web.reactive.server.WebTestClient

/**
 * De bedrading van `nl-portal.beheer.mtls`: met de schakelaar aan zit het clientcertificaat-filter in de keten, dus ook
 * correcte Basic-gegevens halen zonder clientcertificaat het endpoint niet (fail closed). Zonder de schakelaar slaagt
 * dezelfde aanvraag; dat staat in [ModuleStatusEndpointTest].
 */
@SpringBootTest(
    properties = [
        "management.endpoints.web.exposure.include=modulestatus",
        "management.endpoints.access.default=read_only",
        "nl-portal.beheer.gebruikersnaam=beheer",
        "nl-portal.beheer.wachtwoord-hash={noop}geheim",
        "nl-portal.beheer.mtls=true",
    ],
)
@AutoConfigureWebTestClient
class ModuleStatusEndpointMtlsTest(
    @Autowired private val client: WebTestClient,
) {
    @Test
    fun `met mtls aan weigert het endpoint correcte Basic-gegevens zonder clientcertificaat`() {
        client
            .get()
            .uri("/actuator/modulestatus")
            .headers { it.setBasicAuth("beheer", "geheim") }
            .exchange()
            .expectStatus()
            .isUnauthorized
    }
}
