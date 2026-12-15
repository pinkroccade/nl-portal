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

import java.nio.file.Files
import java.nio.file.Path

/**
 * Zoekt `!!` in Kotlin-broncode, buiten commentaar en tekstliteralen (een `${...}`-sjabloon in een tekst telt wel als code).
 *
 * Een ArchUnit-regel kan dit niet betrouwbaar: Kotlin vertaalt `!!` naar `Intrinsics.checkNotNull(Object)`, maar die aanroep komt ook
 * voort uit `requireNotNull`/`checkNotNull`, uit slimme casts op platformtypen en uit inline-code van de standaardbibliotheek. Een regel
 * op die aanroep gaf tientallen valse treffers, onder meer in `bff-authentication`, waar geen enkele `!!` staat.
 */
object NotNullAssertionScan {
    data class Treffer(
        val bestand: String,
        val regel: Int,
    )

    /** Een open tekst ([scheiding] is het openende teken) of, als [scheiding] leeg is, een codegebied met [accolades] open accolades. */
    private class Kader(
        val scheiding: String?,
        var accolades: Int = 0,
    )

    fun scan(
        bestand: String,
        bron: String,
    ): List<Treffer> {
        val treffers = mutableListOf<Treffer>()
        val kaders = ArrayDeque<Kader>().apply { addLast(Kader(null)) }
        var regel = 1
        var i = 0

        fun vooruit(aantal: Int) {
            repeat(aantal) { if (bron.getOrNull(i + it) == '\n') regel++ }
            i += aantal
        }

        while (i < bron.length) {
            val kader = kaders.last()
            val scheiding = kader.scheiding
            if (scheiding != null) {
                when {
                    scheiding != RAW && bron[i] == '\\' -> {
                        vooruit(2)
                    }

                    scheiding != RAW && bron[i] == '\n' -> {
                        // Een niet-afgesloten tekst of teken: niet verder zoeken in de rest van het bestand.
                        kaders.removeLast()
                        vooruit(1)
                    }

                    bron.startsWith(scheiding, i) -> {
                        kaders.removeLast()
                        vooruit(scheiding.length)
                    }

                    bron.startsWith("\${", i) -> {
                        kaders.addLast(Kader(null))
                        vooruit(2)
                    }

                    else -> {
                        vooruit(1)
                    }
                }
                continue
            }
            when {
                bron.startsWith("//", i) -> {
                    while (i < bron.length && bron[i] != '\n') i++
                }

                bron.startsWith("/*", i) -> {
                    var diepte = 0
                    do {
                        when {
                            bron.startsWith("/*", i) -> {
                                diepte++
                                vooruit(2)
                            }

                            bron.startsWith("*/", i) -> {
                                diepte--
                                vooruit(2)
                            }

                            else -> {
                                vooruit(1)
                            }
                        }
                    } while (diepte > 0 && i < bron.length)
                }

                bron.startsWith(RAW, i) -> {
                    kaders.addLast(Kader(RAW))
                    vooruit(3)
                }

                bron[i] == '"' || bron[i] == '\'' -> {
                    kaders.addLast(Kader(bron[i].toString()))
                    vooruit(1)
                }

                bron[i] == '{' -> {
                    kader.accolades++
                    vooruit(1)
                }

                bron[i] == '}' -> {
                    // Een `}` zonder open accolade sluit een `${...}`; daarna zijn we weer in de tekst eronder.
                    if (kader.accolades == 0 && kaders.size > 1) kaders.removeLast() else kader.accolades--
                    vooruit(1)
                }

                bron.startsWith("!!", i) -> {
                    treffers += Treffer(bestand, regel)
                    vooruit(2)
                }

                else -> {
                    vooruit(1)
                }
            }
        }
        return treffers
    }

    private const val RAW = "\"\"\""

    /** Alle `!!` in de productiebronnen (`src/main`) van de gegeven module-mappen. */
    fun scanModules(mappen: List<Path>): List<Treffer> =
        mappen.flatMap { map ->
            val bronnen = map.resolve("src/main")
            if (!Files.isDirectory(bronnen)) {
                emptyList()
            } else {
                Files.walk(bronnen).use { stroom ->
                    stroom
                        .filter { it.toString().endsWith(".kt") }
                        .toList()
                        .flatMap { scan(map.relativize(it).toString().replace('\\', '/'), Files.readString(it)) }
                }
            }
        }
}