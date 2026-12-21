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
package nl.nlportal.configuratiereferentie

import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.KSNode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Seam: de faalregel van de processor. Een constructorveld zonder KDoc is een fout (de build faalt) of, als de regel uit staat, een waarschuwing. */
class KdocControleTest {
    private val logger = OpnemendeLogger()

    @Test
    fun `een veld zonder KDoc is een fout met klasse en veld`() {
        KdocControle.meld(mapOf("nl.nlportal.demo.DemoConfiguratie" to listOf("url", "timeout")), verplicht = true, logger)

        assertThat(logger.fouten).containsExactly("Configuratieklasse nl.nlportal.demo.DemoConfiguratie: geen KDoc bij url, timeout")
        assertThat(logger.waarschuwingen).isEmpty()
    }

    @Test
    fun `een volledig gedocumenteerde klasse geeft geen melding`() {
        KdocControle.meld(emptyMap(), verplicht = true, logger)

        assertThat(logger.fouten).isEmpty()
        assertThat(logger.waarschuwingen).isEmpty()
    }

    @Test
    fun `zonder verplichting is het een waarschuwing`() {
        KdocControle.meld(mapOf("nl.nlportal.demo.DemoConfiguratie" to listOf("url")), verplicht = false, logger)

        assertThat(logger.fouten).isEmpty()
        assertThat(logger.waarschuwingen).hasSize(1)
    }

    @Test
    fun `alleen de optie true zet de regel aan`() {
        assertThat(KdocControle.verplicht(mapOf("referentie.kdocVerplicht" to "true"))).isTrue()
        assertThat(KdocControle.verplicht(mapOf("referentie.kdocVerplicht" to "false"))).isFalse()
        assertThat(KdocControle.verplicht(emptyMap())).isFalse()
    }

    private class OpnemendeLogger : KSPLogger {
        val fouten = mutableListOf<String>()
        val waarschuwingen = mutableListOf<String>()

        override fun error(
            message: String,
            symbol: KSNode?,
        ) {
            fouten += message
        }

        override fun warn(
            message: String,
            symbol: KSNode?,
        ) {
            waarschuwingen += message
        }

        override fun info(
            message: String,
            symbol: KSNode?,
        ) = Unit

        override fun logging(
            message: String,
            symbol: KSNode?,
        ) = Unit

        override fun exception(e: Throwable) = Unit
    }
}