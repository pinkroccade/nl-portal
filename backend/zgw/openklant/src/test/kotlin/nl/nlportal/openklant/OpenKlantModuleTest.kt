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
package nl.nlportal.openklant

import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.openklant.autoconfigure.OpenKlantGraphqlAutoConfiguration
import nl.nlportal.openklant.graphql.DigitaleAdresMutation
import nl.nlportal.openklant.graphql.DigitaleAdresQuery
import nl.nlportal.openklant.graphql.KlantContactQuery
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class OpenKlantModuleTest {
    @Test
    fun `the openklant flag needs no other modules and no tenant configuration yet`() {
        assertEquals("permission.openklant.enabled", OPENKLANT_MODULE.flag.key)
        assertEquals(emptyList<Any>(), OPENKLANT_MODULE.requires)
        assertEquals(emptySet<String>(), OPENKLANT_MODULE.koppelingen)
        assertEquals(null, OPENKLANT_MODULE.moduleConfiguratie)
    }

    @Test
    fun `the autoconfiguration registers the flag as a bean`() {
        assertEquals(OPENKLANT_MODULE, OpenKlantGraphqlAutoConfiguration().openklantModuleFlag())
    }

    @Test
    fun `the openklant controllers are registered at the gate without transition`() {
        listOf(DigitaleAdresQuery::class.java, DigitaleAdresMutation::class.java, KlantContactQuery::class.java).forEach {
            val registratie = it.getAnnotation(ModuleEndpoint::class.java)

            assertEquals("openklant", registratie.module)
            assertFalse(registratie.overgang)
        }
    }
}