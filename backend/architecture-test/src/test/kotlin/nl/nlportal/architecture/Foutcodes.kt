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

import org.assertj.core.api.Assertions.assertThat
import java.nio.file.Files
import java.nio.file.Path

/** Een Kotlin-bronbestand onder `src/main` met het oppervlak (`graphql` of `rest`) van zijn module. */
data class Bron(
    val oppervlak: String,
    val tekst: String,
)

/**
 * Het contract van de foutcodes (ticket #559): leest uit de bronnen welke codes een GraphQL-fout of REST-antwoord kan dragen.
 * Herkend worden `"code" to "X"` (een extensions- of antwoordmap), `RestProbleem.probleem(<status>, "X", ...)` (#1151) en `intern(<fout>, [<melding>,] "X")`, de drie vormen
 * waarmee de handlers een code zetten, en de enum-items `NAAM("X", ...)` van een enum die `BekendeFout` implementeert (ticket
 * #931). Een regel is `<oppervlak>: <code>`; het oppervlak is `graphql` voor de module `graphql` en `rest` voor alle andere.
 * De codes van een `BekendeFout` horen altijd bij `graphql`, in welke module de enum ook staat.
 */
object Foutcodes {
    private val patronen =
        listOf(
            Regex("\"code\"\\s+to\\s+\"([A-Z][A-Z_]+)\""),
            Regex("\\bprobleem\\(\\s*[\\w.]+\\s*,\\s*\"([A-Z][A-Z_]+)\""),
            Regex("\\bintern\\(\\s*\\w+\\s*,\\s*(?:\"[^\"]*\"\\s*,\\s*)?\"([A-Z][A-Z_]+)\"\\s*\\)"),
        )

    private val enumItem = Regex("\\b[A-Z][A-Z0-9_]*\\(\\s*\"([A-Z][A-Z_]+)\"\\s*,")

    /** Een enum die `BekendeFout` implementeert (`: BekendeFout` of `BekendeFout {`) levert de codes van haar enum-items. */
    private val implementeertBekendeFout = Regex(":\\s*BekendeFout\\b|\\bBekendeFout\\s*\\{")

    /** De codes in de bronteksten per oppervlak, gesorteerd en zonder dubbelen. */
    fun scan(bronnen: List<Bron>): List<String> =
        bronnen
            .flatMap { bron ->
                val uitHandlers = patronen.flatMap { patroon -> patroon.findAll(bron.tekst).map { "${bron.oppervlak}: ${it.groupValues[1]}" }.toList() }
                val uitBekendeFout =
                    if (implementeertBekendeFout.containsMatchIn(bron.tekst)) {
                        enumItem.findAll(bron.tekst).map { "graphql: ${it.groupValues[1]}" }.toList()
                    } else {
                        emptyList()
                    }
                uitHandlers + uitBekendeFout
            }.distinct()
            .sorted()

    /** De bronteksten van alle Kotlin-bestanden onder `src/main` van de [modules], per bestand met zijn oppervlak. */
    fun bronnen(modules: List<Path>): List<Bron> =
        modules
            .flatMap { module ->
                val oppervlak = if (module.fileName.toString() == "graphql") "graphql" else "rest"
                val bronmap = module.resolve("src/main")
                if (!Files.isDirectory(bronmap)) {
                    emptyList()
                } else {
                    Files.walk(bronmap).use { paden -> paden.filter { it.toString().endsWith(".kt") }.map { Bron(oppervlak, Files.readString(it)) }.toList() }
                }
            }

    fun assertGelijk(
        snapshot: List<String>,
        actueel: List<String>,
    ) {
        val verdwenen = snapshot - actueel.toSet()
        val nieuw = actueel - snapshot.toSet()
        assertThat(verdwenen + nieuw)
            .describedAs(
                "Foutcodes wijken af van foutcodes.snapshot. Verdwenen of hernoemd (breekt de frontend): $verdwenen. " +
                    "Nieuw (werk de snapshot bewust bij): $nieuw",
            ).isEmpty()
    }
}