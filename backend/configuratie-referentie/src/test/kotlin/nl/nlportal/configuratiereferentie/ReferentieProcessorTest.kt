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

import nl.nlportal.configuratiereferentie.fixture.FixtureWortel
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Seam: de uitvoer van de KSP-processor op de fixtureklassen (`kspTest`, zie build.gradle.kts). */
class ReferentieProcessorTest {
    private val bron: ModuleBron =
        ModuleBron.vanJson(
            checkNotNull(javaClass.classLoader.getResource(ModuleBron.RESOURCE)) { "De processor schreef geen uitvoer" }.readText(),
        )
    private val wortel = "nl.nlportal.configuratiereferentie.fixture.FixtureWortel"

    private fun veld(naam: String) =
        bron.klassen
            .single { it.naam == wortel }
            .velden
            .single { it.naam == naam }

    @Test
    fun `de omschrijving is de KDoc van het veld op een regel`() {
        assertThat(veld("naam").omschrijving).isEqualTo("De naam van de gemeente, op meerdere regels.")
    }

    @Test
    fun `een veld zonder KDoc heeft geen omschrijving`() {
        assertThat(veld("zonderKdoc").omschrijving).isNull()
    }

    @Test
    fun `de klasse krijgt zijn eigen omschrijving`() {
        assertThat(bron.klassen.single { it.naam == wortel }.omschrijving).isEqualTo("De tenantwortel van de fixtures.")
    }

    @Test
    fun `verplicht is niet nullable en zonder standaard`() {
        assertThat(veld("naam").verplicht).isTrue()
        assertThat(veld("aantal").verplicht).isFalse()
        assertThat(veld("optioneel").verplicht).isFalse()
    }

    @Test
    fun `heeftStandaard volgt de standaardwaarde van de parameter`() {
        assertThat(veld("aantal").heeftStandaard).isTrue()
        assertThat(veld("optioneel").heeftStandaard).isTrue()
        assertThat(veld("naam").heeftStandaard).isFalse()
    }

    @Test
    fun `een KDoc boven een annotatie telt als omschrijving van het veld`() {
        assertThat(veld("sleutel").omschrijving).isEqualTo("Een sleutel van één tenant.")
    }

    @Test
    fun `NietErfbaar op de parameter geeft nietErfbaar`() {
        assertThat(veld("sleutel").nietErfbaar).isTrue()
        assertThat(veld("naam").nietErfbaar).isFalse()
    }

    @Test
    fun `scalaire typen`() {
        assertThat(veld("naam").type).isEqualTo(TypeBron(Soort.STRING))
        assertThat(veld("aantal").type).isEqualTo(TypeBron(Soort.GETAL))
        assertThat(veld("aan").type).isEqualTo(TypeBron(Soort.BOOLEAN))
        assertThat(veld("duur").type).isEqualTo(TypeBron(Soort.DUUR))
    }

    @Test
    fun `een value class is zijn ene waarde`() {
        assertThat(veld("geheim").type).isEqualTo(TypeBron(Soort.STRING))
    }

    @Test
    fun `een enum verwijst naar zijn waarden met KDoc`() {
        assertThat(veld("kleur").type).isEqualTo(TypeBron(Soort.ENUM, klasse = "$wortel".replace("FixtureWortel", "Kleur")))
        val kleur = bron.enums.single()
        assertThat(kleur.waarden.map { it.naam }).containsExactly("ROOD", "BLAUW")
        assertThat(kleur.waarden.map { it.omschrijving }).containsExactly("De kleur van een tomaat.", null)
    }

    @Test
    fun `een geneste klasse is een object met eigen velden`() {
        assertThat(veld("nest").type).isEqualTo(TypeBron(Soort.OBJECT, klasse = wortel.replace("FixtureWortel", "Nest")))
        val nest = bron.klassen.single { it.naam.endsWith(".Nest") }
        assertThat(nest.velden.single().omschrijving).isEqualTo("Hoe diep het nest zit.")
    }

    @Test
    fun `een lijst heeft een elementtype`() {
        assertThat(veld("kleuren").type.soort).isEqualTo(Soort.LIJST)
        assertThat(veld("kleuren").type.element?.soort).isEqualTo(Soort.ENUM)
    }

    @Test
    fun `een map heeft een sleutel en een waardetype`() {
        val type = veld("koppelingen").type
        assertThat(type.soort).isEqualTo(Soort.MAP)
        assertThat(type.sleutel).isEqualTo(TypeBron(Soort.STRING))
        assertThat(type.waarde).isEqualTo(TypeBron(Soort.OBJECT, klasse = wortel.replace("FixtureWortel", "Koppeling")))
    }

    @Test
    fun `een vrije structuur is een object zonder klasse`() {
        assertThat(veld("modules").type.waarde).isEqualTo(TypeBron(Soort.OBJECT))
    }

    @Test
    fun `de configuratieklasse van een registratie is een beginpunt`() {
        val module = bron.klassen.single { it.naam.endsWith(".VoorbeeldModule") }
        assertThat(module.velden.single().omschrijving).isEqualTo("Een veld van de module.")
    }

    @Test
    fun `alleen de bereikte klassen komen in de uitvoer`() {
        assertThat(bron.klassen.map { it.naam.substringAfterLast('.') })
            .containsExactlyInAnyOrder("FixtureWortel", "Nest", "Koppeling", "VoorbeeldModule")
        assertThat(FixtureWortel::class.simpleName).isNotNull()
    }

    @Test
    fun `de uitvoer overleeft een rondgang door JSON`() {
        assertThat(ModuleBron.vanJson(bron.naarJson())).isEqualTo(bron)
    }
}