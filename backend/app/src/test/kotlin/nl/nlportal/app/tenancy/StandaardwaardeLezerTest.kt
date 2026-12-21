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

import nl.nlportal.core.tenancy.GeheimVerwijzing
import nl.nlportal.core.tenancy.NietErfbaar
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.Sessie
import nl.nlportal.core.tenancy.TenantbestandWaarde
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Duration

/** Seam: de standaardwaarde van een configuratieveld, gelezen uit een instantie met alleen de verplichte velden (ADR 0038 besluit 2, #1369). */
class StandaardwaardeLezerTest {
    enum class Kleur(
        override val waarde: String,
    ) : TenantbestandWaarde {
        ROOD("rood-oranje"),
        BLAUW("blauw"),
    }

    enum class Gewoon { EEN, TWEE }

    data class Voorbeeld(
        val verplicht: String,
        val verplichtGetal: Int,
        val verplichteLijst: List<String>,
        val verplichtGeheim: GeheimVerwijzing,
        val verplichteKleur: Kleur,
        val verplichtOin: Oin,
        val verplichtDuur: Duration,
        val nest: Nest,
        val tekst: String = "vast",
        val aantal: Int = 5,
        val lang: Long = 7L,
        val aan: Boolean = true,
        val duur: Duration = Duration.ofMinutes(15),
        val uren: Duration = Duration.ofHours(8),
        val kleur: Kleur = Kleur.ROOD,
        val gewoon: Gewoon = Gewoon.TWEE,
        val leeg: List<String> = emptyList(),
        val kleuren: List<Kleur> = listOf(Kleur.ROOD, Kleur.BLAUW),
        val sleutels: Map<String, String> = emptyMap(),
        val gevuld: Map<String, Int> = mapOf("a" to 1),
        val optioneel: String? = null,
        val afhankelijk: String = verplicht + "-x",
        val afhankelijkGetal: Int = verplichtGetal + 1,
        val afhankelijkeLijst: List<String> = verplichteLijst,
        val afhankelijkeKleur: Kleur = verplichteKleur,
        val afhankelijkeDuur: Duration = verplichtDuur,
        val afhankelijkOin: String = verplichtOin.value,
        val afhankelijkGeheim: String = verplichtGeheim.naam,
        val afhankelijkeLengte: Int = verplicht.length,
        val afhankelijkPositief: Boolean = verplichtGetal > 0,
        val geneste: Nest = Nest("x"),
        @NietErfbaar val tenantSpecifiek: String = "intern",
    )

    data class Nest(
        val naam: String,
        val sessie: Sessie = Sessie(),
    )

    data class AlleenVerplicht(
        val naam: String,
    )

    data class MetGeheimStandaard(
        val naam: String,
        val geheim: GeheimVerwijzing? = GeheimVerwijzing("een-naam"),
        val geheimTekst: String = "x",
    )

    class GeenDataclass(
        val naam: String = "x",
    )

    data class MetInitControle(
        val naam: String,
        val tekst: String = "x",
    ) {
        init {
            require(naam.length > 1) { "te kort" }
        }
    }

    class MetPrivateVal(
        private val verborgen: String = "x",
    ) {
        fun lees() = verborgen
    }

    private val standaarden = StandaardwaardeLezer.lees(Voorbeeld::class)

    @Test
    fun `scalaire standaarden komen als JSON-waarde`() {
        assertThat(standaarden)
            .containsEntry("tekst", "vast")
            .containsEntry("aantal", 5)
            .containsEntry("lang", 7L)
            .containsEntry("aan", true)
    }

    @Test
    fun `een duur komt als ISO-8601 zoals in het tenantbestand`() {
        assertThat(standaarden).containsEntry("duur", "PT15M").containsEntry("uren", "PT8H")
    }

    @Test
    fun `een enum komt met zijn spelling in het tenantbestand, of met zijn naam zonder spelling`() {
        assertThat(standaarden).containsEntry("kleur", "rood-oranje").containsEntry("gewoon", "TWEE")
    }

    @Test
    fun `lijsten en maps komen als JSON-lijst en JSON-map, met spelling voor enumelementen`() {
        assertThat(standaarden)
            .containsEntry("leeg", emptyList<String>())
            .containsEntry("kleuren", listOf("rood-oranje", "blauw"))
            .containsEntry("sleutels", emptyMap<String, String>())
            .containsEntry("gevuld", mapOf("a" to 1))
    }

    @Test
    fun `een standaard die niet af te leiden is ontbreekt, geen onjuiste waarde`() {
        assertThat(standaarden.keys)
            .describedAs("null (geen standaard), een nest (de velden erin hebben hun eigen standaard), een standaard die van een ander veld afhangt")
            .doesNotContain(
                "geneste",
                "afhankelijk",
                "afhankelijkGetal",
                "afhankelijkeLijst",
                "afhankelijkeKleur",
                "afhankelijkeDuur",
                "afhankelijkOin",
                "afhankelijkGeheim",
                "afhankelijkeLengte",
                "afhankelijkPositief",
            )
    }

    @Test
    fun `een niet-erfbaar veld krijgt nooit een standaard in het artefact`() {
        assertThat(standaarden).doesNotContainKey("tenantSpecifiek")
    }

    @Test
    fun `verplichte velden hebben geen standaard`() {
        assertThat(standaarden.keys).doesNotContain("verplicht", "verplichtGetal", "verplichteLijst", "verplichtGeheim", "verplichteKleur", "verplichtOin", "verplichtDuur", "nest")
    }

    @Test
    fun `een geheimverwijzing als standaard komt nooit in het artefact`() {
        val lezen = StandaardwaardeLezer.lees(MetGeheimStandaard::class)

        assertThat(lezen).doesNotContainKey("geheim").containsEntry("geheimTekst", "x")
    }

    @Test
    fun `een geneste klasse leest zijn eigen standaarden`() {
        assertThat(StandaardwaardeLezer.lees(Nest::class)).doesNotContainKey("sessie").doesNotContainKey("naam")
        assertThat(StandaardwaardeLezer.lees(Sessie::class)).containsEntry("inactiviteit", "PT15M").containsEntry("absoluut", "PT8H")
    }

    @Test
    fun `een klasse zonder standaarden geeft een lege map`() {
        assertThat(StandaardwaardeLezer.lees(AlleenVerplicht::class)).isEmpty()
    }

    @Test
    fun `een standaard die null is staat er als null, anders dan een standaard die niet af te leiden is`() {
        assertThat(standaarden).containsKey("optioneel").containsEntry("optioneel", null)
        assertThat(standaarden).doesNotContainKey("geneste")
    }

    @Test
    fun `een gewone klasse met een primaire constructor wordt ook gelezen`() {
        assertThat(StandaardwaardeLezer.lees(GeenDataclass::class)).containsEntry("naam", "x")
    }

    @Test
    fun `een klasse zonder primaire constructor geeft een lege map`() {
        assertThat(StandaardwaardeLezer.lees(String::class)).isEmpty()
    }

    @Test
    fun `een klasse waarvan de init een dummywaarde weigert geeft een lege map, geen onjuiste waarde`() {
        assertThat(StandaardwaardeLezer.lees(MetInitControle::class)).isEmpty()
    }

    @Test
    fun `een standaard die niet te lezen is, bijvoorbeeld een private val, is een heldere fout`() {
        assertThatThrownBy { StandaardwaardeLezer.lees(MetPrivateVal::class) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("MetPrivateVal.verborgen")
            .hasMessageContaining("publieke")
    }
}