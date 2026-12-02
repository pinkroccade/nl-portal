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
 * Een moduletest sluit de login (BFF) niet met de hand uit (#551): elke `TestApplication` gebruikt `@ModuleTestApplicatie` uit
 * `:zgw:common-ground-authentication-test`, zodat een nieuwe module of migratie geen eigen uitsluiting hoeft toe te voegen. De
 * uitzonderingen zijn `:app` en `:app-dev` (die draaien de echte login) en de tests van de BFF zelf.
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

    private fun uitsluitingen(testmap: Path): List<String> =
        Files.walk(testmap).use { paden ->
            paden
                .filter { it.toString().endsWith(".kt") }
                .filter { handmatigeBffUitsluiting(Files.readString(it)) }
                .map { testmap.relativize(it).toString().replace("\\", "/") }
                .toList()
        }

    private fun handmatigeBffUitsluiting(tekst: String): Boolean = Regex("""exclude\s*=\s*\[[^\]]*BffAutoConfiguration""").containsMatchIn(tekst)
}