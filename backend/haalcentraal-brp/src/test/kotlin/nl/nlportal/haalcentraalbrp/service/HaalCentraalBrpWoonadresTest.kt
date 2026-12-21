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
package nl.nlportal.haalcentraalbrp.service

import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.haalcentraalbrp.service.AanvangAdreshouding.Datum
import nl.nlportal.haalcentraalbrp.service.AanvangAdreshouding.Jaar
import nl.nlportal.haalcentraalbrp.service.AanvangAdreshouding.JaarMaand
import nl.nlportal.haalcentraalbrp.service.AanvangAdreshouding.Onbekend
import nl.nlportal.haalcentraalbrp.tenant.BrpConfiguratie
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate
import java.time.Year
import java.time.YearMonth

/** De burgergebonden bevraging van het Woonadres (ticket #930): alleen de vertegenwoordigde burger, alleen een binnenlands woonadres. */
internal class HaalCentraalBrpWoonadresTest {
    private lateinit var server: MockWebServer
    private lateinit var service: HaalCentraalBrpService
    private val burger = JwtBuilder().vertegenwoordigdeBsn("999994001").buildAuthentication()
    private val bedrijf = JwtBuilder().vertegenwoordigdeKvk("90012768").buildAuthentication()

    private val adres =
        """{"officieleStraatnaam": "Boterdiep", "korteStraatnaam": "Boterdiep", "huisnummer": 51, "huisletter": "A",
            "huisnummertoevoeging": "bis", "postcode": "9711 LJ", "woonplaats": "Groningen"}"""

