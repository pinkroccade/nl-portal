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
package nl.nlportal.core.koppeling

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory

class ApiVersieControleTest {
    private val logger = LoggerFactory.getLogger(ApiVersieControle::class.java) as Logger
    private val appender = ListAppender<ILoggingEvent>()
    private val controle = ApiVersieControle("ZRC", setOf("1.5"))

    @BeforeEach
    fun start() {
        appender.start()
        logger.addAppender(appender)
        logger.level = Level.TRACE
    }

    @AfterEach
    fun stop() {
        logger.detachAppender(appender)
    }

    private fun meldingen() = appender.list.map { it.formattedMessage }

    @Test
    fun `een ondersteunde versie, ook met een andere patchversie, wordt niet gelogd`() {
        controle.controleer("zaken-ok", "1.5.1")
        controle.controleer("zaken-ok", "1.5")

        assertThat(meldingen()).isEmpty()
    }

    @Test
    fun `een ontbrekende header wordt niet gelogd`() {
        controle.controleer("zaken-leeg", null)

        assertThat(meldingen()).isEmpty()
    }

    @Test
    fun `een afwijkende versie wordt eenmaal per koppeling en versie gelogd, met koppeling, component en versies`() {
        controle.controleer("zaken-afwijkend", "1.7.0")
        controle.controleer("zaken-afwijkend", "1.7.0")
        controle.controleer("zaken-afwijkend", "1.8.0")

        assertThat(appender.list.map { it.level }).containsOnly(Level.WARN)
        assertThat(meldingen()).hasSize(2)
        assertThat(meldingen().first()).contains("zaken-afwijkend", "ZRC", "1.7.0", "1.5")
    }

    @Test
    fun `een onleesbare header komt nooit letterlijk in de log`() {
        controle.controleer("zaken-onleesbaar", "<script>geheim\nINJECTIE")

        assertThat(meldingen()).hasSize(1)
        assertThat(meldingen().single()).contains("onleesbaar").doesNotContain("geheim", "INJECTIE", "script")
    }
}