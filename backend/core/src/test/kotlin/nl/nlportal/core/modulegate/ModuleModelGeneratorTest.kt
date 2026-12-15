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
package nl.nlportal.core.modulegate

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Seam: het modulemodel is de gesorteerde, stabiele JSON-weergave van de `ModuleFlag`-definities. */
class ModuleModelGeneratorTest {
    private val documenten = ModuleFlag("documentenapis", moduleConfiguratie = "documenten-api")
    private val zaken = ModuleFlag("zaken", requires = listOf(documenten), koppelingen = setOf("zakenapi", "catalogiapi"), moduleConfiguratie = "zakenapi")
    private val kvk = ModuleFlag("kvk", koppelingen = setOf("kvk"))
    private val taak = ModuleFlag("taak", koppelingen = setOf("objectenapi"), moduleConfiguratie = "taak")
    private val openproduct = ModuleFlag("openproduct", requires = listOf(taak, zaken), koppelingen = setOf("openproduct"))

    @Test
    fun `een module zonder vereisten en zonder moduleconfiguratie krijgt lege lijsten en null`() {
        val json = ModuleModelGenerator.generate(listOf(kvk))

        assertThat(json).isEqualTo(
            """
            {
              "schemaVersie" : 1,
              "bron" : "ModuleFlag in backend (nl.nlportal.core.modulegate)",
              "modules" : [ {
                "module" : "kvk",
                "flag" : "permission.kvk.enabled",
                "requires" : [ ],
                "allRequired" : [ ],
                "koppelingen" : [ "kvk" ],
                "moduleConfiguratie" : null
              } ]
            }
            """.trimIndent() + "\n",
        )
    }

    @Test
    fun `modules staan gesorteerd op naam en allRequired bevat ook indirecte vereisten`() {
        val json = ModuleModelGenerator.generate(listOf(zaken, openproduct, documenten))

        assertThat(Regex("\"module\" : \"([a-z-]+)\"").findAll(json).map { it.groupValues[1] }.toList())
            .containsExactly("documentenapis", "openproduct", "zaken")
        assertThat(json).contains("\"requires\" : [ \"taak\", \"zaken\" ]", "\"allRequired\" : [ \"documentenapis\", \"taak\", \"zaken\" ]")
    }

    @Test
    fun `koppelingen staan gesorteerd, ongeacht de volgorde in de definitie`() {
        assertThat(ModuleModelGenerator.generate(listOf(zaken))).contains("\"koppelingen\" : [ \"catalogiapi\", \"zakenapi\" ]")
    }
}