    private val woonadres =
        """{"type": "Adres", "functieAdres": {"code": "W", "omschrijving": "Woonadres"},
            "datumVan": {"type": "Datum", "datum": "2015-01-01", "langFormaat": "1 januari 2015"}, "verblijfadres": $adres}"""

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
        service = service(BrpConfiguratie())
    }

    @AfterEach
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `getWoonadres geeft het woonadres van een burger`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(
                personen(
                    """{"type": "Adres", "functieAdres": {"code": "W", "omschrijving": "Woonadres"},
                        "adresseerbaarObjectIdentificatie": "0014010000038820",
                        "datumVan": {"type": "Datum", "datum": "2015-01-01", "langFormaat": "1 januari 2015"},
                        "verblijfadres": $adres}""",
                ),
            )

            val woonadres = service.getWoonadres(burger)

            assertThat(woonadres).isNotNull
            woonadres!!.let {
                assertThat(it.straat).isEqualTo("Boterdiep")
                assertThat(it.huisnummer).isEqualTo(51)
                assertThat(it.huisletter).isEqualTo("A")
                assertThat(it.huisnummertoevoeging).isEqualTo("bis")
                assertThat(it.postcode).isEqualTo("9711 LJ")
                assertThat(it.woonplaats).isEqualTo("Groningen")
                assertThat(it.verblijfsobjectIdentificatie).isEqualTo("0014010000038820")
                assertThat(it.aanvangAdreshouding).isEqualTo(Datum(LocalDate.of(2015, 1, 1)))
            }
        }

    @Test
    fun `getWoonadres vraagt het BSN van de burger en alleen verblijfplaats en gemeenteVanInschrijving op, met de headers van de tenant, ook als de tenant andere velden heeft ingesteld`() =
        TestTenants.metTenant<Unit> {
            service = service(BrpConfiguratie(velden = listOf("naam", "leeftijd"), aanvullendeHeaders = mapOf("x-doelbinding" to "bosrand")))
            server.enqueue(personen(woonadres))

            assertThat(service.getWoonadres(burger)).isNotNull

            val verzoek = server.takeRequest()
            assertThat(verzoek.path).isEqualTo("/personen")
            assertThat(verzoek.getHeader("x-doelbinding")).isEqualTo("bosrand")
            val body = verzoek.body.readUtf8()
            assertThat(body).contains("\"burgerservicenummer\":[\"999994001\"]")
            assertThat(body).contains("\"fields\":[\"verblijfplaats\",\"gemeenteVanInschrijving\"]")
            assertThat(body).doesNotContain("\"naam\"", "\"leeftijd\"")
        }

    @Test
    fun `getWoonadres geeft de code van de gemeente van inschrijving`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(personenInGemeente(woonadres, """{"code": "0518", "omschrijving": "'s-Gravenhage"}"""))

            assertThat(service.getWoonadres(burger)?.gemeenteVanInschrijving).isEqualTo("0518")
        }

    @Test
    fun `getWoonadres geeft geen gemeente van inschrijving als de BRP er geen geeft of geen code`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(personen(woonadres))
            assertThat(service.getWoonadres(burger)?.gemeenteVanInschrijving).isNull()

            server.enqueue(personenInGemeente(woonadres, """{"omschrijving": "Onbekend"}"""))
            assertThat(service.getWoonadres(burger)?.gemeenteVanInschrijving).isNull()

            server.enqueue(personenInGemeente(woonadres, """{"code": "  "}"""))
            assertThat(service.getWoonadres(burger)?.gemeenteVanInschrijving).isNull()
        }

    @Test
    fun `getWoonadres gebruikt de korte straatnaam als de officiële straatnaam ontbreekt`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(personen(woonadres.replace("\"officieleStraatnaam\": \"Boterdiep\", ", "")))

            assertThat(service.getWoonadres(burger)?.straat).isEqualTo("Boterdiep")
        }

    @Test
    fun `getWoonadres geeft een aanvang adreshouding met jaar en maand`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(personen(woonadresMetDatum("""{"type": "JaarMaandDatum", "jaar": 2015, "maand": 3, "langFormaat": "maart 2015"}""")))

            assertThat(service.getWoonadres(burger)?.aanvangAdreshouding).isEqualTo(JaarMaand(YearMonth.of(2015, 3)))
        }

    @Test
    fun `getWoonadres geeft een aanvang adreshouding met alleen een jaar`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(personen(woonadresMetDatum("""{"type": "JaarDatum", "jaar": 2015, "langFormaat": "2015"}""")))

            assertThat(service.getWoonadres(burger)?.aanvangAdreshouding).isEqualTo(Jaar(Year.of(2015)))
        }

    @Test
    fun `getWoonadres geeft Onbekend voor een onbekende datum`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(personen(woonadresMetDatum("""{"type": "DatumOnbekend", "onbekend": true, "langFormaat": "onbekend"}""")))

            assertThat(service.getWoonadres(burger)?.aanvangAdreshouding).isEqualTo(Onbekend)
        }

    @Test
    fun `getWoonadres geeft Onbekend zonder datumVan, met een onbekend datumtype of zonder de verwachte velden`() =
        TestTenants.metTenant<Unit> {
            val zonderAanvang =
                listOf(
                    null,
                    """{"type": "MaandJaarDatum", "jaar": 2015, "maand": 3}""",
                    """{"type": "Datum", "langFormaat": "1 januari 2015"}""",
                    """{"type": "JaarMaandDatum", "jaar": 2015, "langFormaat": "maart 2015"}""",
                    """{"type": "JaarDatum", "langFormaat": "2015"}""",
                    """{"type": "JaarMaandDatum", "jaar": 2015, "maand": 13}""",
                )
            zonderAanvang.forEach { datumVan ->
                server.enqueue(personen(woonadresMetDatum(datumVan)))

                assertThat(service.getWoonadres(burger)?.aanvangAdreshouding).isEqualTo(Onbekend)
            }
        }

    @Test
    fun `getWoonadres geeft null als het geen binnenlands woonadres is`() =
        TestTenants.metTenant<Unit> {
            val geenWoonadres =
                listOf(
                    woonadres.replace("\"code\": \"W\"", "\"code\": \"B\""),
                    woonadres.replace("\"type\": \"Adres\"", "\"type\": \"Locatie\""),
                    woonadres.replace("\"type\": \"Adres\"", "\"type\": \"VerblijfplaatsBuitenland\""),
                    woonadres.replace("\"type\": \"Adres\"", "\"type\": \"VerblijfplaatsOnbekend\""),
                    woonadres.replace("\"type\": \"Adres\"", "\"type\": \"Woonboot\""),
                    woonadres.replace("\"type\": \"Adres\", ", ""),
                    woonadres.replace("\"postcode\": \"9711 LJ\", ", ""),
                    woonadres.replace("\"postcode\": \"9711 LJ\"", "\"postcode\": \" \""),
                    woonadres.replace("\"huisnummer\": 51, ", ""),
                )
            geenWoonadres.forEach { verblijfplaats ->
                server.enqueue(personen(verblijfplaats))

                assertThat(service.getWoonadres(burger)).isNull()
            }
        }

    @Test
    fun `getWoonadres geeft null zonder persoon in het antwoord`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(json("""{"type": "RaadpleegMetBurgerservicenummer", "personen": []}"""))
            assertThat(service.getWoonadres(burger)).isNull()

            server.enqueue(json("""{"type": "RaadpleegMetBurgerservicenummer", "personen": [{}]}"""))
            assertThat(service.getWoonadres(burger)).isNull()
        }

    @Test
    fun `getWoonadres geeft null bij meer dan één persoon in het antwoord`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(personen(woonadres, woonadres))

            assertThat(service.getWoonadres(burger)).isNull()
        }

    @Test
    fun `getWoonadres geeft null voor een bedrijf zonder de bron aan te roepen`() =
        TestTenants.metTenant<Unit> {
            assertThat(service.getWoonadres(bedrijf)).isNull()
            assertThat(server.requestCount).isZero()
        }

    @Test
    fun `getWoonadres geeft een fout bij een 404 van de bron`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(MockResponse().setResponseCode(404))

            assertThrows<KoppelingException> { service.getWoonadres(burger) }
        }

    @Test
    fun `getWoonadres geeft een fout bij een 500 van de bron`() =
        TestTenants.metTenant<Unit> {
            server.enqueue(MockResponse().setResponseCode(500))

            assertThrows<KoppelingException> { service.getWoonadres(burger) }
        }

    @Test
    fun `de toString van een Woonadres en zijn aanvang adreshouding noemt geen persoonsgegeven`() {
        val woonadres = Woonadres("Boterdiep", 51, "A", "bis", "9711 LJ", "Groningen", "0014010000038820", Datum(LocalDate.of(2015, 1, 1)))
        val aanvangen: List<AanvangAdreshouding> =
            listOf(Datum(LocalDate.of(2015, 1, 1)), JaarMaand(YearMonth.of(2015, 3)), Jaar(Year.of(2015)), Onbekend, woonadres.aanvangAdreshouding)

        assertThat(woonadres.toString()).isEqualTo("Woonadres(***)")
        assertThat(woonadres.copy(huisnummer = 2).toString()).isEqualTo("Woonadres(***)")
        assertThat(aanvangen.map { it.toString() })
            .containsExactly("Datum(***)", "JaarMaand(***)", "Jaar(***)", "Onbekend", "Datum(***)")
        aanvangen.forEach { aanvang ->
            assertThat(aanvang.toString()).doesNotContain("2015", "januari", "maart")
        }
    }

    private fun service(configuratie: BrpConfiguratie): HaalCentraalBrpService {
        val url = server.url("/").toString().trimEnd('/')
        val tenant =
            TestTenants.tenant(
                koppelingen = mapOf("brp" to TestTenants.koppeling(url)),
                modules = mapOf("brp" to configuratie),
            )
        return HaalCentraalBrpService(TestTenants.register(tenant), TestTenants.directory(tenant))
    }

    private fun woonadresMetDatum(datumVan: String?): String {
        val aanvang = if (datumVan == null) "" else """"datumVan": $datumVan, """
        return """{"type": "Adres", "functieAdres": {"code": "W", "omschrijving": "Woonadres"}, $aanvang"verblijfadres": $adres}"""
    }

    private fun personen(vararg verblijfplaatsen: String) = json("""{"type": "RaadpleegMetBurgerservicenummer", "personen": [${verblijfplaatsen.joinToString(",") { """{"verblijfplaats": $it}""" }}]}""")

    private fun personenInGemeente(
        verblijfplaats: String,
        gemeente: String,
    ) = json("""{"type": "RaadpleegMetBurgerservicenummer", "personen": [{"verblijfplaats": $verblijfplaats, "gemeenteVanInschrijving": $gemeente}]}""")

    private fun json(body: String) =
        MockResponse()
            .setBody(body)
            .addHeader("Content-Type", "application/json")
}