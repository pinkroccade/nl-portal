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
package nl.nlportal.openklant.graphql

import nl.nlportal.commonground.authentication.WithBurgerUser
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.openklant.MetOpenKlantVlaggen
import nl.nlportal.openklant.OPENKLANT_MODULE
import nl.nlportal.openklant.OpenKlantFlagFile
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.graphql.test.tester.HttpGraphQlTester
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import nl.nlportal.openklant.service.OpenKlant2Service

/** De gate beslist vóór de resolver draait: geen Open Klant-server nodig voor de uit-gevallen. */
@MetOpenKlantVlaggen
@SpringBootTest
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient(timeout = "36000")
@Tag("integration")
class OpenKlantGateIT(
    @Autowired private val httpGraphQlTester: HttpGraphQlTester,
    @Autowired private val moduleGate: ModuleGate,
) {
    // Niet gebruikt: de andere ITs van de module hebben deze spy, en een gelijke set bean-overrides laat de klassen één testcontext delen.
    @MockitoSpyBean
    lateinit var openKlant2Service: OpenKlant2Service

    private val query = "query { getUserKlantContacten { kanaal } }"

    @AfterEach
    fun herstelFlags() = OpenKlantFlagFile.vlaggen.herstel(moduleGate)

    @Test
    @WithBurgerUser("296648875")
    fun `a request is not available when the openklant flag is off`() {
        OpenKlantFlagFile.vlaggen.zet(OPENKLANT_MODULE, aan = false, gate = moduleGate)

        httpGraphQlTester
            .document(query)
            .execute()
            .errors()
            .expect { it.message == "Module 'openklant' is niet beschikbaar" && it.extensions["code"] == "MODULE_NOT_AVAILABLE" }
            .verify()
    }

    @Test
    @WithBurgerUser("296648875")
    fun `a request is not available for a tenant the openklant flag is not on for`() {
        OpenKlantFlagFile.vlaggen.zet(OPENKLANT_MODULE, aan = true, gate = moduleGate, alleenVoor = setOf(TestTenants.WIJDE_VELD))

        httpGraphQlTester
            .document(query)
            .execute()
            .errors()
            .expect { it.extensions["code"] == "MODULE_NOT_AVAILABLE" }
            .verify()
    }
}