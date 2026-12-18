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
package nl.nlportal.zakenapi.service

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.domain.OntbrekendeBronReden
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Locale
import java.util.UUID

/**
 * Elke bron heeft eigen koppelingen en dus eigen bulkhead en circuit breaker (ZB-D4): staat de breaker van de leesbron open, dan krijgt
 * die bron geen aanvraag meer, is ze een ontbrekende bron en wordt de hoofdbron gewoon bevraagd.
 */
class ZaakBronnenBreakerTest {
    private val typeA = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private lateinit var opstelling: ZaakBronnenOpstelling

    @BeforeEach
    fun start() {
        // De standaardinstelling opent de breaker na tien storingen, en hij blijft open binnen de test.
        opstelling = ZaakBronnenOpstelling()
        opstelling.lees.dispatcher = antwoord { MockResponse().setResponseCode(500) }
        opstelling.catalogiHoofd.dispatcher = antwoord { MockResponse().setHeader("Content-Type", "application/json").setBody("""{"identificatie":"x","omschrijving":"o","isEindstatus":false}""") }
        opstelling.hoofd.dispatcher = antwoord { hoofdPagina() }
    }

    @AfterEach
    fun stop() = opstelling.close()

    private fun antwoord(maakAntwoord: () -> MockResponse) =
        object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = maakAntwoord()
        }

    private fun bedrijf(): PortalAuthentication = JwtBuilder().vertegenwoordigdeKvk("12345678").buildAuthentication()

    private fun hoofdPagina(): MockResponse {
        val uuid = UUID(0L, 1L)
        val zaak =
            """{"uuid":"$uuid","url":"${opstelling.basis(opstelling.hoofd)}/zaken/api/v1/zaken/$uuid","identificatie":"Z1","omschrijving":"o",""" +
                """"zaaktype":"${opstelling.basis(opstelling.catalogiHoofd)}/catalogi/api/v1/zaaktypen/$typeA","startdatum":"2026-01-01","einddatum":null,"status":null}"""
        return MockResponse().setHeader("Content-Type", "application/json").setBody("""{"count":1,"next":null,"previous":null,"results":[$zaak]}""")
    }

    /** Roept de leesbron aan tot de breaker open is; geeft het aantal aanvragen dat de bron toen had. */
    private suspend fun open(bronnen: ZaakBronnen): Int {
        repeat(15) {
            val fout = assertThrows<KoppelingException> { bronnen.bron(BronSleutel("lees")).zaken(bedrijf()) }
            if (fout.soort == KoppelingFoutsoort.CIRCUIT_OPEN) return opstelling.lees.requestCount
        }
        error("de circuit breaker van de leesbron ging niet open")
    }

    @Test
    fun `een open breaker van de leesbron geeft CIRCUIT_OPEN zonder aanvraag en de hoofdbron wordt gewoon bevraagd`() =
        runTest {
            val bronnen = opstelling.bronnen()

            TestTenants.alsTenant(BOSRAND) {
                val aanvragenBijOpen = open(bronnen)
                repeat(3) { assertThrows<KoppelingException> { bronnen.bron(BronSleutel("lees")).zaken(bedrijf()) } }
                val hoofdPagina = bronnen.hoofdbron().zaken(bedrijf())

                assertThat(opstelling.lees.requestCount).isEqualTo(aanvragenBijOpen)
                assertThat(hoofdPagina.content.map { it.identificatie }).containsExactly("Z1")
            }
        }

    @Test
    fun `in de samengestelde lijst is een leesbron met open breaker een ontbrekende bron en blijft de hoofdbron zichtbaar`() =
        runBlocking<Unit> {
            val bronnen = opstelling.bronnen()
            val lijst = ZakenLijst(bronnen)

            val pagina =
                TestTenants.alsTenant(BOSRAND) {
                    val aanvragenBijOpen = open(bronnen)
                    val pagina = lijst.zaken(bedrijf(), ZaakVraag(page = 1, pageSize = 20), Locale.forLanguageTag("nl"))
                    assertThat(opstelling.lees.requestCount).isEqualTo(aanvragenBijOpen)
                    pagina
                }

            assertThat(pagina.content.map { it.identificatie }).containsExactly("Z1")
            assertThat(pagina.ontbrekendeBronnen).singleElement().satisfies({
                assertThat(it.reden).isEqualTo(OntbrekendeBronReden.NIET_BEREIKBAAR)
                assertThat(it.bronlabel).isEqualTo("Vergunningsysteem")
            })
        }
}