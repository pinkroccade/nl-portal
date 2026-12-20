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
package nl.nlportal.architecture

/**
 * Leest de bouwstenentabellen uit arc42 hoofdstuk 5.7 en toetst ze (#533): TOGAF-ABB's verwijzen naar een principe uit het
 * register, SBB's (modules en pakketten) verwijzen naar een ABB, en elke module en elk pakket is als SBB vermeld.
 */
object BouwstenenRegister {
    private const val BEGIN = "<!-- BEGIN bouwstenen -->"
    private const val END = "<!-- END bouwstenen -->"
    private val abbId = Regex("""ABB-\d+""")
    private val ibbId = Regex("""IBB-\d+""")
    private val patroonId = Regex("""PAT-\d+""")
    private val adrBestand = Regex("""adr/(\d{4}-[^)#\s]+\.md)""")
    private val principeId = Regex("""P-\d{2}""")

    data class Abb(
        val id: String,
        val naam: String,
        val principes: List<String>,
    )

    data class Sbb(
        val pad: String,
        val abbs: List<String>,
    )

    data class Ibb(
        val id: String,
        val term: String,
    )

    data class Patroon(
        val id: String,
        val naam: String,
        val adrs: List<String>,
    )

    data class Register(
        val abbs: List<Abb>,
        val sbbs: List<Sbb>,
        val ibbs: List<Ibb> = emptyList(),
    )

    fun principeIds(principesMarkdown: String): Set<String> = Regex("""(?m)^### (P-\d{2}) """).findAll(principesMarkdown).map { it.groupValues[1] }.toSet()

    /** De termen van GLOSSARY.md: de tekst achter `- **` aan het begin van een regel. */
    fun glossariumTermen(glossarium: String): Set<String> = Regex("""(?m)^- \*\*([^*]+)\*\*""").findAll(glossarium).map { it.groupValues[1] }.toSet()

    fun patronen(markdown: String): List<Patroon> {
        val begin = markdown.indexOf("<!-- BEGIN patronen -->")
        val end = markdown.indexOf("<!-- END patronen -->")
        require(begin >= 0 && end > begin) { "Hoofdstuk 8.11 mist de markeringen voor de patronencatalogus" }
        val rijen =
            markdown
                .substring(begin, end)
                .lines()
                .map { it.trim() }
                .filter { it.startsWith("|") }
                .map { it.trim('|').split("|").map { c -> c.trim() } }
        val kapot = rijen.filter { patroonId.matches(it[0]) && it.size < 4 }
        require(kapot.isEmpty()) { "De patronencatalogus bevat een rij met te weinig kolommen: " + kapot.joinToString { it[0] } }
        return rijen
            .filter { patroonId.matches(it[0]) }
            .map { Patroon(it[0], it[1], adrBestand.findAll(it[3]).map { m -> m.groupValues[1] }.toList()) }
            .also { require(it.isNotEmpty()) { "De patronencatalogus in hoofdstuk 8.11 is leeg" } }
    }

    fun patroonOvertredingen(
        patronen: List<Patroon>,
        bestaandeAdrs: Set<String>,
    ): List<String> =
        patronen
            .groupBy { it.id }
            .filter { it.value.size > 1 }
            .keys
            .map { "patroon $it staat dubbel in de catalogus" } +
            patronen.flatMap { p ->
                buildList {
                    if (p.adrs.isEmpty()) add("patroon ${p.id} (${p.naam}) verwijst naar geen ADR")
                    p.adrs.filter { it !in bestaandeAdrs }.forEach { add("patroon ${p.id} verwijst naar ADR $it, dat niet bestaat") }
                }
            }

