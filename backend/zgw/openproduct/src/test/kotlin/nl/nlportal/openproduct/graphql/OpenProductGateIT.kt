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
package nl.nlportal.openproduct.graphql

import nl.nlportal.commonground.authentication.WithBurgerUser
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.documentenapi.DOCUMENTENAPIS_MODULE
import nl.nlportal.openproduct.MetOpenProductVlaggen
import nl.nlportal.openproduct.OPENPRODUCT_MODULE
import nl.nlportal.openproduct.OpenProductFlagFile
import nl.nlportal.zgw.taak.TAAK_MODULE
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.graphql.test.tester.HttpGraphQlTester

/** De gate beslist vóór de resolver draait: geen Open Product-server nodig voor de uit-gevallen. */
@MetOpenProductVlaggen
@SpringBootTest
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient(timeout = "36000")
class OpenProductGateIT(
    @Autowired private val httpGraphQlTester: HttpGraphQlTester,
    @Autowired private val moduleGate: ModuleGate,
) {
    private val query = "query { getOpenProductHoofdThemas { aanmaakDatum } }"

    @AfterEach
    fun herstelFlags() = OpenProductFlagFile.vlaggen.herstel(moduleGate)

    private fun verwachtNietBeschikbaar() =
        httpGraphQlTester
            .document(query)
            .execute()
            .errors()
            .expect { it.message == "Module 'openproduct' is niet beschikbaar" && it.extensions["code"] == "MODULE_NOT_AVAILABLE" }
            .verify()

    @Test
    @WithBurgerUser("123")
    fun `a request is not available when the openproduct flag is off`() {
        OpenProductFlagFile.vlaggen.zet(OPENPRODUCT_MODULE, aan = false, gate = moduleGate)

        verwachtNietBeschikbaar()
    }

    @Test
    @WithBurgerUser("123")
    fun `a request is not available when a required module flag is off`() {
        OpenProductFlagFile.vlaggen.zet(TAAK_MODULE, aan = false, gate = moduleGate)

        verwachtNietBeschikbaar()
    }

    @Test
    @WithBurgerUser("123")
    fun `a request is not available when the documentenapis flag is off`() {
        OpenProductFlagFile.vlaggen.zet(DOCUMENTENAPIS_MODULE, aan = false, gate = moduleGate)

        verwachtNietBeschikbaar()
    }

    @Test
    @WithBurgerUser("123")
    fun `a request is not available for a tenant the openproduct flag is not on for`() {
        OpenProductFlagFile.vlaggen.zet(OPENPRODUCT_MODULE, aan = true, gate = moduleGate, alleenVoor = setOf(TestTenants.WIJDE_VELD))

        verwachtNietBeschikbaar()
    }
}