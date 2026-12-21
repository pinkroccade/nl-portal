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

import nl.nlportal.core.tenancy.TenantModules
import nl.nlportal.core.tenancy.TenantSchemaGenerator
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path

/**
 * Bouwt `tenant.schema.json` met de omschrijvingen uit het gecommitte `referentie.json` (ADR 0038, #1361). De generator in core kent
 * alleen een tabel pad naar omschrijving en leest zelf geen bestand: de referentie is build-tooling en hoort niet in de runtime van core.
 * Daarom staat deze stap in de source set `tooling` van :app, naast [ConfiguratieReferentieGenerator]. Het schema leest het gecommitte
 * `referentie.json`; dat het actueel is bewaakt `mise run backend:referentie-check`.
 */
object TenantSchemaBouwer {
    private val referentieBestand: Path = Path.of("../schema/referentie.json")
    private val mapper = JsonMapper.builder().build()

    /** Het pad naar `referentie.json` is relatief aan de werkmap `backend/app`, zoals bij de tests; de Gradle-taak geeft het absoluut mee. */
    fun generate(
        referentie: Path = referentieBestand,
        modules: TenantModules = TenantModules.ontdek(),
    ): String {
        val json = Files.readString(referentie)
        return TenantSchemaGenerator.generate(modules, omschrijvingen(json), standaarden(json))
    }

    /** Per pad de omschrijving uit [referentieJson]; een veld zonder omschrijving krijgt geen vermelding. */
    fun omschrijvingen(referentieJson: String): Map<String, String> =
        mapper
            .readTree(referentieJson)["velden"]
            .mapNotNull { veld -> veld["omschrijving"]?.takeIf { it.isString && it.asString().isNotBlank() }?.let { veld["pad"].asString() to it.asString() } }
            .toMap()

    /** Per pad de standaardwaarde uit [referentieJson] als JSON-waarde (tekst, getal, boolean, lijst of map); een veld zonder `standaard` of met `null` (niet ingesteld) krijgt geen vermelding. */
    fun standaarden(referentieJson: String): Map<String, Any> =
        mapper
            .readTree(referentieJson)["velden"]
            .filter { it.has("standaard") && !it["standaard"].isNull }
            .associate { it["pad"].asString() to checkNotNull(mapper.treeToValue(it["standaard"], Any::class.java)) }

    /** Schrijft het schema naar het eerste argument, met het `referentie.json` uit het tweede. */
    @JvmStatic
    fun main(args: Array<String>) {
        val doel = Path.of(args.getOrNull(0) ?: error("Geef het doelbestand op"))
        val referentie = Path.of(args.getOrNull(1) ?: error("Geef het referentiebestand op"))
        doel.parent?.let { Files.createDirectories(it) }
        Files.writeString(doel, generate(referentie))
    }
}