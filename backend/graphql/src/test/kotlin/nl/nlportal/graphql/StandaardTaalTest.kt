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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.mock.http.server.reactive.MockServerHttpRequest
import org.springframework.mock.web.server.MockServerWebExchange
import org.springframework.web.server.i18n.AcceptHeaderLocaleContextResolver
import java.util.Locale

/** De taal van een aanvraag is deterministisch: zonder `Accept-Language` is het `nl`, wat de standaardtaal van de JVM ook is (op CI `en`). */
class StandaardTaalTest {
    private val jvmTaal = Locale.getDefault()
    private val resolver = StandaardTaalNl().postProcessAfterInitialization(AcceptHeaderLocaleContextResolver(), "localeContextResolver") as AcceptHeaderLocaleContextResolver

    @BeforeEach
    fun jvmOpEngels() = Locale.setDefault(Locale.ENGLISH)

    @AfterEach
    fun herstel() = Locale.setDefault(jvmTaal)

    private fun taalVan(header: String?): Locale? {
        val request = MockServerHttpRequest.get("/graphql").apply { header?.let { header("Accept-Language", it) } }
        return resolver.resolveLocaleContext(MockServerWebExchange.from(request)).locale
    }

    @Test
    fun `zonder Accept-Language is de taal nl, ook onder een Engelse JVM`() {
        assertEquals(Locale.of("nl"), taalVan(null))
    }

    @Test
    fun `een Accept-Language van de aanvraag wint van de standaardtaal`() {
        assertEquals(Locale.ENGLISH, taalVan("en"))
    }
}