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

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import nl.nlportal.core.modulegate.ModuleFlag
import org.junit.jupiter.api.Test
import java.lang.reflect.Modifier
import java.nio.file.Files
import java.nio.file.Path

/**
 * De volledigheidscontrole op de echte code (#1189): elke modulenaam waaronder een koppeling zijn status vastlegt staat in de `bronnen` van een
 * `ModuleFlag`, en elke bron van een `ModuleFlag` wordt vastgelegd. Het bewijs dat de controle faalt staat in [KoppelingBronnenProofTest].
 */
class KoppelingBronnenTest {
    @Test
    fun `every module name that records a status is in the sources of a module flag and the other way round`() {
        val modules =
            System
                .getProperty("architecture.modules")
                .split("|")
                .filter { it.isNotBlank() }
                .map { Path.of(it.substringAfter("=")) }
        val bronnen =
            modules
                .map { it.resolve("src/main") }
                .filter { Files.isDirectory(it) }
                .flatMap { map -> Files.walk(map).use { paden -> paden.filter { it.toString().endsWith(".kt") }.toList() } }
                .associate { it.toString() to Files.readString(it) }

        val violations = KoppelingBronnen.overtredingen(KoppelingBronnen.aanroepen(bronnen), moduleFlags(), KoppelingBronnen.ZONDER_MODULEFLAG)

        check(violations.isEmpty()) { "De modulebronnen kloppen niet:\n" + violations.joinToString("\n") { " - $it" } }
    }

    @Test
    fun `the scan sees the module flags and the status calls of the real code`() {
        val flags = moduleFlags()
        check(flags.size >= 10) { "Te weinig ModuleFlag-constanten gevonden (${flags.size}): de scan ziet de echte code niet" }
    }

    /** Alle `ModuleFlag`-constanten (top-level `val X_MODULE`) in de productiecode; de waarde komt uit de klasse zelf, dus niet uit de tekst. */
    private fun moduleFlags(): List<ModuleFlag> =
        ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("nl.nlportal")
            .flatMap { it.fields }
            .filter { it.rawType.name == ModuleFlag::class.java.name && Modifier.isStatic(it.reflect().modifiers) }
            .map { field -> field.reflect().also { it.isAccessible = true }.get(null) as ModuleFlag }
            .distinctBy { it.module }
}