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
package nl.nlportal.openproduct

import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.documentenapi.DOCUMENTENAPIS_MODULE
import nl.nlportal.openproduct.autoconfigure.OpenProductAutoConfiguration
import nl.nlportal.openproduct.graphql.OpenProductActieQuery
import nl.nlportal.openproduct.graphql.OpenProductBestandQuery
import nl.nlportal.openproduct.graphql.OpenProductContactQuery
import nl.nlportal.openproduct.graphql.OpenProductLinkQuery
import nl.nlportal.openproduct.graphql.OpenProductLocatieQuery
import nl.nlportal.openproduct.graphql.OpenProductMutation
import nl.nlportal.openproduct.graphql.OpenProductOrganisatieQuery
import nl.nlportal.openproduct.graphql.OpenProductPrijsQuery
import nl.nlportal.openproduct.graphql.OpenProductQuery
import nl.nlportal.openproduct.graphql.OpenProductThemaQuery
import nl.nlportal.openproduct.graphql.OpenProductTypeQuery
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zgw.taak.TAAK_MODULE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class OpenProductModuleTest {
    @Test
    fun `the openproduct flag requires taak and documentenapis and the zaken api koppeling`() {
        assertEquals("permission.openproduct.enabled", OPENPRODUCT_MODULE.flag.key)
        assertEquals(listOf(TAAK_MODULE, DOCUMENTENAPIS_MODULE), OPENPRODUCT_MODULE.requires)
        assertEquals(setOf(ZakenApiClient.MODULE), OPENPRODUCT_MODULE.koppelingen)
        assertEquals(null, OPENPRODUCT_MODULE.moduleConfiguratie)
    }

    @Test
    fun `the autoconfiguration registers the flag as a bean`() {
        assertEquals(OPENPRODUCT_MODULE, OpenProductAutoConfiguration().openproductModuleFlag())
    }

    @Test
    fun `every openproduct controller is registered at the gate without transition`() {
        listOf(
            OpenProductActieQuery::class.java,
            OpenProductBestandQuery::class.java,
            OpenProductContactQuery::class.java,
            OpenProductLinkQuery::class.java,
            OpenProductLocatieQuery::class.java,
            OpenProductMutation::class.java,
            OpenProductOrganisatieQuery::class.java,
            OpenProductPrijsQuery::class.java,
            OpenProductQuery::class.java,
            OpenProductThemaQuery::class.java,
            OpenProductTypeQuery::class.java,
        ).forEach {
            val registratie = it.getAnnotation(ModuleEndpoint::class.java)

            assertEquals("openproduct", registratie.module)
            assertFalse(registratie.overgang)
        }
    }
}