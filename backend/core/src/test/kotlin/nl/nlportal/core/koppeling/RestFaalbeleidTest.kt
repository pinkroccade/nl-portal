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

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import nl.nlportal.core.tenancy.CorrelatieMdc
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

class RestFaalbeleidTest {
    private val faalbeleid =
        object : RestFaalbeleid() {
            override val foutContext = "een testverzoek"
        }

    private val appender = ListAppender<ILoggingEvent>()
    private val logger = LoggerFactory.getLogger(RestFaalbeleid::class.java) as Logger

    @BeforeEach
    fun vangLog() {
        appender.start()
        logger.addAppender(appender)
    }

    @AfterEach
    fun stopLog() {
        logger.detachAppender(appender)
    }

    private fun koppelingFout() = KoppelingException("zaken", KoppelingFoutsoort.BRON_PROBLEEM, KoppelingProblem(title = "t", status = 503))

    @Test
    fun `een koppelingsfout wordt 502 met de correlatieId van de fout`() {
        val fout = koppelingFout()

        val antwoord = faalbeleid.koppelingFout(fout)

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.BAD_GATEWAY)
        assertThat(antwoord.body).isEqualTo(mapOf("code" to "KOPPELING_FOUT", "correlatieId" to fout.correlatieId))
    }

    @Test
    fun `geen toegang wordt 403 zonder correlatieId`() {
        val antwoord = faalbeleid.geenToegang(GeenToegangException())

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
        assertThat(antwoord.body).isEqualTo(mapOf("code" to "GEEN_TOEGANG"))
    }

    @Test
    fun `een niet geconfigureerde module wordt een interne fout met eigen code`() {
        val antwoord = faalbeleid.moduleNietGeconfigureerd(ModuleNotConfiguredException("taak", "objectTypeUrl"))

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR)
        assertThat(antwoord.body).containsEntry("code", "MODULE_NIET_GECONFIGUREERD").containsKey("correlatieId")
    }

    @Test
    fun `een ontbrekende tenant wordt een interne fout met eigen code`() {
        val antwoord = faalbeleid.tenantOntbreekt(TenantContextMissingException())

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR)
        assertThat(antwoord.body).containsEntry("code", "TENANT_ONTBREEKT").containsKey("correlatieId")
    }

    @Test
    fun `een configuratiefout van een koppeling wordt een interne fout zonder de melding naar de browser`() {
        val antwoord = faalbeleid.koppelingConfiguratieFout(KoppelingConfiguratieException("verboden header X-Geheim"))

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR)
        assertThat(antwoord.body).containsEntry("code", "KOPPELING_FOUT").containsKey("correlatieId")
        assertThat(antwoord.body!!.values).noneMatch { it.contains("X-Geheim") }
    }

    @Test
    fun `een interne fout gaat met melding, context en correlatieId de log in`() {
        val antwoord = faalbeleid.koppelingConfiguratieFout(KoppelingConfiguratieException("verboden header X-Geheim"))
        val correlatieId = antwoord.body!!.getValue("correlatieId")

        val regel = appender.list.single()
        assertThat(regel.formattedMessage)
            .contains("een testverzoek")
            .contains("KOPPELING_FOUT")
            .contains("verboden header X-Geheim")
            .contains(correlatieId)
        assertThat(regel.mdcPropertyMap).containsEntry(CorrelatieMdc.MDC_SLEUTEL, correlatieId)
    }

    @Test
    fun `elke interne fout krijgt een eigen correlatieId`() {
        val eerste = faalbeleid.tenantOntbreekt(TenantContextMissingException()).body!!.getValue("correlatieId")
        val tweede = faalbeleid.tenantOntbreekt(TenantContextMissingException()).body!!.getValue("correlatieId")

        assertThat(eerste).isNotEqualTo(tweede)
    }

    @RestController
    class ProbeController : RestFaalbeleid() {
        override val foutContext = "een probe"

        @GetMapping("/koppeling")
        fun koppeling(): String = throw KoppelingException("zaken", KoppelingFoutsoort.TIMEOUT, KoppelingProblem(title = "t", status = 504))

        @GetMapping("/toegang")
        fun toegang(): String = throw GeenToegangException()
    }

    @Test
    fun `Spring vindt de afhandelaars van de basisklasse in een controller`() {
        val client = WebTestClient.bindToController(ProbeController()).build()

        client
            .get()
            .uri("/koppeling")
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.BAD_GATEWAY)
            .expectBody()
            .jsonPath("$.code")
            .isEqualTo("KOPPELING_FOUT")
        client
            .get()
            .uri("/toegang")
            .exchange()
            .expectStatus()
            .isForbidden
            .expectBody()
            .jsonPath("$.code")
            .isEqualTo("GEEN_TOEGANG")
    }
}