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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText

/**
 * Seam: het corpus in `src/test/resources/tenantbestand-pariteit` is de gedeelde afspraak tussen deze lezer en `scripts/lib/tenantbestand.mjs`
 * (zie tenantbestand-pariteit.test.mjs). Beide geven voor `geldig/` en `echt/` dezelfde waarden, weigeren `geweigerd/` om dezelfde reden (de code en, waar SnakeYAML er een geeft, de regel in `<naam>.json`), en voegen `samenvoegen/` hetzelfde samen; `scriptsweigeren/`
 * is wat YAML 1.1 hier nog toestaat en de scriptlezer weigert. Wijzigt het subset, pas dan het corpus en de documentatie aan.
 */
class TenantFileParityTest {
    private val corpus = Path.of("src/test/resources/tenantbestand-pariteit")
    private val repoRoot = Path.of("../..")
    private val json = JsonMapper.builder().build()

    private fun yamlBestanden(map: String) = corpus.resolve(map).listDirectoryEntries("*.yaml").sorted()

    private fun waarden(inhoud: RuweInhoud) = (inhoud as RuweInhoud.Waarden).waarden

    private fun verwacht(pad: Path): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return json.readValue(pad.readText(), Map::class.java) as Map<String, Any?>
    }

    @Test
    fun `het corpus is niet leeg`() {
        assertThat(yamlBestanden("geldig")).hasSizeGreaterThan(5)
        assertThat(yamlBestanden("geweigerd")).hasSizeGreaterThan(5)
        assertThat(yamlBestanden("scriptsweigeren")).hasSizeGreaterThan(5)
    }

    @TestFactory
    fun `geldig geeft dezelfde waarden als het verwachte resultaat`() =
        yamlBestanden("geldig").map { yaml ->
            DynamicTest.dynamicTest(yaml.nameWithoutExtension) {
                assertThat(waarden(leesRuweInhoud(yaml.readText()))).isEqualTo(verwacht(yaml.resolveSibling("${yaml.nameWithoutExtension}.json")))
            }
        }

    @TestFactory
    fun `geweigerd wordt geweigerd`() =
        yamlBestanden("geweigerd").map { yaml ->
            DynamicTest.dynamicTest(yaml.nameWithoutExtension) {
                val geweigerd = leesRuweInhoud(yaml.readText())
                assertThat(geweigerd).isInstanceOf(RuweInhoud.Geweigerd::class.java)
                val reden = verwacht(yaml.resolveSibling("${yaml.nameWithoutExtension}.json"))
                assertThat((geweigerd as RuweInhoud.Geweigerd).code.name).isEqualTo(reden["code"])
                (reden["regel"] as Int?)?.let { assertThat(geweigerd.bericht).contains("(regel $it)") }
            }
        }

    @TestFactory
    fun `samenvoegen geeft dezelfde uitkomst als het verwachte resultaat`() =
        corpus.resolve("samenvoegen").listDirectoryEntries().sorted().map { map ->
            DynamicTest.dynamicTest(map.fileName.toString()) {
                val basis = waarden(leesRuweInhoud(map.resolve("base.yaml").readText()))
                val tenant = waarden(leesRuweInhoud(map.resolve("tenant.yaml").readText()))
                assertThat(voegSamen(basis, tenant)).isEqualTo(verwacht(map.resolve("verwacht.json")))
            }
        }

    @TestFactory
    fun `scriptsweigeren wordt door deze lezer nog toegestaan`() =
        yamlBestanden("scriptsweigeren").map { yaml ->
            DynamicTest.dynamicTest(yaml.nameWithoutExtension) {
                assertThat(leesRuweInhoud(yaml.readText())).isInstanceOf(RuweInhoud.Waarden::class.java)
            }
        }

    @TestFactory
    fun `de echte demo- en testtenantbestanden geven dezelfde waarden als de golden bestanden`() =
        verwacht(corpus.resolve("echt/bestanden.json")).map { (naam, pad) ->
            DynamicTest.dynamicTest(naam) {
                assertThat(waarden(leesRuweInhoud(repoRoot.resolve(pad as String).readText()))).isEqualTo(verwacht(corpus.resolve("echt/$naam.json")))
            }
        }

    @Test
    fun `elk golden bestand hoort bij een echt tenantbestand en andersom`() {
        val goldens =
            corpus
                .resolve("echt")
                .listDirectoryEntries("*.json")
                .map { it.nameWithoutExtension }
                .filter { it != "bestanden" }
        assertThat(goldens).containsExactlyInAnyOrderElementsOf(verwacht(corpus.resolve("echt/bestanden.json")).keys)
    }

    @Test
    fun `alle tenantbestanden van de repo staan in het corpus`() {
        val opgenomen = verwacht(corpus.resolve("echt/bestanden.json")).values.map { repoRoot.resolve(it as String).normalize() }.toSet()
        val aanwezig =
            listOf("docker-compose/imports/tenants", "backend/app/src/test/resources/tenants", "backend/core/src/test/resources/tenancy/bosrand", "backend/core/src/test/resources/tenancy/twee")
                .flatMap { repoRoot.resolve(it).listDirectoryEntries().filter { f -> f.extension in setOf("yaml", "yml") && Files.isRegularFile(f) } }
                .map { it.normalize() }
        assertThat(aanwezig).containsExactlyInAnyOrderElementsOf(opgenomen)
    }
}