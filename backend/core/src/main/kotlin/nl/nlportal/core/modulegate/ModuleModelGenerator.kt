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
package nl.nlportal.core.modulegate

import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.context.annotation.ImportCandidates
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path

/**
 * Genereert het modulemodel (`site/public/modules.json`): per module de permission-flag, de vereiste modules, de koppelingen en de
 * moduleconfiguratie, zoals de `ModuleFlag`-definities ze vastleggen. Alleen structuur; de flagcatalogus (eigenaar, omschrijving) blijft
 * bij het flagd-bestand. De uitvoer is gesorteerd en bevat geen versie, zodat hij alleen verandert als het model verandert.
 */
object ModuleModelGenerator {
    const val SCHEMA_VERSIE = 1
    private const val EIGEN_PAKKET = "nl.nlportal."
    private const val BRON = "ModuleFlag in backend (nl.nlportal.core.modulegate)"

    private val mapper = JsonMapper.builder().build()

    fun generate(modules: List<ModuleFlag>): String {
        val model =
            linkedMapOf<String, Any?>(
                "schemaVersie" to SCHEMA_VERSIE,
                "bron" to BRON,
                "modules" to modules.distinctBy { it.module }.sortedBy { it.module }.map(::module),
            )
        return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(model).replace("\r\n", "\n") + "\n"
    }

    /**
     * Alle `ModuleFlag`-beans van de auto-configuraties op het klassenpad. Een auto-configuratie die een `ModuleFlag` aanbiedt doet dat via een
     * bean-methode zonder parameters; daardoor valt een nieuwe module vanzelf in het model, zonder lijst om bij te houden.
     */
    fun ontdek(classLoader: ClassLoader = Thread.currentThread().contextClassLoader): List<ModuleFlag> = ontdek(ImportCandidates.load(AutoConfiguration::class.java, classLoader).toList(), classLoader)

    /** De ontdekking over de opgegeven auto-configuratieklassen; alleen klassen in `nl.nlportal.` tellen mee. */
    internal fun ontdek(
        autoConfiguraties: List<String>,
        classLoader: ClassLoader,
    ): List<ModuleFlag> =
        autoConfiguraties
            .filter { it.startsWith(EIGEN_PAKKET) } // de auto-configuraties van Spring Boot en bibliotheken laden optionele klassen die ontbreken
            .map { Class.forName(it, false, classLoader) }
            .flatMap { type ->
                val bonen = type.methods.filter { it.returnType == ModuleFlag::class.java && it.parameterCount == 0 }
                val instance = if (bonen.isEmpty()) null else type.getDeclaredConstructor().newInstance()
                bonen.map { it.invoke(instance) as ModuleFlag }
            }.let { bonen -> bonen + bonen.flatMap { it.allRequired } } // een vereiste module zonder eigen bean (documentenapis) hoort er ook in
            .distinctBy { it.module }

    @JvmStatic
    fun main(args: Array<String>) {
        val doel = Path.of(args.firstOrNull() ?: error("Geef het doelbestand op"))
        doel.parent?.let { Files.createDirectories(it) }
        Files.writeString(doel, generate(ontdek()))
    }

    private fun module(module: ModuleFlag): Map<String, Any?> =
        linkedMapOf(
            "module" to module.module,
            "flag" to module.flag.key,
            "requires" to module.requires.map { it.module },
            "allRequired" to module.allRequired.map { it.module }.sorted(),
            "koppelingen" to module.koppelingen.sorted(),
            "moduleConfiguratie" to module.moduleConfiguratie,
        )
}