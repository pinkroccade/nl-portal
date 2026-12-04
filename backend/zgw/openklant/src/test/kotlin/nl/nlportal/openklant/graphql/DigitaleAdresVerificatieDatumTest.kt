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
package nl.nlportal.openklant.graphql

import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.openklant.client.domain.OpenKlant2DigitaleAdres
import nl.nlportal.openklant.client.domain.OpenKlant2DigitaleAdresUpdate
import nl.nlportal.openklant.graphql.domain.DigitaleAdresRequest
import nl.nlportal.openklant.graphql.domain.DigitaleAdresType
import nl.nlportal.openklant.service.OpenKlant2Service
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.verificatie.graphql.domain.VerificatieType
import nl.nlportal.verificatie.service.VerificatieService
import nl.nlportal.verificatie.tenant.VerificatieConfiguratie
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** De verificatiedatum van een digitaal adres zet alleen de backend, na een geslaagde verificatie (#853); de client kan hem niet meesturen. */
internal class DigitaleAdresVerificatieDatumTest {
    private val tenant = TestTenants.WIJDE_VELD
    private lateinit var bron: MockWebServer
    private val openklant = mock<OpenKlant2Service>()
    private val authenticatie = mock<PortalAuthentication>()
    private val uuid = UUID.randomUUID()
    private val bestaand =
        OpenKlant2DigitaleAdres(uuid = uuid, adres = "a@b.example", omschrijving = "werk", soortDigitaalAdres = "email", verificatieDatum = LocalDate.of(2024, 1, 2))

    @BeforeEach
    fun setUp() {
        bron = MockWebServer().also { it.start() }
    }

    @AfterEach
    fun tearDown() {
        bron.shutdown()
    }

    private fun mutatie(): DigitaleAdresMutation {
        val wijdeVeld =
            TestTenants.tenant(
                tenant,
                koppelingen = mapOf("verificatie" to TestTenants.zgwKoppeling(bron.url("/").toString().trimEnd('/'), clientId = "nl-portal", geheimnaam = "verificatie-secret", oin = tenant)),
                modules = mapOf("verificatie" to VerificatieConfiguratie(typenMetVerificatie = listOf(VerificatieType.EMAIL))),
            )
        val service = VerificatieService(TestTenants.register(wijdeVeld), TestTenants.directory(wijdeVeld), TestTenants.ALLE_GEHEIMEN)
        return DigitaleAdresMutation(openklant, service)
    }

    private fun verzoek(
        waarde: String,
        code: String? = null,
    ) = DigitaleAdresRequest(uuid = uuid, waarde = waarde, type = DigitaleAdresType.EMAIL, omschrijving = "werk", verificatieCode = code)

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun `een update zonder code start de verificatie en slaat niets op`() {
        bron.enqueue(json("""{"success":true}"""))
        runBlocking { whenever(openklant.findDigitaleAdressen(any(), any(), any())).thenReturn(listOf(bestaand)) }

        val antwoord = TestTenants.metTenant(tenant) { mutatie().updateUserDigitaleAdres(authenticatie, verzoek("nieuw@b.example")) }

        assertThat(antwoord?.verificatieNeeded).isTrue()
        runBlocking { verify(openklant, never()).updateDigitaleAdresById(any(), any()) }
    }

    @Test
    fun `een update met een geldige code slaat het adres op met de datum van vandaag`() {
        bron.enqueue(json("""{"verified":true,"verifiedOn":"2026-12-04T10:00:00Z"}"""))
        runBlocking {
            whenever(openklant.findDigitaleAdressen(any(), any(), any())).thenReturn(listOf(bestaand))
            whenever(openklant.updateDigitaleAdresById(any(), any())).thenReturn(bestaand)
        }

        TestTenants.metTenant(tenant) { mutatie().updateUserDigitaleAdres(authenticatie, verzoek("nieuw@b.example", "123456")) }

        val update = argumentCaptor<OpenKlant2DigitaleAdresUpdate>()
        runBlocking { verify(openklant).updateDigitaleAdresById(any(), update.capture()) }
        assertThat(update.firstValue.verificatieDatum).isEqualTo(LocalDate.now())
    }

    @Test
    fun `een update met een ongeldige code slaat niets op`() {
        bron.enqueue(json("""{"verified":false,"verifiedOn":"2026-12-04T10:00:00Z"}"""))
        runBlocking { whenever(openklant.findDigitaleAdressen(any(), any(), any())).thenReturn(listOf(bestaand)) }

        val antwoord = TestTenants.metTenant(tenant) { mutatie().updateUserDigitaleAdres(authenticatie, verzoek("nieuw@b.example", "000000")) }

        assertThat(antwoord?.verificatieCodeVerified).isFalse()
        runBlocking { verify(openklant, never()).updateDigitaleAdresById(any(), any()) }
    }

    @Test
    fun `een update die de waarde niet wijzigt behoudt de bestaande datum uit Open Klant zonder verificatie`() {
        runBlocking {
            whenever(openklant.findDigitaleAdressen(any(), any(), any())).thenReturn(listOf(bestaand))
            whenever(openklant.updateDigitaleAdresById(any(), any())).thenReturn(bestaand)
        }

        TestTenants.metTenant(tenant) { mutatie().updateUserDigitaleAdres(authenticatie, verzoek("a@b.example")) }

        val update = argumentCaptor<OpenKlant2DigitaleAdresUpdate>()
        runBlocking { verify(openklant).updateDigitaleAdresById(any(), update.capture()) }
        assertThat(update.firstValue.verificatieDatum).isEqualTo(LocalDate.of(2024, 1, 2))
        assertThat(bron.requestCount).isZero()
    }

    @Test
    fun `een create met een geldige code slaat het adres op met de datum van vandaag`() {
        bron.enqueue(json("""{"verified":true,"verifiedOn":"2026-12-04T10:00:00Z"}"""))
        runBlocking { whenever(openklant.createDigitaleAdres(any(), any())).thenReturn(bestaand) }

        TestTenants.metTenant(tenant) { mutatie().createUserDigitaleAdres(authenticatie, verzoek("nieuw@b.example", "123456")) }

        val nieuw = argumentCaptor<OpenKlant2DigitaleAdres>()
        runBlocking { verify(openklant).createDigitaleAdres(any(), nieuw.capture()) }
        assertThat(nieuw.firstValue.verificatieDatum).isEqualTo(LocalDate.now())
    }

    @Test
    fun `de client kan geen verificatiedatum meesturen`() {
        assertThat(DigitaleAdresRequest::class.java.declaredFields.map { it.name }).doesNotContain("verificatieDatum")
    }
}