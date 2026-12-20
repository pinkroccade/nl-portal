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

import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * De bouwstenen in arc42 hoofdstuk 5.7 kloppen met de code (#533, principe P-12): elke Gradle-module en elk
 * frontendpakket is een SBB, elk SBB realiseert minstens één ABB en elk ABB verwijst naar een principe uit het register.
 * Het bewijs dat de controle faalt staat in [BouwstenenRegisterTest].
 */
class BouwstenenFitnessTest {
    @Test
    fun `de bouwstenen in arc42 hoofdstuk 5 kloppen met de modules en de pakketten`() {
        val root = Path.of(System.getProperty("bouwstenen.root"))
        val register = BouwstenenRegister.parse(Files.readString(root.resolve("site/architectuur/arc42/05-bouwblokkenzicht.md")))
        val principes = BouwstenenRegister.principeIds(Files.readString(root.resolve("site/architectuur/principes.md")))
        val modules =
            System
                .getProperty("architecture.modules")
                .split("|")
                .filter { it.isNotBlank() }
                .filter { Files.isDirectory(Path.of(it.substringAfter("=")).resolve("src")) } // een samenvattend Gradle-project (zgw, gradle) heeft geen code
                .map { root.relativize(Path.of(it.substringAfter("="))).toString().replace('\\', '/') }
                .toSet()
        val pakketten =
            Files.list(root.resolve("frontend/packages")).use { map ->
                map
                    .filter { Files.isDirectory(it) }
                    .map { "frontend/packages/${it.fileName}" }
                    .toList()
                    .toSet()
            }
        val glossarium = BouwstenenRegister.glossariumTermen(Files.readString(root.resolve("GLOSSARY.md")))
        val bestaand =
            register.sbbs
                .map { it.pad }
                .filter { Files.isDirectory(root.resolve(it)) }
                .toSet()

        val overtredingen = BouwstenenRegister.overtredingen(register, principes, modules + pakketten, bestaand, glossarium)

        check(overtredingen.isEmpty()) { "De bouwstenen in arc42 hoofdstuk 5.7 kloppen niet:\n" + overtredingen.joinToString("\n") { " - $it" } }
    }

    @Test
    fun `elk architectuurpatroon in arc42 hoofdstuk 8 verwijst naar een bestaande ADR`() {
        val root = Path.of(System.getProperty("bouwstenen.root"))
        val patronen = BouwstenenRegister.patronen(Files.readString(root.resolve("site/architectuur/arc42/08-dwarsdoorsnede-concepten.md")))
        val adrs = Files.list(root.resolve("site/development/adr")).use { map -> map.map { it.fileName.toString() }.toList().toSet() }

        val overtredingen = BouwstenenRegister.patroonOvertredingen(patronen, adrs)

        check(overtredingen.isEmpty()) { "De patronencatalogus in arc42 hoofdstuk 8.11 klopt niet:\n" + overtredingen.joinToString("\n") { " - $it" } }
    }
}