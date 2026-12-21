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
package nl.nlportal.afval.graphql

import com.jayway.jsonpath.PathNotFoundException
import nl.nlportal.afval.AFVAL_MODULE
import nl.nlportal.afval.service.AfvalFout
import nl.nlportal.afval.tenant.AfvalConfiguratie
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.TenantKoppelingAuth
import nl.nlportal.core.tenancy.TenantKoppelingAuthType
import nl.nlportal.core.testing.EenTenantTestConfiguratie
import nl.nlportal.core.testing.ModuleFlagBestand
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.haalcentraalbrp.BRP_MODULE
import nl.nlportal.haalcentraalbrp.tenant.BrpConfiguratie
import nl.nlportal.portal.authentication.test.WithBedrijfUser
import nl.nlportal.portal.authentication.test.WithBurgerUser
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.graphql.test.tester.GraphQlTester
import org.springframework.graphql.test.tester.HttpGraphQlTester
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import tools.jackson.databind.JsonNode
import java.time.Instant
import java.time.OffsetDateTime
import java.time.Year
import java.util.concurrent.TimeUnit

/**
 * De GraphQL-oppervlakte van afval (ticket #931) van request tot en met antwoord: een echte
 * [nl.nlportal.afval.service.AfvalService] en een echte [nl.nlportal.afval.client.DiftarClient] tegen een [MockWebServer]
 * voor de BRP en een voor Diftar. Testpersoon: BSN 999994001, adres 1234AB 12, Verblijfsobject 0518010000123456.
 * [afvalContactUrl] (ticket #1003) leest alleen het tenantbestand.
 */
