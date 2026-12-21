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

import org.assertj.core.api.Assertions.assertThat
import nl.nlportal.core.tenancy.Authenticatie
import nl.nlportal.core.tenancy.Betrouwbaarheidsniveau
import nl.nlportal.core.tenancy.Sessie
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path

/** Seam: het gepubliceerde referentie.json is wat de KDoc van de configuratieklassen van core en alle modules op het klassenpad van de app beschrijft. */
class ConfiguratieReferentieAppTest {
    @Test
    fun `de gecommitte referentie is actueel`() {
        assertThat(Files.readString(Path.of("../schema/referentie.json")).replace("\r\n", "\n"))
            .describedAs("Referentie verouderd: draai `mise run backend:referentie` en commit het resultaat")
            .isEqualTo(ConfiguratieReferentieGenerator.generate())
    }

    private fun velden(): Map<String, JsonNode> =
        JsonMapper
            .builder()
            .build()
            .readTree(Files.readString(Path.of("../schema/referentie.json")))["velden"]
            .associateBy { it["pad"].asString() }

    @Test
    fun `de standaard in de gecommitte referentie is de standaard in de code, niet een tweede kopie`() {
        val velden = velden()
        val standaard = { pad: String -> velden.getValue(pad)["standaard"] }

        assertThat(standaard("sessie.inactiviteit").asString()).isEqualTo(Sessie.MAX_INACTIVITEIT.toString())
        assertThat(standaard("sessie.absoluut").asString()).isEqualTo(Sessie.MAX_ABSOLUUT.toString())
        assertThat(standaard("authenticatie.clientId").asString()).isEqualTo(Authenticatie.STANDAARD_CLIENT_ID)
        assertThat(standaard("minimumNiveau").asString()).isEqualTo(Betrouwbaarheidsniveau.SUBSTANTIEEL.waarde)
        assertThat(standaard("koppelingen").size()).isZero()
    }

    @Test
    fun `een veld zonder betrouwbare standaard heeft de sleutel niet, ook niet als het wel een standaard heeft`() {
        val velden = velden()

        // Een nest: de velden erin hebben hun eigen standaard.
        assertThat(velden.getValue("sessie").has("standaard")).isFalse
        assertThat(velden.getValue("sessie")["heeftStandaard"].asBoolean()).isTrue
        // Een tenantwaarde (niet erfbaar) komt nooit in het artefact; een veld zonder standaard evenmin.
        assertThat(velden.getValue("authenticatie.interneBasisUrl").has("standaard")).isFalse
        assertThat(velden.getValue("naam").has("standaard")).isFalse
        assertThat(velden.values.filter { it["verplicht"].asBoolean() }.filter { it.has("standaard") }).isEmpty()
        assertThat(velden.values.filter { it["nietErfbaar"].asBoolean() }.filter { it.has("standaard") }).isEmpty()
    }
}