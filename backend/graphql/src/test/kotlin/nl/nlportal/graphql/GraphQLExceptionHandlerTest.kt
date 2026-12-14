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
package nl.nlportal.graphql

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import graphql.language.SourceLocation
import graphql.schema.DataFetchingEnvironment
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingConfiguratieException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.fout.BekendeFout
import nl.nlportal.core.fout.BekendeFoutException
import nl.nlportal.core.koppeling.KoppelingProblem
import nl.nlportal.core.koppeling.NietGevondenException
import nl.nlportal.core.modulegate.ModuleNotAvailableException
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException
import org.springframework.security.authentication.BadCredentialsException
import org.slf4j.LoggerFactory
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

class GraphQLExceptionHandlerTest {
    private val env: DataFetchingEnvironment =
        mock(DataFetchingEnvironment::class.java, RETURNS_DEEP_STUBS).also {
            `when`(it.field.sourceLocation).thenReturn(SourceLocation(1, 1))
        }

    @Test
    fun `een module die uit staat geeft de code MODULE_NOT_AVAILABLE met de modulenaam en de eigen melding`() {
        val graphqlFout = GraphQLExceptionHandler().resolveException(ModuleNotAvailableException("berichten"), env).block()!!.single()

        assertEquals("Module 'berichten' is niet beschikbaar", graphqlFout.message)
        assertEquals(mapOf("code" to "MODULE_NOT_AVAILABLE", "module" to "berichten"), graphqlFout.extensions)
    }

    @Test
    fun `geen toegang geeft de code GEEN_TOEGANG met een vaste melding`() {
        val graphqlFout = GraphQLExceptionHandler().resolveException(GeenToegangException(), env).block()!!.single()

        assertEquals("Geen toegang", graphqlFout.message)
        assertEquals(mapOf("code" to "GEEN_TOEGANG"), graphqlFout.extensions)
    }

    @Test
    fun `een 404 of 403 van een bron geeft GEEN_TOEGANG zonder de reden van de bron`() {
        listOf(HttpStatus.NOT_FOUND, HttpStatus.FORBIDDEN).forEach { status ->
            val graphqlFout = GraphQLExceptionHandler().resolveException(ResponseStatusException(status, "zaak 123456782 bestaat niet"), env).block()!!.single()

            assertEquals("Geen toegang", graphqlFout.message)
            assertEquals(mapOf("code" to "GEEN_TOEGANG"), graphqlFout.extensions)
        }
    }

    @Test
    fun `een NietGevondenException geeft dezelfde GEEN_TOEGANG als een 404 van een bron`() {
        val domein = GraphQLExceptionHandler().resolveException(NietGevondenException(), env).block()!!.single()
        val bron = GraphQLExceptionHandler().resolveException(ResponseStatusException(HttpStatus.NOT_FOUND, "zaak 123456782 bestaat niet"), env).block()!!.single()

        assertEquals("Geen toegang", domein.message)
        assertEquals(mapOf("code" to "GEEN_TOEGANG"), domein.extensions)
        assertEquals(bron.message, domein.message)
        assertEquals(bron.extensions, domein.extensions)
    }

    @Test
    fun `een fout van een koppeling toont de browser alleen een generieke melding en de referentie, nooit de details van de bron`() {
        val fout =
            KoppelingException(
                koppeling = "brp",
                soort = KoppelingFoutsoort.BRON_PROBLEEM,
                problem = KoppelingProblem(title = "Persoon 999993653 niet gevonden", status = 404, detail = "BSN 999993653 onbekend"),
            )

        val graphqlFout = GraphQLExceptionHandler().resolveException(fout, env).block()!!.single()

        assertEquals("Koppeling 'brp' is niet beschikbaar (referentie ${fout.correlatieId})", graphqlFout.message)
        assertEquals(mapOf("code" to "KOPPELING_FOUT", "correlatieId" to fout.correlatieId), graphqlFout.extensions)
        assertFalse(graphqlFout.toSpecification().toString().contains("999993653"))
    }

