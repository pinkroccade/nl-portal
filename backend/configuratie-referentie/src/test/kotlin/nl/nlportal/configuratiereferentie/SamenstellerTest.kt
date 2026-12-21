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
package nl.nlportal.configuratiereferentie

import nl.nlportal.configuratiereferentie.fixture.VoorbeeldRegistratie
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class SamenstellerTest {
    private val pakket = "nl.nlportal.configuratiereferentie.fixture"
    private val bron: ModuleBron =
        ModuleBron.vanJson(checkNotNull(javaClass.classLoader.getResource(ModuleBron.RESOURCE)).readText())

    private fun samenvoegen(spellingen: (String) -> Map<String, String> = { emptyMap() }) =
        Samensteller.samenvoegen(
            listOf(bron),
            "$pakket.FixtureWortel",
            mapOf(VoorbeeldRegistratie.NAAM to "$pakket.VoorbeeldModule"),
            spellingen,
        )

    @Test
    fun `de paden lopen vanaf de tenantwortel en zijn gesorteerd`() {
        val paden = samenvoegen().velden.map { it.pad }
        assertThat(paden).containsExactly(
            "aan",
            "aantal",
            "duur",
            "geheim",
            "kleur",
            "kleuren",
            "koppelingen",
            "koppelingen.*.url",
            "modules",
            "modules.voorbeeld",
            "modules.voorbeeld.veld",
            "naam",
            "nest",
            "nest.diepte",
            "optioneel",
            "sleutel",
            "zonderKdoc",
        )
    }

    @Test
    fun `een module staat onder zijn naam met de klasse-KDoc`() {
        val module = samenvoegen().velden.single { it.pad == "modules.voorbeeld" }
        assertThat(module.omschrijving).isEqualTo("De instellingen van de voorbeeldmodule.")
        assertThat(module.type).isEqualTo(mapOf("soort" to "object"))
    }

    @Test
    fun `een veld draagt zijn metadata mee`() {
        val referentie = samenvoegen()
        val naam = referentie.velden.single { it.pad == "naam" }
        assertThat(naam).isEqualTo(ReferentieVeld("naam", mapOf("soort" to "string"), true, false, false, "De naam van de gemeente, op meerdere regels."))
        assertThat(referentie.velden.single { it.pad == "sleutel" }.nietErfbaar).isTrue()
        assertThat(referentie.velden.single { it.pad == "aantal" }.heeftStandaard).isTrue()
    }

    @Test
    fun `een standaardwaarde uit de runtime komt bij het veld en in de json, en alleen als ze er is`() {
        val gevraagd = mutableListOf<String>()
        val referentie =
            Samensteller.samenvoegen(
                listOf(bron),
                "$pakket.FixtureWortel",
                mapOf(VoorbeeldRegistratie.NAAM to "$pakket.VoorbeeldModule"),
                standaarden = { klasse ->
                    gevraagd += klasse
                    mapOf("aantal" to 5, "optioneel" to null)
                },
            )

        assertThat(referentie.velden.single { it.pad == "aantal" }.standaard).isEqualTo(5)
        assertThat(referentie.velden.single { it.pad == "naam" }.standaard).isNull()
        assertThat(gevraagd).contains("$pakket.FixtureWortel")
        assertThat(referentie.velden.single { it.pad == "optioneel" }.standaardBekend).isTrue()
        assertThat(referentie.velden.single { it.pad == "naam" }.standaardBekend).isFalse()
        val json = referentie.naarJson()
        assertThat(json.substringAfter("\"pad\" : \"aantal\"").substringBefore("\"omschrijving\"")).contains("\"standaard\" : 5")
        assertThat(json.substringAfter("\"pad\" : \"optioneel\"").substringBefore("\"omschrijving\"")).contains("\"standaard\" : null")
        assertThat(json.substringAfter("\"pad\" : \"naam\"").substringBefore("\"omschrijving\"")).doesNotContain("standaard\" :")
    }

    @Test
    fun `een map schrijft een wildcard en een compacte waarde`() {
        val velden = samenvoegen().velden
        assertThat(velden.single { it.pad == "koppelingen" }.type)
            .isEqualTo(mapOf("soort" to "map", "sleutel" to "string", "waarde" to "object"))
        assertThat(velden.single { it.pad == "modules" }.type["waarde"]).isEqualTo("object")
    }

    @Test
    fun `een enum verwijst bij naam, ook binnen een lijst`() {
        val velden = samenvoegen().velden
        assertThat(velden.single { it.pad == "kleur" }.type).isEqualTo(mapOf("soort" to "enum", "enum" to "Kleur"))
        assertThat(velden.single { it.pad == "kleuren" }.type)
            .isEqualTo(mapOf("soort" to "lijst", "element" to mapOf("soort" to "enum", "enum" to "Kleur")))
    }

    @Test
    fun `de enums komen apart met omschrijving en spelling uit de runtime`() {
        val kleur =
            samenvoegen { if (it == "$pakket.Kleur") mapOf("ROOD" to "rood", "BLAUW" to "licht-blauw") else emptyMap() }.enums.single()
        assertThat(kleur.naam).isEqualTo("Kleur")
        assertThat(kleur.waarden).containsExactly(
            ReferentieEnumWaarde("ROOD", "De kleur van een tomaat.", "rood"),
            ReferentieEnumWaarde("BLAUW", null, "licht-blauw"),
        )
    }

    @Test
    fun `zonder spelling staat er geen spelling in het bestand`() {
        assertThat(samenvoegen().naarJson()).doesNotContain("spelling")
    }

    @Test
    fun `het bestand heeft de vorm uit de ADR`() {
        val json =
            Samensteller
                .samenvoegen(
                    listOf(
                        ModuleBron(
                            listOf(KlasseBron("a.W", null, listOf(VeldBron("h", TypeBron(Soort.MAP, sleutel = TypeBron(Soort.STRING), waarde = TypeBron(Soort.STRING)), false, true, true, "Headers.")))),
                            emptyList(),
                        ),
                    ),
                    "a.W",
                    emptyMap(),
                ).naarJson()
        assertThat(json).isEqualTo(
            """
            {
              "versie" : 1,
              "velden" : [ {
                "pad" : "h",
                "type" : {
                  "soort" : "map",
                  "sleutel" : "string",
                  "waarde" : "string"
                },
                "verplicht" : false,
                "heeftStandaard" : true,
                "nietErfbaar" : true,
                "omschrijving" : "Headers."
              } ],
              "enums" : [ ]
            }

            """.trimIndent(),
        )
    }

    @Test
    fun `een klasse zonder bron is een fout met de oplossing erbij`() {
        assertThatThrownBy { Samensteller.samenvoegen(emptyList(), "a.Onbekend", emptyMap()) }
            .hasMessageContaining("a.Onbekend")
            .hasMessageContaining("KSP-processor")
    }

    @Test
    fun `een klasse die naar zichzelf verwijst is een fout`() {
        val lus = KlasseBron("a.L", null, listOf(VeldBron("l", TypeBron(Soort.OBJECT, klasse = "a.L"), false, true, false, null)))
        assertThatThrownBy { Samensteller.samenvoegen(listOf(ModuleBron(listOf(lus), emptyList())), "a.L", emptyMap()) }
            .hasMessageContaining("a.L -> a.L")
    }

    @Test
    fun `dezelfde klasse in twee modules is een fout`() {
        val klasse = KlasseBron("a.W", null, emptyList())
        assertThatThrownBy {
            Samensteller.samenvoegen(listOf(ModuleBron(listOf(klasse), emptyList()), ModuleBron(listOf(klasse), emptyList())), "a.W", emptyMap())
        }.hasMessageContaining("Meerdere modules beschrijven klasse a.W")
    }

    @Test
    fun `een enum zonder bron is een fout`() {
        val klasse = KlasseBron("a.W", null, listOf(VeldBron("e", TypeBron(Soort.ENUM, klasse = "a.E"), true, false, false, null)))
        assertThatThrownBy { Samensteller.samenvoegen(listOf(ModuleBron(listOf(klasse), emptyList())), "a.W", emptyMap()) }
            .hasMessageContaining("enum a.E")
    }

    @Test
    fun `twee enums met dezelfde korte naam zijn een fout`() {
        val klasse =
            KlasseBron(
                "a.W",
                null,
                listOf(
                    VeldBron("x", TypeBron(Soort.ENUM, klasse = "a.E"), true, false, false, null),
                    VeldBron("y", TypeBron(Soort.ENUM, klasse = "b.E"), true, false, false, null),
                ),
            )
        val enums = listOf(EnumBron("a.E", emptyList()), EnumBron("b.E", emptyList()))
        assertThatThrownBy { Samensteller.samenvoegen(listOf(ModuleBron(listOf(klasse), enums)), "a.W", emptyMap()) }
            .hasMessageContaining("Twee enums heten E")
    }
}