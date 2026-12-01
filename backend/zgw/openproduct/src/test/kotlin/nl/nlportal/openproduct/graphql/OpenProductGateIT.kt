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
import nl.nlportal.openproduct.OPENPRODUCT_MODULE
import nl.nlportal.openproduct.OpenProductFlagBasis
import nl.nlportal.zgw.taak.TAAK_MODULE
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.graphql.test.tester.HttpGraphQlTester

/** De centrale modulegate op de applicatiegrens: openproduct staat per tenant aan of uit met `permission.openproduct.enabled` en vereist taak. */
@SpringBootTest
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient(timeout = "36000")
class OpenProductGateIT(
    @Autowired private val httpGraphQlTester: HttpGraphQlTester,
    @Autowired private val moduleGate: ModuleGate,
) : OpenProductFlagBasis() {
    private val query = "query { getOpenProductHoofdThemas { uuid } }"

    @AfterEach
    fun herstelFlags() = vlaggen.herstel(moduleGate)

    @Test
    @WithBurgerUser("123")
    fun `een openproduct-query is niet beschikbaar als de modulevlag uit staat`() {
        vlaggen.zet(OPENPRODUCT_MODULE, aan = false, gate = moduleGate)

        httpGraphQlTester
            .document(query)
            .execute()
            .errors()
            .expect { it.message == "Module 'openproduct' is niet beschikbaar" && it.extensions["code"] == "MODULE_NOT_AVAILABLE" }
            .verify()
    }

    @Test
    @WithBurgerUser("123")
    fun `een openproduct-query is niet beschikbaar voor een tenant waarvoor de vlag uit staat`() {
        vlaggen.zet(OPENPRODUCT_MODULE, aan = true, gate = moduleGate, alleenVoor = setOf(TestTenants.WIJDE_VELD))

        httpGraphQlTester
            .document(query)
            .execute()
            .errors()
            .expect { it.extensions["code"] == "MODULE_NOT_AVAILABLE" }
            .verify()
    }

    @Test
    @WithBurgerUser("123")
    fun `een openproduct-query is niet beschikbaar als de vereiste taakmodule uit staat`() {
        vlaggen.zet(TAAK_MODULE, aan = false, gate = moduleGate)

        httpGraphQlTester
            .document(query)
            .execute()
            .errors()
            .expect { it.extensions["code"] == "MODULE_NOT_AVAILABLE" }
            .verify()
    }

    @Test
    @WithBurgerUser("123")
    fun `een openproduct-query is niet beschikbaar als de vereiste documentenapis-module uit staat`() {
        vlaggen.zet(DOCUMENTENAPIS_MODULE, aan = false, gate = moduleGate)

        httpGraphQlTester
            .document(query)
            .execute()
            .errors()
            .expect { it.extensions["code"] == "MODULE_NOT_AVAILABLE" }
            .verify()
    }
}