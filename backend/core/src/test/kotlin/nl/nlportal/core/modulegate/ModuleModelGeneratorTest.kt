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
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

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

    @Test
    fun `ontdek leest de ModuleFlag-beans zonder parameters en voegt vereiste modules zonder eigen bean toe`() {
        val gevonden =
            ModuleModelGenerator.ontdek(
                listOf(ModuleBonenConfiguratie::class.java.name, ZonderModuleBonenConfiguratie::class.java.name),
                javaClass.classLoader,
            )

        assertThat(gevonden.map { it.module }).containsExactlyInAnyOrder("alfa", "vereist")
    }

    @Test
    fun `ontdek slaat klassen buiten nl nlportal over zonder ze te laden`() {
        val gevonden = ModuleModelGenerator.ontdek(listOf("org.example.BestaatNiet", ModuleBonenConfiguratie::class.java.name), javaClass.classLoader)

        assertThat(gevonden.map { it.module }).contains("alfa")
    }

    @Test
    fun `ontdek op het klassenpad van core vindt geen module en faalt niet`() {
        assertThat(ModuleModelGenerator.ontdek()).isEmpty()
    }

    @Test
    fun `main schrijft het model naar het opgegeven bestand en maakt de map aan`(
        @TempDir map: Path,
    ) {
        val doel = map.resolve("diep/modules.json")

        ModuleModelGenerator.main(arrayOf(doel.toString()))

        assertThat(Files.readString(doel)).isEqualTo(ModuleModelGenerator.generate(emptyList()))
    }

    @Test
    fun `main zonder doelbestand weigert`() {
        assertThrows<IllegalStateException> { ModuleModelGenerator.main(emptyArray()) }
    }
}

private val VEREIST = ModuleFlag("vereist")

/** Testdubbel: een auto-configuratie met een ModuleFlag-bean, een vereiste module zonder eigen bean en een bean met parameter (die telt niet). */
class ModuleBonenConfiguratie {
    fun alfaModuleFlag(): ModuleFlag = ModuleFlag("alfa", requires = listOf(VEREIST))

    @Suppress("unused")
    fun metParameter(naam: String): ModuleFlag = ModuleFlag(naam)
}

class ZonderModuleBonenConfiguratie {
    @Suppress("unused")
    fun iets(): String = "geen module"
}