    @Test
    fun `een 401 of 403 van een bron is KOPPELING_FOUT en nooit UNAUTHENTICATED, zonder details van de bron`() {
        listOf(401, 403).forEach { code ->
            val fout =
                KoppelingException(
                    koppeling = "zakenapi",
                    soort = KoppelingFoutsoort.TOEGANG_GEWEIGERD,
                    problem = KoppelingProblem(title = "Token van client x ongeldig", status = code),
                )

            val graphqlFout = GraphQLExceptionHandler().resolveException(fout, env).block()!!.single()

            assertEquals(mapOf("code" to "KOPPELING_FOUT", "correlatieId" to fout.correlatieId), graphqlFout.extensions)
            assertFalse(graphqlFout.toSpecification().toString().contains("client x"))
        }
    }

    @Test
    fun `een ontbrekende identiteit krijgt de code UNAUTHENTICATED en een melding zonder detail`() {
        val fout = AuthenticationCredentialsNotFoundException("An Authentication object was not found; sessie 4f3a van 999993653")

        val graphqlFout = GraphQLExceptionHandler().resolveException(fout, env).block()!!.single()

        assertEquals("Niet geauthenticeerd", graphqlFout.message)
        assertEquals(mapOf("code" to "UNAUTHENTICATED"), graphqlFout.extensions)
        assertFalse(graphqlFout.toSpecification().toString().contains("999993653"))
    }

    @Test
    fun `elke andere authenticatiefout krijgt dezelfde code`() {
        val graphqlFout = GraphQLExceptionHandler().resolveException(BadCredentialsException("geheim detail"), env).block()!!.single()

        assertEquals("UNAUTHENTICATED", graphqlFout.extensions?.get("code"))
        assertFalse(graphqlFout.message.contains("geheim"))
    }

    @Test
    fun `een module die voor de tenant niet is ingesteld toont de browser geen configuratiedetails zoals de OIN`() {
        val fout = ModuleNotConfiguredException("BrpConfiguratie", "Tenant Oin(value=00000099000000000001): modulegegevens")

        val graphqlFout = GraphQLExceptionHandler().resolveException(fout, env).block()!!.single()

        assertEquals("Module is niet beschikbaar", graphqlFout.message)
        assertEquals("MODULE_NIET_GECONFIGUREERD", graphqlFout.extensions?.get("code"))
        assertNotNull(graphqlFout.extensions?.get("correlatieId"))
        assertFalse(graphqlFout.toSpecification().toString().contains("00000099000000000001"))
    }

    @Test
    fun `een request zonder tenant toont de browser een generieke melding`() {
        val graphqlFout = GraphQLExceptionHandler().resolveException(TenantContextMissingException(), env).block()!!.single()

        assertEquals("Niet geautoriseerd", graphqlFout.message)
        assertEquals("TENANT_ONTBREEKT", graphqlFout.extensions?.get("code"))
        assertNotNull(graphqlFout.extensions?.get("correlatieId"))
    }

    @Test
    fun `een configuratiefout van een koppeling toont de browser een generieke melding zonder headernaam`() {
        val fout = KoppelingConfiguratieException("Header 'X-Doelbinding-Geheim' hoort bij de koppeling")

        val graphqlFout = GraphQLExceptionHandler().resolveException(fout, env).block()!!.single()

        assertEquals("Koppeling is niet beschikbaar", graphqlFout.message)
        assertEquals("KOPPELING_FOUT", graphqlFout.extensions?.get("code"))
        assertNotNull(graphqlFout.extensions?.get("correlatieId"))
    }

