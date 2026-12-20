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
package nl.nlportal.app.tenancy

import nl.nlportal.configuratiereferentie.EnumBron
import nl.nlportal.configuratiereferentie.EnumWaardeBron
import nl.nlportal.configuratiereferentie.KlasseBron
import nl.nlportal.configuratiereferentie.ModuleBron
import nl.nlportal.configuratiereferentie.Soort
import nl.nlportal.configuratiereferentie.TypeBron
import nl.nlportal.configuratiereferentie.VeldBron
import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import nl.nlportal.core.tenancy.TenantModules
import nl.nlportal.core.tenancy.TenantbestandWaarde
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.reflect.KClass

/** Seam: referentie.json uit de processoruitvoer van core en de modules (echte KDoc, via KSP) en de runtime (modulenamen, spelling). */
class ConfiguratieReferentieGeneratorTest {
    data class VoorbeeldConfiguratie(
        val soort: Soort2,
    )

    enum class Soort2(
        override val waarde: String,
    ) : TenantbestandWaarde {
        EEN("een-ding"),
    }

    class VoorbeeldRegistratie : TenantModuleConfiguratie<VoorbeeldConfiguratie> {
        override val naam = "voorbeeld"
        override val klasse: KClass<VoorbeeldConfiguratie> = VoorbeeldConfiguratie::class
    }

    data class ZonderSpellingConfiguratie(
        val soort: Gewoon,
    )

    enum class Gewoon { A }

    class ZonderSpellingRegistratie : TenantModuleConfiguratie<ZonderSpellingConfiguratie> {
        override val naam = "zonder-spelling"
        override val klasse: KClass<ZonderSpellingConfiguratie> = ZonderSpellingConfiguratie::class
    }

    private val voorbeeldKlasse = VoorbeeldConfiguratie::class.qualifiedName!!
    private val voorbeeldEnum = Soort2::class.qualifiedName!!

    private val voorbeeldBron =
        ModuleBron(
            listOf(
                KlasseBron(
                    voorbeeldKlasse,
                    "De voorbeeldmodule.",
                    listOf(VeldBron("soort", TypeBron(Soort.ENUM, klasse = voorbeeldEnum), true, false, false, "Het soort.")),
                ),
            ),
            listOf(EnumBron(voorbeeldEnum, listOf(EnumWaardeBron("EEN", null)))),
        )

    @Test
    fun `core beschrijft de eigen velden met hun KDoc en metadata`() {
        val json = ConfiguratieReferentieGenerator.generate(TenantModules.GEEN)
        assertThat(json)
            .contains("\"pad\" : \"thema.footer.privacy\"")
            .contains("\"pad\" : \"koppelingen.*.url\"")
            .contains("\"pad\" : \"authenticatie.issuer\"")
    }

    @Test
    fun `een veld met NietErfbaar is nietErfbaar in het bestand`() {
        val json = ConfiguratieReferentieGenerator.generate(TenantModules.GEEN)
        val issuer = json.substringAfter("\"pad\" : \"authenticatie.issuer\"").substringBefore("\"omschrijving\"")
        assertThat(issuer).contains("\"nietErfbaar\" : true")
    }

    @Test
    fun `de spelling van een enumwaarde komt uit de runtime`() {
        val json = ConfiguratieReferentieGenerator.generate(TenantModules.GEEN)
        assertThat(json).contains("\"spelling\" : \"digid-machtigen\"")
    }

    @Test
    fun `een module komt onder zijn naam uit de runtime, ook met een geneste enum`() {
        val modules = TenantModules.van(listOf(VoorbeeldRegistratie()))
        val json = ConfiguratieReferentieGenerator.generate(coreBronnen() + voorbeeldBron, modules)
        assertThat(json)
            .contains("\"pad\" : \"modules.voorbeeld\"")
            .contains("\"pad\" : \"modules.voorbeeld.soort\"")
            .contains("\"omschrijving\" : \"De voorbeeldmodule.\"")
            .contains("\"spelling\" : \"een-ding\"")
    }

    @Test
    fun `een enum zonder eigen spelling krijgt er geen`() {
        val modules = TenantModules.van(listOf(ZonderSpellingRegistratie()))
        val klasse = ZonderSpellingConfiguratie::class.qualifiedName!!
        val soort = Gewoon::class.qualifiedName!!
        val bron =
            ModuleBron(
                listOf(KlasseBron(klasse, null, listOf(VeldBron("soort", TypeBron(Soort.ENUM, klasse = soort), true, false, false, null)))),
                listOf(EnumBron(soort, listOf(EnumWaardeBron("A", null)))),
            )

        val json = ConfiguratieReferentieGenerator.generate(coreBronnen() + bron, modules)

        assertThat(json.substringAfter("\"naam\" : \"Gewoon\"").substringBefore("\"naam\" : \"Inlogmiddel\"")).doesNotContain("spelling")
    }

    @Test
    fun `de check keurt een verouderd bestand af en een actueel bestand goed`(
        @TempDir map: Path,
    ) {
        val bestand = map.resolve("referentie.json")
        assertThat(ConfiguratieReferentieGenerator.isActueel(bestand, "{}\n")).isFalse()

        Files.writeString(bestand, "{}\n")
        assertThat(ConfiguratieReferentieGenerator.isActueel(bestand, "{}\n")).isTrue()
        assertThat(ConfiguratieReferentieGenerator.isActueel(bestand, "{ }\n")).isFalse()

        Files.writeString(bestand, "{}\r\n")
        assertThat(ConfiguratieReferentieGenerator.isActueel(bestand, "{}\n")).isTrue()
    }

    @Test
    fun `main schrijft het bestand en de check slaagt daarna`(
        @TempDir map: Path,
    ) {
        val bestand = map.resolve("schema").resolve("referentie.json")

        ConfiguratieReferentieGenerator.main(arrayOf(bestand.toString()))
        ConfiguratieReferentieGenerator.main(arrayOf(bestand.toString(), "--check"))

        assertThat(Files.readString(bestand)).startsWith("{\n  \"versie\" : 1,")
    }

    @Test
    fun `main met check faalt op een verouderd of ontbrekend bestand en schrijft niets`(
        @TempDir map: Path,
    ) {
        val bestand = map.resolve("referentie.json")

        assertThatThrownBy { ConfiguratieReferentieGenerator.main(arrayOf(bestand.toString(), "--check")) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("mise run backend:referentie")
        assertThat(bestand).doesNotExist()

        Files.writeString(bestand, "verouderd")
        assertThatThrownBy { ConfiguratieReferentieGenerator.main(arrayOf(bestand.toString(), "--check")) }
            .isInstanceOf(IllegalStateException::class.java)
        assertThat(Files.readString(bestand)).isEqualTo("verouderd")
    }

    @Test
    fun `main zonder bestandsnaam is een fout`() {
        assertThatThrownBy { ConfiguratieReferentieGenerator.main(emptyArray()) }.hasMessageContaining("doelbestand")
    }

    private fun coreBronnen(): List<ModuleBron> = ConfiguratieReferentieGenerator.bronnenUitSysteemeigenschap()
}