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

import nl.nlportal.configuratiereferentie.ModuleBron
import nl.nlportal.configuratiereferentie.Samensteller
import nl.nlportal.core.tenancy.TenantBestand
import nl.nlportal.core.tenancy.TenantModules
import nl.nlportal.core.tenancy.TenantbestandWaarde
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * Bouwt `referentie.json` (ADR 0038): de KDoc van de configuratieklassen van core en van alle modules op het klassenpad, per
 * pad vanaf de tenantwortel. De KSP-processor schrijft per module een bestand ([ModuleBron.RESOURCE], in de build-map van de module en niet in de jar); hier worden ze samengevoegd.
 * Dit is build-tooling in de source set `tooling` van :app en gaat niet mee in de applicatie.
 *
 * Twee dingen komen uit de runtime omdat KSP ze niet doorrekent: de modulenaam in het pad (`modules.<naam>`, een `const val` in
 * de registratieklasse, via [TenantModuleConfiguratie.naam]) en de spelling van een enumwaarde ([TenantbestandWaarde.waarde]).
 */
object ConfiguratieReferentieGenerator {
    const val BRONNEN = "referentie.bronnen"
    private val WORTEL = checkNotNull(TenantBestand::class.qualifiedName)

    /** De processoruitvoer van alle modules: de bestanden uit de systeemeigenschap [BRONNEN] (paden, gescheiden door [File.pathSeparator]). */
    fun bronnenUitSysteemeigenschap(): List<ModuleBron> =
        System
            .getProperty(BRONNEN)
            .orEmpty()
            .split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .map { ModuleBron.vanJson(Files.readString(Path.of(it))) }
            .ifEmpty { error("Geen processoruitvoer: zet de systeemeigenschap $BRONNEN (de Gradle-taak doet dat)") }

    /** De referentie van [modules] (standaard alles op het klassenpad), met de processoruitvoer uit [BRONNEN]. */
    fun generate(
        modules: TenantModules = TenantModules.ontdek(),
        classLoader: ClassLoader = TenantModules::class.java.classLoader,
    ): String = generate(bronnenUitSysteemeigenschap(), modules, classLoader)

    fun generate(
        bronnen: List<ModuleBron>,
        modules: TenantModules,
        classLoader: ClassLoader = TenantModules::class.java.classLoader,
    ): String =
        Samensteller
            .samenvoegen(
                bronnen,
                WORTEL,
                modules.configuraties.associate { it.naam to checkNotNull(it.klasse.qualifiedName) { "Module ${it.naam}: een configuratieklasse zonder naam" } },
                spellingen = { enumKlasse -> spelling(enumKlasse, classLoader) },
                standaarden = { klasse, veld -> StandaardwaardeLezer.lees(klasse, classLoader)[veld] },
            ).naarJson()

    /** Per waardenaam de spelling in het tenantbestand, als de enum een [TenantbestandWaarde] is; anders leeg. */
    private fun spelling(
        klasse: String,
        classLoader: ClassLoader,
    ): Map<String, String> {
        val waarden = laad(klasse, classLoader)?.enumConstants.orEmpty()
        return waarden.filterIsInstance<TenantbestandWaarde>().associate { (it as Enum<*>).name to it.waarde }
    }

    /** Een geneste klasse heet in Kotlin `a.B.C` en in de JVM `a.B$C`. */
    internal fun laad(
        klasse: String,
        classLoader: ClassLoader,
    ): Class<*>? {
        var naam = klasse
        while (true) {
            try {
                return Class.forName(naam, false, classLoader)
            } catch (_: ClassNotFoundException) {
                val punt = naam.lastIndexOf('.')
                if (punt < 0) return null
                naam = naam.substring(0, punt) + "$" + naam.substring(punt + 1)
            }
        }
    }

    /** Of [bestand] precies de huidige referentie bevat (regeleinden genormaliseerd). */
    fun isActueel(
        bestand: Path,
        actueel: String = generate(),
    ): Boolean = Files.exists(bestand) && Files.readString(bestand).replace("\r\n", "\n") == actueel

    /**
     * Schrijft de referentie naar het eerste argument; met `--check` als tweede argument schrijft hij niets en eindigt hij met
     * een fout als het bestand verouderd is. Aangeroepen door de build (`mise run backend:referentie`, `backend:referentie-check`, in
     * :app waar alle modules op het klassenpad staan).
     */
    @JvmStatic
    fun main(args: Array<String>) {
        val doel = Path.of(args.firstOrNull() ?: error("Geef het doelbestand op"))
        val actueel = generate()
        if (args.getOrNull(1) == "--check") {
            check(isActueel(doel, actueel)) { "$doel is verouderd: draai `mise run backend:referentie` en commit het resultaat" }
            return
        }
        doel.parent?.let { Files.createDirectories(it) }
        Files.writeString(doel, actueel)
    }
}