@SpringBootTest
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient(timeout = "36000")
@TestInstance(TestInstance.Lifecycle.PER_METHOD)
internal class AfvalQueryIT(
    @Autowired private val httpGraphQlTester: HttpGraphQlTester,
    @Autowired private val moduleGate: ModuleGate,
) {
    companion object {
        /** Eén flagbestand voor alle testcontexts van deze module (OpenFeature is een JVM-brede singleton). */
        internal val vlaggen = ModuleFlagBestand(listOf(AFVAL_MODULE, BRP_MODULE))

        @JvmStatic
        @DynamicPropertySource
        fun featureFlags(registry: DynamicPropertyRegistry) = vlaggen.registreer(registry)

        @JvmStatic
        val brpServer: MockWebServer = MockWebServer().also { it.start() }

        @JvmStatic
        val diftarServer: MockWebServer = MockWebServer().also { it.start() }

        @JvmStatic
        @AfterAll
        fun afterAll() {
            brpServer.shutdown()
            diftarServer.shutdown()
        }

        private const val BSN = "999994001"
        private const val GEMEENTE = "0518"
        private const val VERBLIJFSOBJECT = "0518010000123456"
        private const val LEDIGINGEN = "/v1/ledigingen"
        private const val STORTINGEN = "/v1/stortingen"

        private const val DATUM_2015 = """{"type": "Datum", "datum": "2015-01-01"}"""
        private const val JAAR_MAAND_MAART_2025 = """{"type": "JaarMaandDatum", "jaar": 2025, "maand": 3}"""

        /** Delen van het adres en de persoon van de test die in geen enkele foutmelding voorkomen mogen. */
        private val PERSOONSGEGEVENS = listOf(BSN, "1234AB", "Marktstraat", "Bosrand", VERBLIJFSOBJECT)

        private const val VERBRUIK_QUERY =
            """query(${'$'}belastingjaar: Int!) {
                afvalVerbruik(belastingjaar: ${'$'}belastingjaar) {
                    adres { straat huisnummer huisletter huisnummertoevoeging postcode woonplaats }
                    belastingjaar
                    inschrijfdatum
                    inschrijfdatumNauwkeurigheid
                    inschrijfdatumOnvolledig
                    ledigingen { datumTijd fractieCode fractieOmschrijving gewichtInKg }
                    stortingen { datumTijd fractieCode fractieOmschrijving volumeInLiters containerTitel containerId }
                }
            }"""

        private const val JAREN_QUERY = "query { afvalBelastingjaren { eerste laatste } }"
        private const val CONTACT_URL_QUERY = "query { afvalContactUrl }"
    }

    /**
     * De tenant van de gedeelde testhulp ([EenTenantTestConfiguratie]), met de koppelingen `brp` en `afval` naar de
     * mockservers en `modules.afval.contactUrl`; elk request draagt de identiteit die de test zet en draait als die tenant
     * (zoals de tenantresolutie dat doet).
     */
    @TestConfiguration
    class TenantConfiguratie : EenTenantTestConfiguratie() {
        override fun tenantDirectory(): TenantDirectory =
            TestTenants.directory(
                TestTenants.tenant(
                    koppelingen =
                        mapOf(
                            "brp" to TestTenants.koppeling(brpServer.url("/brp").toString(), TenantKoppelingAuth(TenantKoppelingAuthType.GEEN)),
                            "afval" to TestTenants.koppeling(diftarServer.url("/v1").toString(), TenantKoppelingAuth(TenantKoppelingAuthType.GEEN)),
                        ),
                    modules =
                        mapOf(
                            "brp" to BrpConfiguratie(),
                            "afval" to AfvalConfiguratie(contactUrl = "https://www.example.nl/contact"),
                        ),
                    gemeentecode = GEMEENTE,
                ),
            )
    }

    private var brpAntwoord: MockResponse = personen(verblijfplaats())
    private var diftarStatus: Map<String, Int> = emptyMap()
    private var ledigingen: List<String> = emptyList()
    private var stortingen: List<String> = emptyList()
    private var brpVerzoekenEerder: Int = 0
    private var diftarVerzoekenEerder: Int = 0

    /** De service leest het huidige jaar van de systeemklok; de test hetzelfde. */
    private val ditJaar: Int = Year.now().value

    @BeforeEach
    internal fun setUp() {
        // De servers zijn gedeeld: leeg de wachtrijen, anders leest takeRequest() het verzoek van een eerdere test.
        leeg(brpServer)
        leeg(diftarServer)
        brpVerzoekenEerder = brpServer.requestCount
        diftarVerzoekenEerder = diftarServer.requestCount
        brpAntwoord = personen(verblijfplaats())
        diftarStatus = emptyMap()
        ledigingen = emptyList()
        stortingen = emptyList()
        brpServer.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = brpAntwoord
            }
        diftarServer.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val pad = request.requestUrl?.encodedPath.orEmpty()
                    diftarStatus[pad]?.let { return fout(it) }
                    val (veld, items) =
                        when (pad) {
                            LEDIGINGEN -> "ledigingen" to ledigingen
                            STORTINGEN -> "stortingen" to stortingen
                            else -> return fout(404)
                        }
                    return json("""{"_links":{"self":{"href":"${diftarServer.url(pad)}"}},"$veld":[${items.joinToString(",")}]}""")
                }
            }
    }

    @AfterEach
    internal fun herstelFlag() {
        vlaggen.herstel(moduleGate)
    }

    // Het gelukte pad.

    @Test
    @WithBurgerUser(BSN)
    fun `afvalVerbruik geeft het eigen adres, de inschrijfdatum, de ledigingen en de stortingen`() {
        ledigingen = listOf(lediging("L1", "2026-03-15T08:12:30+01:00"))
        stortingen = listOf(storting("S1", "2026-03-16T09:00:30+01:00"))

        val verbruik = verbruik(ditJaar)

        assertThat(verbruik.requiredAt("/adres/straat")?.stringValue()).isEqualTo("Marktstraat")
        assertThat(verbruik.requiredAt("/adres/huisnummer")?.intValue()).isEqualTo(12)
        assertThat(verbruik.requiredAt("/adres/huisletter")?.isNull).isTrue()
        assertThat(verbruik.requiredAt("/adres/huisnummertoevoeging")?.isNull).isTrue()
        assertThat(verbruik.requiredAt("/adres/postcode")?.stringValue()).isEqualTo("1234AB")
        assertThat(verbruik.requiredAt("/adres/woonplaats")?.stringValue()).isEqualTo("Bosrand")
        assertThat(verbruik.requiredAt("/belastingjaar")?.intValue()).isEqualTo(ditJaar)
        assertThat(verbruik.requiredAt("/inschrijfdatum")?.stringValue()).isEqualTo("2015-01-01")
        assertThat(verbruik.requiredAt("/inschrijfdatumNauwkeurigheid")?.stringValue()).isEqualTo("DAG")
        assertThat(verbruik.requiredAt("/inschrijfdatumOnvolledig")?.booleanValue()).isFalse()
        // De `DateTime`-scalar bepaalt de tekstvorm (UTC); het gaat om het tijdstip zelf.
        assertThat(tijdstip(verbruik, "/ledigingen/0/datumTijd")).isEqualTo(OffsetDateTime.parse("2026-03-15T08:12:30+01:00").toInstant())
        assertThat(verbruik.requiredAt("/ledigingen/0/fractieCode")?.stringValue()).isEqualTo("L1")
        assertThat(verbruik.requiredAt("/ledigingen/0/fractieOmschrijving")?.stringValue()).isEqualTo("GFT-afval")
        assertThat(verbruik.requiredAt("/ledigingen/0/gewichtInKg")?.doubleValue()).isEqualTo(12.5)
        assertThat(tijdstip(verbruik, "/stortingen/0/datumTijd")).isEqualTo(OffsetDateTime.parse("2026-03-16T09:00:30+01:00").toInstant())
        assertThat(verbruik.requiredAt("/stortingen/0/fractieCode")?.stringValue()).isEqualTo("S1")
        assertThat(verbruik.requiredAt("/stortingen/0/volumeInLiters")?.doubleValue()).isEqualTo(30.0)
        assertThat(verbruik.requiredAt("/stortingen/0/containerTitel")?.stringValue()).isEqualTo("Container op de Markt")
        assertThat(verbruik.requiredAt("/stortingen/0/containerId")?.stringValue()).isEqualTo("C-7")
    }

    @Test
    @WithBurgerUser(BSN)
    fun `afvalVerbruik vraagt Diftar met de postcode en het huisnummer, zonder verblijfsobjectIdentificatie`() {
        verbruik(ditJaar)

        val verzoeken = diftarVerzoeken()
        assertThat(verzoeken.map { it.first }).containsExactlyInAnyOrder(LEDIGINGEN, STORTINGEN)
        verzoeken.forEach { (_, query) ->
            assertThat(query)
                .containsEntry("postcode", "1234AB")
                .containsEntry("huisnummer", "12")
                .containsEntry("vanaf", "$ditJaar-01-01")
                .containsEntry("totEnMet", "$ditJaar-12-31")
                .doesNotContainKey("verblijfsobjectIdentificatie")
        }
    }

    @Test
    @WithBurgerUser(BSN)
    fun `afvalBelastingjaren geeft dit jaar en de twee jaar ervoor, zonder Diftar aan te roepen`() {
        val jaren = jaren()

        assertThat(jaren.requiredAt("/eerste")?.intValue()).isEqualTo(ditJaar - 2)
        assertThat(jaren.requiredAt("/laatste")?.intValue()).isEqualTo(ditJaar)
        assertThat(brpVerzoeken()).isEqualTo(1)
        assertThat(diftarVerzoeken()).isEmpty()
    }

    @Test
    @WithBurgerUser(BSN)
    fun `afvalContactUrl geeft de contactlink van de tenant, zonder de BRP of Diftar aan te roepen`() {
        val contactUrl =
            httpGraphQlTester
                .document(CONTACT_URL_QUERY)
                .execute()
                .errors()
                .verify()
                .path("afvalContactUrl")
                .entity(String::class.java)
                .get()

        assertThat(contactUrl).isEqualTo("https://www.example.nl/contact")
        assertThat(brpVerzoeken()).isZero()
        assertThat(diftarVerzoeken()).isEmpty()
    }

    @Test
    @WithBedrijfUser(kvkNummer = "90012768")
    fun `een bedrijf krijgt de contactlink ook, zonder de BRP of Diftar aan te roepen`() {
        val contactUrl = contactUrl()

        assertThat(contactUrl).isEqualTo("https://www.example.nl/contact")
        assertThat(brpVerzoeken()).isZero()
        assertThat(diftarVerzoeken()).isEmpty()
    }

    @Test
    @WithBurgerUser(BSN)
    fun `afvalContactUrl is niet beschikbaar als de modulevlag uit staat`() {
        vlaggen.zet(AFVAL_MODULE, aan = false, gate = moduleGate)

        fout(CONTACT_URL_QUERY, emptyMap()) { melding, extensions ->
            assertThat(melding).isEqualTo("Module 'afval' is niet beschikbaar")
            assertThat(extensions).containsEntry("code", "MODULE_NOT_AVAILABLE")
        }
    }

    @Test
    @WithBurgerUser(BSN)
    fun `een inschrijfdatum met jaar en maand geeft de laatste dag van de maand, nauwkeurigheid MAAND en onvolledig in dat jaar`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_MAAND_MAART_2025))

        val verbruik = verbruik(2025)

        assertThat(verbruik.requiredAt("/inschrijfdatum")?.stringValue()).isEqualTo("2025-03-31")
        assertThat(verbruik.requiredAt("/inschrijfdatumNauwkeurigheid")?.stringValue()).isEqualTo("MAAND")
        assertThat(verbruik.requiredAt("/inschrijfdatumOnvolledig")?.booleanValue()).isTrue()
        diftarVerzoeken().forEach { (_, query) ->
            assertThat(query).containsEntry("vanaf", "2025-03-31").containsEntry("totEnMet", "2025-12-31")
        }
    }

    @Test
    @WithBurgerUser(BSN)
    fun `een inschrijfdatum met jaar en maand houdt zijn nauwkeurigheid in een later jaar, waar het verbruik op 1 januari begint`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_MAAND_MAART_2025))

        val verbruik = verbruik(ditJaar)

        assertThat(verbruik.requiredAt("/inschrijfdatum")?.stringValue()).isEqualTo("2025-03-31")
        assertThat(verbruik.requiredAt("/inschrijfdatumNauwkeurigheid")?.stringValue()).isEqualTo("MAAND")
        assertThat(verbruik.requiredAt("/inschrijfdatumOnvolledig")?.booleanValue()).isFalse()
        diftarVerzoeken().forEach { (_, query) -> assertThat(query).containsEntry("vanaf", "$ditJaar-01-01") }
    }

    // De weigeringen: een vaste code en melding, zonder gegevens van de burger of de bron, en zonder data.

    @Test
    @WithBurgerUser(BSN)
    fun `afvalVerbruik is niet beschikbaar als de modulevlag uit staat`() {
        vlaggen.zet(AFVAL_MODULE, aan = false, gate = moduleGate)

        val antwoord =
            fout(VERBRUIK_QUERY, mapOf("belastingjaar" to ditJaar)) { melding, extensions ->
                assertThat(melding).isEqualTo("Module 'afval' is niet beschikbaar")
                assertThat(extensions).containsEntry("code", "MODULE_NOT_AVAILABLE")
            }

        zonderVeld(antwoord, "afvalVerbruik")
        assertThat(brpVerzoeken()).isZero()
        assertThat(diftarVerzoeken()).isEmpty()
    }

    @Test
    @WithBedrijfUser(kvkNummer = "90012768")
    fun `een bedrijf krijgt AFVAL_ALLEEN_VOOR_BURGER, zonder de BRP of Diftar aan te roepen`() {
        val controleer = bekendeFout(AfvalFout.ALLEEN_VOOR_BURGER)

        zonderVeld(fout(VERBRUIK_QUERY, mapOf("belastingjaar" to ditJaar), controleer), "afvalVerbruik")
        zonderVeld(fout(JAREN_QUERY, emptyMap(), controleer), "afvalBelastingjaren")

        assertThat(brpVerzoeken()).isZero()
        assertThat(diftarVerzoeken()).isEmpty()
    }

    @Test
    @WithBurgerUser(BSN)
    fun `zonder woonadres geeft afvalVerbruik AFVAL_GEEN_ADRES zonder Diftar aan te roepen`() {
        brpAntwoord = personen()

        zonderVeld(fout(VERBRUIK_QUERY, mapOf("belastingjaar" to ditJaar), bekendeFout(AfvalFout.GEEN_ADRES)), "afvalVerbruik")

        assertThat(brpVerzoeken()).isEqualTo(1)
        assertThat(diftarVerzoeken()).isEmpty()
    }

    @Test
    @WithBurgerUser(BSN)
    fun `een burger ingeschreven in een andere gemeente krijgt AFVAL_GEEN_ADRES zonder Diftar aan te roepen`() {
        brpAntwoord = personen(verblijfplaats(), gemeente = "0363")

        zonderVeld(fout(VERBRUIK_QUERY, mapOf("belastingjaar" to ditJaar), bekendeFout(AfvalFout.GEEN_ADRES)), "afvalVerbruik")

        assertThat(diftarVerzoeken()).isEmpty()
    }

    @Test
    @WithBurgerUser(BSN)
    fun `een 404 van Diftar geeft AFVAL_ADRES_ONBEKEND en geen lege lijsten`() {
        diftarStatus = mapOf(LEDIGINGEN to 404)

        zonderVeld(fout(VERBRUIK_QUERY, mapOf("belastingjaar" to ditJaar), bekendeFout(AfvalFout.ADRES_ONBEKEND)), "afvalVerbruik")
    }

    @Test
    @WithBurgerUser(BSN)
    fun `een belastingjaar buiten het bereik geeft AFVAL_PERIODE_ONGELDIG zonder Diftar aan te roepen`() {
        zonderVeld(fout(VERBRUIK_QUERY, mapOf("belastingjaar" to ditJaar + 1), bekendeFout(AfvalFout.PERIODE_ONGELDIG)), "afvalVerbruik")

        assertThat(diftarVerzoeken()).isEmpty()
    }

    @Test
    @WithBurgerUser(BSN)
    fun `een 500 van Diftar op ledigingen geeft KOPPELING_FOUT met een correlatieId, geen data en geen tekst van de bron`() {
        diftarStatus = mapOf(LEDIGINGEN to 500)
        stortingen = listOf(storting("S1", "2026-03-16T09:00:30+01:00"))

        koppelingFoutZonderData()
    }

    @Test
    @WithBurgerUser(BSN)
    fun `een 500 van Diftar op stortingen geeft KOPPELING_FOUT met een correlatieId, geen data en geen tekst van de bron`() {
        diftarStatus = mapOf(STORTINGEN to 500)
        ledigingen = listOf(lediging("L1", "2026-03-16T09:00:30+01:00"))

        koppelingFoutZonderData()
    }

    private fun koppelingFoutZonderData() {
        val antwoord =
            fout(VERBRUIK_QUERY, mapOf("belastingjaar" to ditJaar)) { melding, extensions ->
                assertThat(extensions).containsEntry("code", "KOPPELING_FOUT")
                val correlatieId = extensions["correlatieId"]
                assertThat(correlatieId).isNotNull.isInstanceOf(String::class.java)
                // De melding noemt de koppeling en de referentie voor de log, nooit de `detail` van de bron.
                assertThat(melding).startsWith("Koppeling 'afval' is niet beschikbaar").contains(correlatieId.toString())
                assertThat(tekst(melding, extensions)).doesNotContain(PERSOONSGEGEVENS)
            }

        zonderVeld(antwoord, "afvalVerbruik")
    }

    /**
     * Voert [document] uit met [variabelen] en eist precies één fout, met de melding en de extensions waar [controle] ze
     * controleert; daarna levert zij `data` van het antwoord om na te lopen.
     */
    private fun fout(
        document: String,
        variabelen: Map<String, Any>,
        controle: (melding: String, extensions: Map<String, Any>) -> Unit,
    ): GraphQlTester.Traversable =
        httpGraphQlTester
            .document(document)
            .variables(variabelen)
            .execute()
            .errors()
            .satisfy { fouten -> controle(checkNotNull(fouten.single().message) { "Een GraphQL-fout heeft een melding" }, fouten.single().extensions.orEmpty()) }

    /**
     * `data` van het antwoord op een mislukte query bevat [veld] niet: het veld is niet-nullable, dus GraphQL zet het op
     * `null` of laat het weg, en geeft in geen geval lege lijsten of een adres terug.
     */
    private fun zonderVeld(
        antwoord: GraphQlTester.Traversable,
        veld: String,
    ) {
        try {
            antwoord.path(veld).valueIsNull()
        } catch (fout: AssertionError) {
            // De tester meldt een veld dat GraphQL weglaat uit `data` als een fout met die oorzaak; dat is geen data.
            if (generateSequence<Throwable>(fout) { it.cause }.none { it is PathNotFoundException }) throw fout
        }
    }

    /** De controle op een bekende fout van de AfvalService: de vaste melding en code, zonder persoonsgegevens of correlatieId. */
    private fun bekendeFout(fout: AfvalFout): (String, Map<String, Any>) -> Unit =
        { melding, extensions ->
            assertThat(melding).isEqualTo(fout.melding)
            assertThat(extensions).containsEntry("code", fout.code).doesNotContainKey("correlatieId")
            assertThat(tekst(melding, extensions)).doesNotContain(PERSOONSGEGEVENS)
        }

    private fun tekst(
        melding: String,
        extensions: Map<String, Any>,
    ): String = "$melding $extensions"

    private fun verbruik(belastingjaar: Int): JsonNode =
        httpGraphQlTester
            .document(VERBRUIK_QUERY)
            .variable("belastingjaar", belastingjaar)
            .execute()
            .errors()
            .verify()
            .path("afvalVerbruik")
            .entity(JsonNode::class.java)
            .get()

    /** Het tijdstip op [pad] als moment; de tekstvorm bepaalt de `DateTime`-scalar. */
    private fun tijdstip(
        verbruik: JsonNode,
        pad: String,
    ): Instant = OffsetDateTime.parse(verbruik.requiredAt(pad).stringValue()).toInstant()

    private fun contactUrl(): String =
        httpGraphQlTester
            .document(CONTACT_URL_QUERY)
            .execute()
            .errors()
            .verify()
            .path("afvalContactUrl")
            .entity(String::class.java)
            .get()

    private fun jaren(): JsonNode =
        httpGraphQlTester
            .document(JAREN_QUERY)
            .execute()
            .errors()
            .verify()
            .path("afvalBelastingjaren")
            .entity(JsonNode::class.java)
            .get()

    private fun brpVerzoeken(): Int = brpServer.requestCount - brpVerzoekenEerder

    /** De paden en de query (naam naar waarde) van de Diftar-verzoeken van deze test. */
    private fun diftarVerzoeken(): List<Pair<String, Map<String, String>>> {
        val verzoeken = mutableListOf<Pair<String, Map<String, String>>>()
        while (verzoeken.size < diftarServer.requestCount - diftarVerzoekenEerder) {
            val verzoek = diftarServer.takeRequest(5, TimeUnit.SECONDS) ?: break
            val query =
                verzoek.requestUrl?.query.orEmpty().split('&').filter { it.isNotEmpty() }.associate {
                    it.substringBefore('=') to it.substringAfter('=', "")
                }
            verzoeken.add(verzoek.requestUrl?.encodedPath.orEmpty() to query)
        }
        return verzoeken
    }

    private fun leeg(server: MockWebServer) {
        while (server.takeRequest(0, TimeUnit.MILLISECONDS) != null) {
            // leegmaken
        }
    }

    private fun lediging(
        code: String,
        datumTijd: String,
    ) = """{"datumTijd":"$datumTijd","fractieCode":"$code","fractieOmschrijving":"GFT-afval","gewichtInKg":12.5}"""

    private fun storting(
        code: String,
        datumTijd: String,
    ) = """{"datumTijd":"$datumTijd","fractieCode":"$code","fractieOmschrijving":"GFT-afval","volumeInLiters":30,"VerzamelcontainerTitel":"Container op de Markt","VerzamelcontainerId":"C-7"}"""

    /** Een fout van de bron; de `detail` noemt persoonsgegevens die nooit naar de browser mogen gaan. */
    private fun fout(status: Int) =
        MockResponse()
            .setResponseCode(status)
            .addHeader("Content-Type", "application/problem+json")
            .setBody("""{"type":"about:blank","title":"Fout","status":$status,"detail":"Fout voor BSN $BSN op 1234AB 12"}""")

    private fun json(body: String) = MockResponse().setResponseCode(200).addHeader("Content-Type", "application/json").setBody(body)

    /** Het antwoord van de BRP op `/personen` met [verblijfplaats]; zonder argument is er geen persoon in het antwoord. */
    private fun personen(
        verblijfplaats: String? = null,
        gemeente: String = GEMEENTE,
    ) = json("""{"type": "RaadpleegMetBurgerservicenummer", "personen": [${verblijfplaats?.let { """{"verblijfplaats": $it, "gemeenteVanInschrijving": {"code": "$gemeente"}}""" }.orEmpty()}]}""")

    /** De verblijfplaats van de testpersoon; [datumVan] is de invoer waar de service op reageert. */
    private fun verblijfplaats(datumVan: String = DATUM_2015): String =
        """{"type": "Adres", "functieAdres": {"code": "W", "omschrijving": "Woonadres"}, "adresseerbaarObjectIdentificatie": "$VERBLIJFSOBJECT", "datumVan": $datumVan, """ +
            """"verblijfadres": {"officieleStraatnaam": "Marktstraat", "korteStraatnaam": "Marktstraat", "huisnummer": 12, "postcode": "1234AB", "woonplaats": "Bosrand"}}"""
}