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
package nl.nlportal.core.tenancy

import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * De validator als commandoregelprogramma (releaseartefact `nl-portal-tenant-validator.jar`), voor CI van een publieke
 * of private config-repository. Dezelfde regels als bij het opstarten van de runtime: [TenantFileLoader].
 *
 * Gebruik: `java -jar nl-portal-tenant-validator.jar <map> [--sleutelmap=<map>]` of `... --schema` voor het JSON-schema (in de jar het gecommitte schema met omschrijvingen; met modules op het klassenpad een vers gegenereerd schema zonder omschrijvingen).
 * Met `--sleutelmap` (de waarde van `nl-portal.sleutelmap`) controleert hij ook dat het sleutelbestand van elke tenant bestaat, in de map van die
 * tenant ligt en een bruikbare clientsleutel is; zonder de optie (CI van een config-repository zonder geheimen) controleert hij alleen het pad.
 * Exitcode 0 = geldig, 1 = ongeldig, 2 = verkeerd gebruik.
 */
object TenantValidatorCli {
    fun run(
        args: List<String>,
        out: PrintStream,
        err: PrintStream,
        gebundeld: () -> String? = ::gebundeldSchema,
        modules: TenantModules = TenantModules.ontdek(),
    ): Int {
        if (args == listOf("--schema")) {
            // Zonder modules op het klassenpad (de losse jar) is het meegebakken schema, met omschrijvingen, het juiste; met modules kent het ze niet.
            out.print((if (modules.configuraties.isEmpty()) gebundeld() else null) ?: TenantSchemaGenerator.generate(modules))
            return 0
        }
        val sleutelmap = args.firstOrNull { it.startsWith(SLEUTELMAP) }?.removePrefix(SLEUTELMAP)
        val assetmap = args.firstOrNull { it.startsWith(ASSETMAP) }?.removePrefix(ASSETMAP)
        val opties = args.filter { it.startsWith("--") && !it.startsWith(SLEUTELMAP) && !it.startsWith(ASSETMAP) }
        val paden = args.filterNot { it.startsWith("--") }
        if (paden.size != 1 || opties.isNotEmpty() || args.count { it.startsWith(SLEUTELMAP) } > 1 || args.count { it.startsWith(ASSETMAP) } > 1 ||
            sleutelmap?.isBlank() == true || assetmap?.isBlank() == true
        ) {
            err.println("Gebruik: nl-portal-tenant-validator <map met tenantbestanden> [--sleutelmap=<map>] [--assetmap=<map>] | --schema (modules: zet hun jars op het klassenpad met java -cp)")
            return 2
        }
        val result = TenantFileLoader(sleutelmap = sleutelmap?.let { Path.of(it) }, assetmap = assetmap?.let { Path.of(it) }).load(Path.of(paden.single()))
        if (result.violations.isEmpty()) {
            out.println("OK: ${result.tenants.size} tenant(s): ${result.tenants.joinToString { it.oin.value }}")
            return 0
        }
        result.violations.forEach { err.println("FOUT: $it") }
        return 1
    }

    /** De naam van het schema dat de build in de validator-jar zet: het gecommitte `backend/schema/tenant.schema.json`, een kant-en-klaar bestand (ADR 0038 besluit 6: core leest `referentie.json` niet). */
    internal const val SCHEMA_RESOURCE = "tenant.schema.json"

    /** Het meegebakken schema in [classLoader], of `null` als de jar het niet bevat (tests, ontwikkelklassenpad). */
    internal fun gebundeldSchema(classLoader: ClassLoader? = TenantValidatorCli::class.java.classLoader): String? = classLoader?.getResourceAsStream(SCHEMA_RESOURCE)?.use { String(it.readAllBytes(), Charsets.UTF_8) }

    private const val SLEUTELMAP = "--sleutelmap="
    private const val ASSETMAP = "--assetmap="

    @JvmStatic
    fun main(args: Array<String>): Unit = exitProcess(run(args.toList(), utf8(System.out), utf8(System.err)))

    /** Het schema en de meldingen bevatten niet-ASCII-tekens (é, ü); de standaardcodering van het platform (Windows) zou ze stukmaken. */
    internal fun utf8(stroom: PrintStream) = PrintStream(stroom, true, Charsets.UTF_8)
}