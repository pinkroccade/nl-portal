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

import tools.jackson.databind.json.JsonMapper

/**
 * Bouwt `referentie.json` (ADR 0038 besluit 4) uit de processoruitvoer van alle modules: een vlakke, gesorteerde lijst van velden
 * per pad vanaf de tenantwortel, plus de enums waar die naar verwijzen. Geen tenantwaarden, alleen metadata.
 *
 * Padsegmenten: een veld is `naam`, een map- of lijstelement is `*` (`koppelingen.*.url`). Een module komt onder `modules.<naam>`.
 */
object Samensteller {
    private const val MODULES = "modules"

    /**
     * @param wortel de volledige klassenaam van de tenantwortel (`TenantBestand`)
     * @param modules per modulenaam de volledige klassenaam van de configuratieklasse; de naam is een `const val` in de
     *   registratieklasse, die KSP niet doorrekent, dus de aanroeper leest hem uit de runtime (`TenantModuleConfiguratie.naam`)
     * @param standaarden per klasse (volledige klassenaam) per veldnaam de standaardwaarde als JSON-waarde, `null` als de standaard `null`
     *   is (niet ingesteld); een veld dat ontbreekt heeft geen betrouwbare standaard; KSP levert alleen of er een standaard is (ADR 0038 besluit 2), de waarde komt uit de runtime
     * @param spellingen per enum (volledige klassenaam) de spelling in het tenantbestand per waardenaam; die levert KSP niet
     */
    fun samenvoegen(
        bronnen: List<ModuleBron>,
        wortel: String,
        modules: Map<String, String>,
        spellingen: (String) -> Map<String, String> = { emptyMap() },
        standaarden: (klasse: String) -> Map<String, Any?> = { emptyMap() },
    ): Referentie {
        val klassen = unieke(bronnen.flatMap { it.klassen }, "klasse") { it.naam }
        val enums = unieke(bronnen.flatMap { it.enums }, "enum") { it.naam }
        val velden = mutableListOf<ReferentieVeld>()
        val gebruikteEnums = sortedMapOf<String, EnumBron>()

        fun enumVerwijzing(klasse: String): String {
            val bron = enums[klasse] ?: error("Geen bron voor enum $klasse: draait de KSP-processor in de module van die enum?")
            val naam = klasse.substringAfterLast('.')
            gebruikteEnums[naam]?.let { check(it === bron) { "Twee enums heten $naam: ${it.naam} en $klasse" } }
            gebruikteEnums[naam] = bron
            return naam
        }

        fun type(t: TypeBron): Map<String, Any?> = typeKnoop(t, ::enumVerwijzing)

        fun daal(
            t: TypeBron,
            pad: String,
            stap: (String, String) -> Unit,
        ) {
            when (t.soort) {
                Soort.ENUM -> enumVerwijzing(checkNotNull(t.klasse) { "Een enum zonder klasse" })
                Soort.OBJECT -> t.klasse?.let { stap(it, pad) }
                Soort.LIJST -> daal(checkNotNull(t.element) { "Een lijst zonder elementtype" }, "$pad.*", stap)
                Soort.MAP -> daal(checkNotNull(t.waarde) { "Een map zonder waardetype" }, "$pad.*", stap)
            }
        }

        fun loop(
            klasse: String,
            voorvoegsel: String,
            keten: List<String>,
        ) {
            check(klasse !in keten) { "De configuratieklassen verwijzen naar zichzelf: ${(keten + klasse).joinToString(" -> ")}" }
            val bron = klassen[klasse] ?: error("Geen bron voor klasse $klasse: draait de KSP-processor in de module van die klasse?")
            bron.velden.forEach { veld ->
                val pad = voorvoegsel + veld.naam
                velden +=
                    ReferentieVeld(
                        pad,
                        type(veld.type),
                        veld.verplicht,
                        veld.heeftStandaard,
                        veld.nietErfbaar,
                        veld.omschrijving,
                        standaarden(klasse)[veld.naam].takeIf { veld.heeftStandaard },
                        veld.heeftStandaard && veld.naam in standaarden(klasse),
                    )
                if (voorvoegsel.isEmpty() && veld.naam == MODULES) {
                    modules.toSortedMap().forEach { (naam, moduleKlasse) ->
                        val moduleBron = klassen[moduleKlasse] ?: error("Geen bron voor klasse $moduleKlasse van module '$naam'")
                        velden += ReferentieVeld("$MODULES.$naam", mapOf("soort" to Soort.OBJECT), false, false, false, moduleBron.omschrijving)
                        loop(moduleKlasse, "$MODULES.$naam.", keten + klasse)
                    }
                } else {
                    daal(veld.type, pad) { k, p -> loop(k, "$p.", keten + klasse) }
                }
            }
        }

        loop(wortel, "", emptyList())
        val paden = velden.map { it.pad }
        check(paden.size == paden.toSet().size) { "Dubbele paden: ${paden.groupBy { it }.filterValues { it.size > 1 }.keys}" }
        return Referentie(
            velden = velden.sortedBy { it.pad },
            enums =
                gebruikteEnums.map { (naam, bron) ->
                    val spelling = spellingen(bron.naam)
                    ReferentieEnum(naam, bron.waarden.map { ReferentieEnumWaarde(it.naam, it.omschrijving, spelling[it.naam]) })
                },
        )
    }