    @Test
    fun `de log van een interne fout noemt code, klassenaam, melding en correlatieId, zonder stacktrace, en de browser krijgt de melding niet`() {
        val logger = LoggerFactory.getLogger(GraphQLExceptionHandler::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().also { it.start() }
        logger.addAppender(appender)
        try {
            val fout = KoppelingConfiguratieException("Header X-Doelbinding hoort bij de koppeling")

            val graphqlFout = GraphQLExceptionHandler().resolveException(fout, env).block()!!.single()

            val regel = appender.list.single()
            val correlatieId = graphqlFout.extensions?.get("correlatieId") as String
            val tekst = regel.formattedMessage
            assertTrue(tekst.contains("KOPPELING_FOUT"))
            assertTrue(tekst.contains("KoppelingConfiguratieException"))
            assertTrue(tekst.contains("Header X-Doelbinding hoort bij de koppeling"))
            assertTrue(tekst.contains(correlatieId))
            assertEquals(null, regel.throwableProxy)
            assertFalse(graphqlFout.toSpecification().toString().contains("X-Doelbinding"))
        } finally {
            logger.detachAppender(appender)
        }
    }

    @Test
    fun `een onbekende fout toont de browser een vaste melding met ONBEKENDE_FOUT en een correlatieId, en de log bevat de uitzondering met hetzelfde ID`() {
        val logger = LoggerFactory.getLogger(GraphQLExceptionHandler::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().also { it.start() }
        logger.addAppender(appender)
        try {
            val fout = IllegalStateException("Aanroep https://brp.example/personen?bsn=999993653 mislukt")

            val graphqlFout = GraphQLExceptionHandler().resolveException(fout, env).block()!!.single()

            val correlatieId = graphqlFout.extensions?.get("correlatieId") as String
            assertEquals("Er ging iets mis. Probeer het later opnieuw.", graphqlFout.message)
            assertEquals("ONBEKENDE_FOUT", graphqlFout.extensions?.get("code"))
            assertEquals(correlatieId, UUID.fromString(correlatieId).toString())
            assertFalse(graphqlFout.toSpecification().toString().contains("999993653"))
            assertFalse(graphqlFout.toSpecification().toString().contains("brp.example"))

            val regel = appender.list.single()
            assertEquals(Level.ERROR, regel.level)
            assertTrue(regel.formattedMessage.contains(correlatieId))
            assertTrue(regel.formattedMessage.contains("ONBEKENDE_FOUT"))
            assertEquals(fout.message, regel.throwableProxy.message)
        } finally {
            logger.detachAppender(appender)
        }
    }

    @Test
    fun `een bekende fout geeft de vaste melding en alleen de code, zonder correlatieId, log of oorzaak`() {
        val logger = LoggerFactory.getLogger(GraphQLExceptionHandler::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().also { it.start() }
        logger.addAppender(appender)
        try {
            val graphqlFout = GraphQLExceptionHandler().resolveException(BekendeFoutException(TestFout.ONBEKEND), env).block()!!.single()

            assertEquals(TestFout.ONBEKEND.melding, graphqlFout.message)
            assertEquals(mapOf("code" to TestFout.ONBEKEND.code), graphqlFout.extensions)
            assertFalse(graphqlFout.toSpecification().toString().contains("correlatieId"))
            assertFalse(graphqlFout.toSpecification().toString().contains("ONBEKENDE_FOUT"))
            assertTrue(appender.list.isEmpty())
        } finally {
            logger.detachAppender(appender)
        }
    }

    @Test
    fun `een subklasse van BekendeFoutException, zoals een module die maakt, wordt ook herkend`() {
        val graphqlFout = GraphQLExceptionHandler().resolveException(ModuleFoutException(TestFout.ONBEKEND), env).block()!!.single()

        assertEquals(TestFout.ONBEKEND.melding, graphqlFout.message)
        assertEquals(mapOf("code" to TestFout.ONBEKEND.code), graphqlFout.extensions)
        assertFalse(graphqlFout.toSpecification().toString().contains("ONBEKENDE_FOUT"))
    }

    private enum class TestFout(
        override val code: String,
        override val melding: String,
    ) : BekendeFout {
        ONBEKEND("TESTFOUT_ONBEKEND", "Dit is een bekende fout."),
    }

    private class ModuleFoutException(
        fout: TestFout,
    ) : BekendeFoutException(fout)
}