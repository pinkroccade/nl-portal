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
package nl.nlportal.core.frontend

import java.nio.file.Files
import nl.nlportal.core.autoconfiguration.CoreAutoConfiguration
import nl.nlportal.core.featureflag.FeatureFlagAutoConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.core.env.SystemEnvironmentPropertySource
import org.springframework.mock.env.MockEnvironment

/** Seam: de vervallen vrije objectflags (#713); een nog gezette oude sleutel weigert het opstarten in plaats van stil genegeerd te worden. */
class FrontendCustomVervallenTest {
    private val vervallen = CoreAutoConfiguration().frontendCustomVervallenProperties()

    @Test
    fun `de oude property properties-custom weigert met een duidelijke melding maar zonder waarde`() {
        val environment = MockEnvironment().withProperty("nl-portal.frontend.properties.custom", "geheimewaarde")

        val fout = assertThrows<IllegalStateException> { vervallen.controleer(environment) }

        assertThat(fout.message).contains("'nl-portal.frontend.properties.custom'", "vervallen", "Verwijder")
        assertThat(fout.message).doesNotContain("geheimewaarde")
    }

    @Test
    fun `de oude omgevingsvariabele weigert ook`() {
        val environment = MockEnvironment()
        environment.propertySources.addFirst(SystemEnvironmentPropertySource("systemEnvironment", mapOf("NLPORTAL_FRONTEND_PROPERTIES_CUSTOM" to "x")))

        assertThrows<IllegalStateException> { vervallen.controleer(environment) }
    }

    @Test
    fun `de overige frontend-properties blijven toegestaan`() {
        vervallen.controleer(MockEnvironment().withProperty("nl-portal.frontend.properties.theme-class", "test"))
    }

    @Test
    fun `een flagbestand met ops-frontend-custom-toggles weigert met een duidelijke melding`() {
        val bestand = Files.createTempFile("vlaggen", ".flagd.json")
        Files.writeString(bestand, """{"flags":{"ops.frontend.custom-toggles":{"state":"ENABLED","variants":{"a":{"betaBanner":true}},"defaultVariant":"a"}}}""")

        val fout = assertThrows<IllegalStateException> { FeatureFlagAutoConfiguration.controleerVervallenFlags(bestand.toString()) }

        assertThat(fout.message).contains("ops.frontend.custom-toggles", "vervallen", "Verwijder")
    }

    @Test
    fun `dezelfde tekst in een beschrijving telt niet als de vervallen flag`() {
        val bestand = Files.createTempFile("vlaggen", ".flagd.json")
        Files.writeString(bestand, """{"flags":{"andere.flag":{"state":"ENABLED","variants":{"aan":true},"defaultVariant":"aan","metadata":{"vervangt":"ops.frontend.custom-toggles"}}}}""")

        FeatureFlagAutoConfiguration.controleerVervallenFlags(bestand.toString())
    }

    @Test
    fun `een ongeldig JSON-bestand geeft een duidelijke melding`() {
        val bestand = Files.createTempFile("vlaggen", ".flagd.json")
        Files.writeString(bestand, "{ dit is geen json")

        val fout = assertThrows<IllegalStateException> { FeatureFlagAutoConfiguration.controleerVervallenFlags(bestand.toString()) }

        assertThat(fout.message).contains("flagbestand", "geen geldige JSON")
    }

    @Test
    fun `een bestand met ongeldige UTF-8 geeft een duidelijke melding`() {
        val bestand = Files.createTempFile("vlaggen", ".flagd.json")
        Files.write(bestand, byteArrayOf(0x7B, 0xC3.toByte(), 0x28, 0x7D))

        val fout = assertThrows<IllegalStateException> { FeatureFlagAutoConfiguration.controleerVervallenFlags(bestand.toString()) }

        assertThat(fout.message).contains("flagbestand", "geen geldige JSON")
    }

    @Test
    fun `het meegeleverde flagbestand bevat de vervallen flag niet`() {
        FeatureFlagAutoConfiguration.controleerVervallenFlags(FeatureFlagAutoConfiguration.bundledFlagFile())
    }
}