    private fun typeKnoop(
        t: TypeBron,
        enumVerwijzing: (String) -> String,
    ): Map<String, Any?> {
        val knoop = linkedMapOf<String, Any?>("soort" to t.soort)
        if (t.soort == Soort.ENUM) knoop["enum"] = enumVerwijzing(checkNotNull(t.klasse) { "Een enum zonder klasse" })
        t.element?.let { knoop["element"] = compact(typeKnoop(it, enumVerwijzing)) }
        t.sleutel?.let { knoop["sleutel"] = compact(typeKnoop(it, enumVerwijzing)) }
        t.waarde?.let { knoop["waarde"] = compact(typeKnoop(it, enumVerwijzing)) }
        return knoop
    }

    /** Een geneste type zonder meer dan zijn soort staat als tekst (`"waarde": "string"`), zoals in de ADR. */
    private fun compact(knoop: Map<String, Any?>): Any = if (knoop.size == 1) knoop.getValue("soort") ?: error("Een type zonder soort") else knoop

    private fun <T> unieke(
        items: List<T>,
        wat: String,
        naam: (T) -> String,
    ): Map<String, T> {
        items
            .groupBy(naam)
            .filterValues { it.size > 1 }
            .keys
            .firstOrNull()
            ?.let { error("Meerdere modules beschrijven $wat $it") }
        return items.associateBy(naam)
    }
}

data class ReferentieVeld(
    val pad: String,
    val type: Map<String, Any?>,
    val verplicht: Boolean,
    val heeftStandaard: Boolean,
    val nietErfbaar: Boolean,
    val omschrijving: String?,
    /** De standaardwaarde als JSON-waarde (tekst, getal, boolean, lijst of map); `null` als er geen is of ze niet betrouwbaar af te leiden is. */
    val standaard: Any? = null,
    /** Of de standaard bekend is; dan is `standaard` `null` voor een standaard die niet is ingesteld. */
    val standaardBekend: Boolean = standaard != null,
)

data class ReferentieEnumWaarde(
    val naam: String,
    val omschrijving: String?,
    /** De spelling in het tenantbestand (`digid-machtigen`); `null` als de enum geen eigen spelling heeft. */
    val spelling: String?,
)

data class ReferentieEnum(
    val naam: String,
    val waarden: List<ReferentieEnumWaarde>,
)

data class Referentie(
    val velden: List<ReferentieVeld>,
    val enums: List<ReferentieEnum>,
) {
    fun naarJson(): String {
        val json =
            linkedMapOf<String, Any?>(
                "versie" to ModuleBron.VERSIE,
                "velden" to
                    velden.map {
                        linkedMapOf<String, Any?>(
                            "pad" to it.pad,
                            "type" to it.type,
                            "verplicht" to it.verplicht,
                            "heeftStandaard" to it.heeftStandaard,
                            "nietErfbaar" to it.nietErfbaar,
                        ).also { veld ->
                            if (it.standaardBekend) veld["standaard"] = it.standaard
                            veld["omschrijving"] = it.omschrijving
                        }
                    },
                "enums" to
                    enums.map { e ->
                        linkedMapOf(
                            "naam" to e.naam,
                            "waarden" to
                                e.waarden.map { w ->
                                    linkedMapOf<String, Any?>("naam" to w.naam, "omschrijving" to w.omschrijving).also {
                                        w.spelling?.let { s -> it["spelling"] = s }
                                    }
                                },
                        )
                    },
            )
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(json).replace("\r\n", "\n") + "\n"
    }

    private companion object {
        val mapper: JsonMapper = JsonMapper.builder().build()
    }
}