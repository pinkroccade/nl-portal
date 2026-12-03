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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Een moduletest sluit de login (BFF) niet met de hand uit (#551): de testbestanden van een module (Kotlin, properties en YAML) bevatten geen
 * uitsluiting van `BffAutoConfiguration`, niet via `exclude` of `excludeName` op een annotatie en niet via `spring.autoconfigure.exclude`. De
 * `TestApplication` van een module gebruikt `@ModuleTestApplicatie` uit `:zgw:common-ground-authentication-test`, zodat een nieuwe module of
 * migratie geen eigen uitsluiting hoeft toe te voegen. De regel toetst op die uitsluitingen en schrijft niet voor dat elke `TestApplication`
 * de annotatie gebruikt. De uitzonderingen zijn `:app` en `:app-dev` (die draaien de echte login) en de tests van de BFF zelf.
 */
class TestApplicatieRegelTest {
    @Test
    fun `een moduletest sluit de BFF niet met de hand uit`() {
        val modules =
            System
                .getProperty("architecture.modules")
                .split("|")
                .filter { it.isNotBlank() }
                .map { Path.of(it.substringAfter("=")) }

        val overtreders =
            modules
                .filter { it.fileName.toString() !in setOf("app", "app-dev", "common-ground-authentication") }
                .map { it.resolve("src/test") }
                .filter { Files.isDirectory(it) }
                .flatMap { testmap -> uitsluitingen(testmap) }

        assertThat(overtreders)
            .describedAs("Gebruik @ModuleTestApplicatie in plaats van BffAutoConfiguration met de hand uit te sluiten")
            .isEmpty()
    }

    @Test
    fun `de regel vangt een handmatige uitsluiting`() {
        assertThat(handmatigeBffUitsluiting("@SpringBootApplication(exclude = [BffAutoConfiguration::class])")).isTrue()
        assertThat(handmatigeBffUitsluiting("exclude = [\n  nl.nlportal.X::class,\n  BffAutoConfiguration::class,\n]")).isTrue()
        assertThat(handmatigeBffUitsluiting("@ModuleTestApplicatie\nclass TestApplication")).isFalse()
    }

    @Test
    fun `de regel vangt ook excludeName en spring-autoconfigure-exclude`() {
        assertThat(handmatigeBffUitsluiting("@SpringBootApplication(excludeName = [\"nl.nlportal.commonground.authentication.bff.BffAutoConfiguration\"])")).isTrue()
        assertThat(handmatigeBffUitsluiting("properties = [\"spring.autoconfigure.exclude=nl.nlportal.commonground.authentication.bff.BffAutoConfiguration\"]")).isTrue()
        assertThat(handmatigeBffUitsluiting("spring.autoconfigure.exclude=a.B,nl.nlportal.commonground.authentication.bff.BffAutoConfiguration")).isTrue()
        assertThat(handmatigeBffUitsluiting("spring:\n  autoconfigure.exclude: nl.nlportal.commonground.authentication.bff.BffAutoConfiguration")).isTrue()
        assertThat(handmatigeBffUitsluiting("spring.autoconfigure.exclude=a.B")).isFalse()
    }

    private fun uitsluitingen(testmap: Path): List<String> =
        Files.walk(testmap).use { paden ->
            paden
                .filter { it.toString().let { naam -> BESTANDSTYPEN.any(naam::endsWith) } }
                .filter { handmatigeBffUitsluiting(Files.readString(it)) }
                .map { testmap.relativize(it).toString().replace("\\", "/") }
                .toList()
        }

    private fun handmatigeBffUitsluiting(tekst: String): Boolean = ANNOTATIE.containsMatchIn(tekst) || PROPERTY.containsMatchIn(tekst)

    private companion object {
        val BESTANDSTYPEN = listOf(".kt", ".properties", ".yml", ".yaml")

        /** `exclude = [..BffAutoConfiguration..]` en `excludeName = [".. .BffAutoConfiguration"]` op een annotatie. */
        val ANNOTATIE = Regex("""exclude(Name)?\s*=\s*\[[^\]]*BffAutoConfiguration""")

        /** `spring.autoconfigure.exclude` als property (in een test, in een properties-bestand of in YAML). */
        val PROPERTY = Regex("""autoconfigure\.exclude\s*[=:][^\n]*BffAutoConfiguration""")
    }
}