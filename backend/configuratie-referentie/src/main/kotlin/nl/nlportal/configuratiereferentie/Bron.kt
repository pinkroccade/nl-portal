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

/** De soorten waarin `referentie.json` een veldtype uitdrukt (ADR 0038 besluit 4). */
object Soort {
    const val STRING = "string"
    const val GETAL = "getal"
    const val BOOLEAN = "boolean"
    const val DUUR = "duur"
    const val OBJECT = "object"
    const val LIJST = "lijst"
    const val MAP = "map"
    const val ENUM = "enum"
}

/**
 * Het type van een veld zoals de processor het ziet. [klasse] is bij een object of enum de volledige klassenaam (een object
 * zonder [klasse] is een vrije structuur); [element] hoort bij een lijst, [sleutel] en [waarde] bij een map.
 */
data class TypeBron(
    val soort: String,
    val klasse: String? = null,
    val element: TypeBron? = null,
    val sleutel: TypeBron? = null,
    val waarde: TypeBron? = null,
) {
    fun naarMap(): Map<String, Any?> =
        linkedMapOf<String, Any?>("soort" to soort).also {
            klasse?.let { k -> it["klasse"] = k }
            element?.let { e -> it["element"] = e.naarMap() }
            sleutel?.let { s -> it["sleutel"] = s.naarMap() }
            waarde?.let { w -> it["waarde"] = w.naarMap() }
        }

    companion object {
        fun vanMap(map: Map<*, *>): TypeBron =
            TypeBron(
                soort = map["soort"] as String,
                klasse = map["klasse"] as String?,
                element = (map["element"] as Map<*, *>?)?.let(::vanMap),
                sleutel = (map["sleutel"] as Map<*, *>?)?.let(::vanMap),
                waarde = (map["waarde"] as Map<*, *>?)?.let(::vanMap),
            )
    }
}

/** Eén constructorveld van een configuratieklasse. [omschrijving] is de KDoc boven het veld, `null` als die ontbreekt. */
data class VeldBron(
    val naam: String,
    val type: TypeBron,
    val verplicht: Boolean,
    val heeftStandaard: Boolean,
    val nietErfbaar: Boolean,
    val omschrijving: String?,
)

data class KlasseBron(
    val naam: String,
    val omschrijving: String?,
    val velden: List<VeldBron>,
)

data class EnumWaardeBron(
    val naam: String,
    val omschrijving: String?,
)

data class EnumBron(
    val naam: String,
    val waarden: List<EnumWaardeBron>,
)

/**
 * De uitvoer van de processor voor één Gradle-module: de klassen en enums uit de bron van die module. Een klasse uit een andere
 * module is voor KSP een classfile zonder KDoc, dus elke module beschrijft alleen zijn eigen klassen (ADR 0038 besluit 3).
 */
data class ModuleBron(
    val klassen: List<KlasseBron>,
    val enums: List<EnumBron>,
) {
    fun naarJson(): String {
        val json =
            linkedMapOf<String, Any?>(
                "versie" to VERSIE,
                "klassen" to
                    klassen.sortedBy { it.naam }.map { k ->
                        linkedMapOf(
                            "naam" to k.naam,
                            "omschrijving" to k.omschrijving,
                            "velden" to
                                k.velden.map { v ->
                                    linkedMapOf(
                                        "naam" to v.naam,
                                        "type" to v.type.naarMap(),
                                        "verplicht" to v.verplicht,
                                        "heeftStandaard" to v.heeftStandaard,
                                        "nietErfbaar" to v.nietErfbaar,
                                        "omschrijving" to v.omschrijving,
                                    )
                                },
                        )
                    },
                "enums" to
                    enums.sortedBy { it.naam }.map { e ->
                        linkedMapOf(
                            "naam" to e.naam,
                            "waarden" to e.waarden.map { linkedMapOf("naam" to it.naam, "omschrijving" to it.omschrijving) },
                        )
                    },
            )
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(json).replace("\r\n", "\n") + "\n"
    }

    companion object {
        const val VERSIE = 1

        /** Waar de processor zijn uitvoer neerzet, onder `build/generated/ksp/main/resources` van de module (niet in de jar). */
        const val RESOURCE = "META-INF/nl-portal/configuratie-klassen.json"

        private val mapper = JsonMapper.builder().build()

        fun vanJson(json: String): ModuleBron {
            val wortel = mapper.readValue(json, Map::class.java)
            check(wortel["versie"] == VERSIE) { "Onbekende versie van de processoruitvoer: ${wortel["versie"]}" }
            return ModuleBron(
                klassen =
                    (wortel["klassen"] as List<*>).map { k ->
                        k as Map<*, *>
                        KlasseBron(
                            naam = k["naam"] as String,
                            omschrijving = k["omschrijving"] as String?,
                            velden =
                                (k["velden"] as List<*>).map { v ->
                                    v as Map<*, *>
                                    VeldBron(
                                        naam = v["naam"] as String,
                                        type = TypeBron.vanMap(v["type"] as Map<*, *>),
                                        verplicht = v["verplicht"] as Boolean,
                                        heeftStandaard = v["heeftStandaard"] as Boolean,
                                        nietErfbaar = v["nietErfbaar"] as Boolean,
                                        omschrijving = v["omschrijving"] as String?,
                                    )
                                },
                        )
                    },
                enums =
                    (wortel["enums"] as List<*>).map { e ->
                        e as Map<*, *>
                        EnumBron(
                            naam = e["naam"] as String,
                            waarden = (e["waarden"] as List<*>).map { w -> (w as Map<*, *>).let { EnumWaardeBron(it["naam"] as String, it["omschrijving"] as String?) } },
                        )
                    },
            )
        }
    }
}