    fun parse(markdown: String): Register {
        val begin = markdown.indexOf(BEGIN)
        val end = markdown.indexOf(END)
        require(begin >= 0 && end > begin) { "Hoofdstuk 5.7 mist de markeringen $BEGIN en $END" }
        val regels =
            markdown
                .substring(begin + BEGIN.length, end)
                .lines()
                .map { it.trim() }
                .filter { it.startsWith("|") }
        val rijen = regels.map { regel -> regel.trim('|').split("|").map { it.trim() } }
        val kapot = rijen.filter { r -> r.isNotEmpty() && ((abbId.matches(r[0]) && r.size < 4) || (ibbId.matches(r[0]) && r.size < 3) || (r[0].startsWith("`") && r.size < 3)) }
        require(kapot.isEmpty()) { "Hoofdstuk 5.7 bevat een rij met te weinig kolommen: " + kapot.joinToString { it[0] } }
        val abbs = rijen.filter { it.isNotEmpty() && abbId.matches(it[0]) && it.size >= 4 }.map { Abb(it[0], it[1], principeId.findAll(it[3]).map { m -> m.value }.toList()) }
        val sbbs = rijen.filter { it.isNotEmpty() && it[0].startsWith("`") && it.size >= 3 }.map { Sbb(it[0].trim('`'), abbId.findAll(it[1]).map { m -> m.value }.toList()) }
        val ibbs = rijen.filter { it.isNotEmpty() && ibbId.matches(it[0]) && it.size >= 3 }.map { Ibb(it[0], it[1]) }
        require(abbs.isNotEmpty() && sbbs.isNotEmpty()) { "Hoofdstuk 5.7 bevat geen ABB- of SBB-tabel" }
        return Register(abbs, sbbs, ibbs)
    }

    /**
     * @param principes de principe-ID's uit het register
     * @param modules alle modules en pakketten die bestaan, als repo-relatief pad
     * @param bestaand de SBB-paden waarvan de map bestaat
     */
    fun overtredingen(
        register: Register,
        principes: Set<String>,
        modules: Set<String>,
        bestaand: Set<String>,
        glossariumTermen: Set<String> = emptySet(),
    ): List<String> {
        val abbIds = register.abbs.map { it.id }.toSet()
        val gebruikteAbbs = register.sbbs.flatMap { it.abbs }.toSet()
        val dubbelAbb =
            register.abbs
                .groupBy { it.id }
                .filter { it.value.size > 1 }
                .keys
                .map { "ABB $it staat dubbel in het register" }
        val dubbelSbb =
            register.sbbs
                .groupBy { it.pad }
                .filter { it.value.size > 1 }
                .keys
                .map { "SBB $it staat dubbel in het register" }
        val abbFouten =
            register.abbs.flatMap { abb ->
                buildList {
                    if (abb.principes.isEmpty()) add("ABB ${abb.id} (${abb.naam}) verwijst naar geen principe")
                    abb.principes.filter { it !in principes }.forEach { add("ABB ${abb.id} verwijst naar $it, dat niet in het principeregister staat") }
                    if (abb.id !in gebruikteAbbs) add("ABB ${abb.id} (${abb.naam}) heeft geen SBB dat hem realiseert")
                }
            }
        val sbbFouten =
            register.sbbs.flatMap { sbb ->
                buildList {
                    if (sbb.abbs.isEmpty()) add("SBB ${sbb.pad} realiseert geen ABB")
                    sbb.abbs.filter { it !in abbIds }.forEach { add("SBB ${sbb.pad} verwijst naar $it, dat niet als ABB bestaat") }
                    if (sbb.pad !in bestaand) add("SBB ${sbb.pad} bestaat niet als map")
                }
            }
        val ibbFouten =
            register.ibbs.flatMap { ibb ->
                buildList {
                    if (glossariumTermen.none { it == ibb.term || it.substringBefore(" (") == ibb.term }) add("IBB ${ibb.id} verwijst naar de term '${ibb.term}', die niet in GLOSSARY.md staat")
                }
            } +
                register.ibbs
                    .groupBy { it.id }
                    .filter { it.value.size > 1 }
                    .keys
                    .map { "IBB $it staat dubbel in het register" }
        val niemandsland = (modules - register.sbbs.map { it.pad }.toSet()).sorted().map { "module $it is niet vermeld als SBB in hoofdstuk 5.7" }
        return dubbelAbb + dubbelSbb + abbFouten + sbbFouten + ibbFouten + niemandsland
    }
}