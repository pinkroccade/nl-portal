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
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.test.web.reactive.server.WebTestClient
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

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

    private fun ProblemDetail.ext(naam: String) = properties?.get(naam) as String?

    @Test
    fun `een koppelingsfout wordt 502 met de correlatieId van de fout`() {
        val fout = koppelingFout()

        val antwoord = faalbeleid.koppelingFout(fout)

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.BAD_GATEWAY)
        assertThat(antwoord.headers.contentType).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON)
        assertThat(antwoord.body!!.status).isEqualTo(502)
        assertThat(antwoord.body!!.ext("code")).isEqualTo("KOPPELING_FOUT")
        assertThat(antwoord.body!!.ext("correlatieId")).isEqualTo(fout.correlatieId)
    }

    @Test
    fun `een 401 of 403 van de bron wordt 502 KOPPELING_FOUT en nooit een 401, zonder de reden van de bron`() {
        listOf(401, 403).forEach { code ->
            val fout =
                KoppelingException("zaken", KoppelingFoutsoort.TOEGANG_GEWEIGERD, KoppelingProblem(title = "geheime reden", status = code, detail = "client x"))

            val antwoord = faalbeleid.koppelingFout(fout)

            assertThat(antwoord.statusCode).isEqualTo(HttpStatus.BAD_GATEWAY)
            assertThat(antwoord.body!!.ext("code")).isEqualTo("KOPPELING_FOUT")
            assertThat(antwoord.body!!.ext("correlatieId")).isEqualTo(fout.correlatieId)
            assertThat(antwoord.body.toString()).doesNotContain("geheime reden", "client x")
        }
    }

    @Test
    fun `geen toegang wordt 403 met een eigen correlatieId`() {
        val antwoord = faalbeleid.geenToegang(GeenToegangException())

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
        assertThat(antwoord.body!!.ext("code")).isEqualTo("GEEN_TOEGANG")
        assertThat(antwoord.body!!.ext("correlatieId")).isNotBlank()
    }

    @Test
    fun `een ResponseStatusException behoudt de status en wordt GEEN_TOEGANG bij 404`() {
        val antwoord = faalbeleid.statusFout(ResponseStatusException(HttpStatus.NOT_FOUND, "geheime reden"))

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.NOT_FOUND)
        assertThat(antwoord.body!!.status).isEqualTo(404)
        assertThat(antwoord.body!!.ext("code")).isEqualTo("GEEN_TOEGANG")
        assertThat(antwoord.body.toString()).doesNotContain("geheime reden")
    }

    @Test
    fun `een NietGevondenException is voor de inwoner hetzelfde als een 404 van een bron, namelijk 404 GEEN_TOEGANG zonder reden`() {
        val domein = faalbeleid.nietGevonden(NietGevondenException())
        val bron = faalbeleid.statusFout(ResponseStatusException(HttpStatus.NOT_FOUND, "geheime reden"))

        assertThat(domein.statusCode).isEqualTo(HttpStatus.NOT_FOUND)
        assertThat(domein.statusCode).isEqualTo(bron.statusCode)
        assertThat(domein.body!!.status).isEqualTo(404)
        assertThat(domein.body!!.ext("code")).isEqualTo(bron.body!!.ext("code")).isEqualTo("GEEN_TOEGANG")
        assertThat(domein.body!!.ext("correlatieId")).isNotBlank()
    }

    @Test
    fun `een ResponseStatusException met 401 of 403 wordt 502 KOPPELING_FOUT en nooit een 401 (alleen de eigen sessie levert dat)`() {
        listOf(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN).forEach { status ->
            val antwoord = faalbeleid.statusFout(ResponseStatusException(status, "geheime reden"))

            assertThat(antwoord.statusCode).isEqualTo(HttpStatus.BAD_GATEWAY)
            assertThat(antwoord.body!!.status).isEqualTo(502)
            assertThat(antwoord.body!!.ext("code")).isEqualTo("KOPPELING_FOUT")
            assertThat(antwoord.body!!.ext("correlatieId")).isNotBlank()
            assertThat(antwoord.body.toString()).doesNotContain("geheime reden")
        }
    }

    @Test
    fun `een andere ResponseStatusException behoudt de status en wordt ONBEKENDE_FOUT zonder de reden`() {
        val antwoord = faalbeleid.statusFout(ResponseStatusException(HttpStatus.BAD_REQUEST, "geheime reden"))

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.BAD_REQUEST)
        assertThat(antwoord.body!!.status).isEqualTo(400)
        assertThat(antwoord.body!!.ext("code")).isEqualTo("ONBEKENDE_FOUT")
        assertThat(antwoord.body!!.ext("correlatieId")).isNotBlank()
        assertThat(antwoord.body.toString()).doesNotContain("geheime reden")
        assertThat(appender.list.single().formattedMessage).contains(antwoord.body!!.ext("correlatieId")!!)
    }

    @Test
    fun `een niet geconfigureerde module wordt een interne fout met eigen code`() {
        val antwoord = faalbeleid.moduleNietGeconfigureerd(ModuleNotConfiguredException("taak", "objectTypeUrl"))

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR)
        assertThat(antwoord.body!!.ext("code")).isEqualTo("MODULE_NIET_GECONFIGUREERD")
        assertThat(antwoord.body!!.ext("correlatieId")).isNotBlank()
    }

    @Test
    fun `een ontbrekende tenant wordt een interne fout met eigen code`() {
        val antwoord = faalbeleid.tenantOntbreekt(TenantContextMissingException())

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR)
        assertThat(antwoord.body!!.ext("code")).isEqualTo("TENANT_ONTBREEKT")
        assertThat(antwoord.body!!.ext("correlatieId")).isNotBlank()
    }

    @Test
    fun `een configuratiefout van een koppeling wordt een interne fout zonder de melding naar de browser`() {
        val antwoord = faalbeleid.koppelingConfiguratieFout(KoppelingConfiguratieException("verboden header X-Geheim"))

        assertThat(antwoord.statusCode).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR)
        assertThat(antwoord.body!!.ext("code")).isEqualTo("KOPPELING_FOUT")
        assertThat(antwoord.body!!.ext("correlatieId")).isNotBlank()
        assertThat(antwoord.body.toString()).doesNotContain("X-Geheim")
    }

    @Test
    fun `een interne fout gaat met melding, context en correlatieId de log in`() {
        val antwoord = faalbeleid.koppelingConfiguratieFout(KoppelingConfiguratieException("verboden header X-Geheim"))
        val correlatieId = antwoord.body!!.ext("correlatieId")!!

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
        val eerste = faalbeleid.tenantOntbreekt(TenantContextMissingException()).body!!.ext("correlatieId")
        val tweede = faalbeleid.tenantOntbreekt(TenantContextMissingException()).body!!.ext("correlatieId")

        assertThat(eerste).isNotEqualTo(tweede)
    }

    @RestController
    class ProbeController : RestFaalbeleid() {
        override val foutContext = "een probe"

        @GetMapping("/koppeling")
        fun koppeling(): String = throw KoppelingException("zaken", KoppelingFoutsoort.TIMEOUT, KoppelingProblem(title = "t", status = 504))

        @GetMapping("/toegang")
        fun toegang(): String = throw GeenToegangException()

        @GetMapping("/weg")
        fun weg(): String = throw ResponseStatusException(HttpStatus.NOT_FOUND, "geheime reden")
    }

    /** Het contract van #1151: de echte serialisatie is `application/problem+json` met status, title, detail, code en correlatieId. */
    @Test
    fun `Spring vindt de afhandelaars van de basisklasse en antwoordt met problem+json`() {
        val client = WebTestClient.bindToController(ProbeController()).build()

        listOf("/koppeling" to (502 to "KOPPELING_FOUT"), "/toegang" to (403 to "GEEN_TOEGANG"), "/weg" to (404 to "GEEN_TOEGANG")).forEach { (pad, verwacht) ->
            client
                .get()
                .uri(pad)
                .exchange()
                .expectStatus()
                .isEqualTo(verwacht.first)
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo(verwacht.first)
                .jsonPath("$.title")
                .isNotEmpty
                .jsonPath("$.detail")
                .isNotEmpty
                .jsonPath("$.code")
                .isEqualTo(verwacht.second)
                .jsonPath("$.correlatieId")
                .isNotEmpty
                .jsonPath("$.detail")
                .value<String> { assertThat(it).doesNotContain("geheime reden") }
        }
    }
}