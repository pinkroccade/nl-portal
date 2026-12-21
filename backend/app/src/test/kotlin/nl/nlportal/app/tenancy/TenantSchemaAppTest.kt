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

import tools.jackson.databind.json.JsonMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/** Seam: het gepubliceerde schema is wat de Kotlin-typen van core en van alle modules op het klassenpad van de app beschrijven. */
class TenantSchemaAppTest {
    @Test
    fun `het gecommitte schema is actueel`() {
        assertThat(Files.readString(Path.of("../schema/tenant.schema.json")).replace("\r\n", "\n"))
            .describedAs("Schema verouderd: draai `mise run backend:tenant-schema` en commit het resultaat")
            .isEqualTo(TenantSchemaBouwer.generate())
    }

    @Test
    fun `de description komt uit referentie json voor een veld van het tenantbestand, een module en een geneste klasse`() {
        val referentie = JsonMapper.builder().build().readTree(Files.readString(Path.of("../schema/referentie.json")))
        val omschrijving = { pad: String -> referentie["velden"].first { it["pad"].asString() == pad }["omschrijving"].asString() }
        val schema = JsonMapper.builder().build().readTree(TenantSchemaBouwer.generate())
        val eigenschappen = schema["properties"]

        assertThat(eigenschappen["authenticatie"]["description"].asString()).isEqualTo(omschrijving("authenticatie"))
        assertThat(eigenschappen["authenticatie"]["properties"]["issuer"]["description"].asString()).isEqualTo(omschrijving("authenticatie.issuer"))
        assertThat(eigenschappen["modules"]["properties"]["brp"]["properties"]["velden"]["description"].asString())
            .isEqualTo(omschrijving("modules.brp.velden"))
    }

    @Test
    fun `elke standaard van de referentie staat als default op hetzelfde pad in het schema, en een veld zonder standaard of met null (niet ingesteld) heeft geen default`() {
        val mapper = JsonMapper.builder().build()
        val schema = mapper.readTree(TenantSchemaBouwer.generate())
        val referentie = mapper.readTree(Files.readString(Path.of("../schema/referentie.json")))["velden"]
        val standaarden = TenantSchemaBouwer.standaarden(Files.readString(Path.of("../schema/referentie.json")))

        assertThat(standaarden).hasSizeGreaterThan(10).containsEntry("sessie.inactiviteit", "PT15M")
        referentie.forEach { veld ->
            val pad = veld["pad"].asString()
            val knoop =
                pad.split('.').fold(schema) { huidig, segment ->
                    if (segment == "*") huidig["items"] ?: huidig["additionalProperties"] else huidig["properties"][segment]
                }
            if (veld.has("standaard") && !veld["standaard"].isNull) {
                assertThat(knoop["default"]).describedAs(pad).isEqualTo(veld["standaard"])
            } else {
                assertThat(knoop.has("default")).describedAs(pad).isFalse
            }
        }
    }

    @Test
    fun `elke omschrijving van de referentie staat als description op hetzelfde pad in het schema`() {
        val mapper = JsonMapper.builder().build()
        val schema = mapper.readTree(TenantSchemaBouwer.generate())
        val omschrijvingen = TenantSchemaBouwer.omschrijvingen(Files.readString(Path.of("../schema/referentie.json")))

        assertThat(omschrijvingen).hasSizeGreaterThan(100)
        omschrijvingen.forEach { (pad, omschrijving) ->
            val knoop =
                pad.split('.').fold(schema) { huidig, segment ->
                    // Een element van een lijst of map staat in de referentie onder een sterretje.
                    if (segment == "*") huidig["items"] ?: huidig["additionalProperties"] else huidig["properties"][segment]
                }
            // Een duurveld krijgt achter de omschrijving nog de vaste uitleg van het type.
            assertThat(knoop["description"].asString()).describedAs(pad).startsWith(omschrijving)
        }
    }
}