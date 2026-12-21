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
package nl.nlportal.afval.service

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.Value
import nl.nlportal.afval.client.DiftarClient
import nl.nlportal.core.featureflag.FeatureContextFactory
import nl.nlportal.core.featureflag.FeatureFlag
import nl.nlportal.core.featureflag.FeatureFlagProperties
import nl.nlportal.core.featureflag.FeatureGate
import nl.nlportal.core.featureflag.ToggleType
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.tenancy.Betrouwbaarheidsniveau
import nl.nlportal.core.tenancy.Inlogmiddel
import nl.nlportal.core.tenancy.TenantKoppelingAuth
import nl.nlportal.core.tenancy.TenantKoppelingAuthType
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.haalcentraalbrp.service.HaalCentraalBrpService
import nl.nlportal.haalcentraalbrp.tenant.BrpConfiguratie
import nl.nlportal.portal.authentication.domain.Gebruiker
import nl.nlportal.portal.authentication.domain.Identiteit
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.domain.Vertegenwoordigde
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * De autorisatieregel "alleen het eigen woonadres" van de AfvalService (ticket #930), tegen een echte [HaalCentraalBrpService]
 * en een echte [DiftarClient] met elk een eigen [MockWebServer]: bij elke weigering is Diftar nul keer aangeroepen, en vóór het
 * woonadres ook de BRP. Testpersoon: BSN 999994001, adres 1234AB 12, Verblijfsobject 0518010000123456.
 */
internal class AfvalServiceTest {
    private lateinit var brpServer: MockWebServer
    private lateinit var diftarServer: MockWebServer
    private lateinit var service: AfvalService
    private lateinit var gate: NepGate

    private var brpAntwoord: MockResponse = personen(verblijfplaats())
    private var diftarStatus: Map<String, Int> = emptyMap()
    private var ledigingen: List<String> = emptyList()
    private var stortingen: List<String> = emptyList()
    private var blijftDoorverwijzen: Boolean = false
    private val genomenVerzoeken = mutableListOf<Pair<String, Map<String, String>>>()

    private val logAppender = ListAppender<ILoggingEvent>()
    private val serviceLogger = LoggerFactory.getLogger(AfvalService::class.java) as Logger

    private val burger = burger(Inlogmiddel.DIGID)
    private val bedrijf = authenticatie(Vertegenwoordigde.Bedrijf("90012768"), Inlogmiddel.EHERKENNING)

    @BeforeEach
    fun setUp() {
        logAppender.start()
        serviceLogger.addAppender(logAppender)
        brpServer = MockWebServer().also { it.start() }
        diftarServer = MockWebServer().also { it.start() }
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
                    val pagina = query(request)["page"]?.toIntOrNull() ?: 1
                    val next =
                        if (blijftDoorverwijzen) {
                            ""","next":{"href":"${diftarServer.url("$pad?page=${pagina + 1}")}"}"""
                        } else {
                            ""
                        }
                    return json(200, """{"_links":{"self":{"href":"${diftarServer.url(pad)}"}$next},"$veld":[${items.joinToString(",")}]}""")
                }
            }
        gate = NepGate(aan = false)
        service = service(gate)
    }

    @AfterEach
    fun tearDown() {
        serviceLogger.detachAppender(logAppender)
        logAppender.stop()
        brpServer.shutdown()
        diftarServer.shutdown()
    }

    // Regel 4a: alleen burgers.

    @Test
    fun `een bedrijf krijgt ALLEEN_VOOR_BURGER bij afvalVerbruik, zonder de BRP of Diftar aan te roepen`() {
        val fout = assertFout(AfvalFout.ALLEEN_VOOR_BURGER) { service.afvalVerbruik(bedrijf, 2026) }

        assertThat(fout.message).isEqualTo("Afvalverbruik is alleen beschikbaar voor inwoners.")
        assertThat(brpServer.requestCount).isZero()
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een bedrijf krijgt ALLEEN_VOOR_BURGER bij belastingjaren, zonder de BRP of Diftar aan te roepen`() {
        assertFout(AfvalFout.ALLEEN_VOOR_BURGER) { service.belastingjaren(bedrijf) }

        assertThat(brpServer.requestCount).isZero()
        assertThat(diftarServer.requestCount).isZero()
    }

    // Regel 4b: de burger handelt voor zichzelf (toelatingslijst).

    @Test
    fun `DIGID_MACHTIGEN geeft NIET_BIJ_MACHTIGING in beide functies, zonder de BRP of Diftar aan te roepen`() {
        beideFuncties(burger(Inlogmiddel.DIGID_MACHTIGEN)) { aanroep -> assertFout(AfvalFout.NIET_BIJ_MACHTIGING, aanroep) }

        assertThat(brpServer.requestCount).isZero()
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `EHERKENNING met een burger geeft NIET_BIJ_MACHTIGING, zonder de BRP of Diftar aan te roepen`() {
        beideFuncties(burger(Inlogmiddel.EHERKENNING)) { aanroep -> assertFout(AfvalFout.NIET_BIJ_MACHTIGING, aanroep) }

        assertThat(brpServer.requestCount).isZero()
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een machtigingsbereik met een UUID geeft NIET_BIJ_MACHTIGING, ook met een toegestaan inlogmiddel`() {
        val gemachtigde = burger(Inlogmiddel.DIGID, machtigingsbereikUuids = listOf(UUID.fromString("7f0c2a8e-4d5b-4c3a-9e6f-1d2e3f4a5b6c")))

        beideFuncties(gemachtigde) { aanroep -> assertFout(AfvalFout.NIET_BIJ_MACHTIGING, aanroep) }

        assertThat(brpServer.requestCount).isZero()
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een leeg maar aanwezig machtigingsbereik geeft NIET_BIJ_MACHTIGING`() {
        beideFuncties(burger(Inlogmiddel.YIVI, machtigingsbereikUuids = emptyList())) { aanroep -> assertFout(AfvalFout.NIET_BIJ_MACHTIGING, aanroep) }

        assertThat(brpServer.requestCount).isZero()
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `DIGID, YIVI en GEBRUIKERSNAAM zonder machtigingsbereik handelen voor zichzelf`() {
        listOf(Inlogmiddel.DIGID, Inlogmiddel.YIVI, Inlogmiddel.GEBRUIKERSNAAM).forEachIndexed { index, inlogmiddel ->
            val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger(inlogmiddel), 2026) }

            assertThat(verbruik.belastingjaar).describedAs("$inlogmiddel").isEqualTo(2026)
            assertThat(diftarServer.requestCount).describedAs("$inlogmiddel").isEqualTo(2 * (index + 1))
        }
    }

    // Regel 4c: het woonadres.

    @Test
    fun `zonder woonadres geeft afvalVerbruik GEEN_ADRES zonder Diftar aan te roepen`() {
        brpAntwoord = personen()

        assertFout(AfvalFout.GEEN_ADRES) { service.afvalVerbruik(burger, 2026) }

        assertThat(brpServer.requestCount).isEqualTo(1)
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `zonder woonadres geeft belastingjaren GEEN_ADRES zonder Diftar aan te roepen`() {
        brpAntwoord = personen()

        assertFout(AfvalFout.GEEN_ADRES) { service.belastingjaren(burger) }

        assertThat(diftarServer.requestCount).isZero()
    }

    // Doelbinding (#1042): alleen een burger ingeschreven in de gemeente van de tenant, vóór elke call naar Diftar.

    @Test
    fun `een burger ingeschreven in een andere gemeente krijgt GEEN_ADRES bij afvalVerbruik en belastingjaren, zonder Diftar aan te roepen`() {
        brpAntwoord = personen(verblijfplaats(), gemeente = ANDERE_GEMEENTE)

        beideFuncties(burger) { aanroep -> assertFout(AfvalFout.GEEN_ADRES, aanroep) }

        assertThat(brpServer.requestCount).isEqualTo(2)
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een gemeentecode met afwijkende opmaak in de BRP is geen overeenkomst, want de vergelijking is exact`() {
        listOf("518", " 0518", "0518 ", "05 18").forEach { gemeente ->
            brpAntwoord = personen(verblijfplaats(), gemeente = gemeente)

            beideFuncties(burger) { aanroep -> assertFout(AfvalFout.GEEN_ADRES, aanroep) }
        }

        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een burger zonder gemeente van inschrijving in de BRP krijgt GEEN_ADRES zonder Diftar aan te roepen`() {
        brpAntwoord = personen(verblijfplaats(), gemeente = null)

        beideFuncties(burger) { aanroep -> assertFout(AfvalFout.GEEN_ADRES, aanroep) }

        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een tenant zonder gemeentecode krijgt GEEN_ADRES zonder Diftar aan te roepen, ook als de BRP een gemeente geeft`() {
        service = service(gate, gemeentecode = null)

        beideFuncties(burger) { aanroep -> assertFout(AfvalFout.GEEN_ADRES, aanroep) }

        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een burger ingeschreven in de gemeente van de tenant krijgt zijn verbruik`() {
        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.belastingjaar).isEqualTo(2026)
        assertThat(diftarServer.requestCount).isEqualTo(2)
    }

    @Test
    fun `een weigering om de gemeente logt zonder BSN, postcode of gemeentecode en geeft een vaste melding`() {
        brpAntwoord = personen(verblijfplaats(), gemeente = ANDERE_GEMEENTE)

        val fout = assertFout(AfvalFout.GEEN_ADRES) { service.afvalVerbruik(burger, 2026) }

        assertThat(fout.message).isEqualTo("Er is geen woonadres in de gemeente bekend.")
        val regels = logAppender.list.map { it.formattedMessage }
        assertThat(regels).hasSize(1)
        assertThat(regels.single()).doesNotContain(PERSONSGEGEVENS).doesNotContain(ANDERE_GEMEENTE, GEMEENTE)
    }

    @Test
    fun `een KoppelingException van de BRP gaat ongewijzigd door`() {
        brpAntwoord = fout(500)

        assertThrows<KoppelingException> { TestTenants.metTenant { service.afvalVerbruik(burger, 2026) } }
        assertThrows<KoppelingException> { TestTenants.metTenant { service.belastingjaren(burger) } }

        assertThat(diftarServer.requestCount).isZero()
    }

    // Regel 4d: de inschrijfdatum.

    @Test
    fun `een onbekende aanvang adreshouding geeft INSCHRIJFDATUM_ONTBREEKT zonder Diftar aan te roepen`() {
        listOf(ONBEKEND, "null").forEach { datumVan ->
            brpAntwoord = personen(verblijfplaats(datumVan = datumVan))

            beideFuncties(burger) { aanroep -> assertFout(AfvalFout.INSCHRIJFDATUM_ONTBREEKT, aanroep) }
        }

        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `JaarMaand maart 2025 geeft voor 2025 vanaf 31 maart en een onvolledige inschrijfdatum`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_MAAND_MAART_2025))
        ledigingen = listOf(lediging("ervoor", "2025-03-30T12:00:00+01:00"), lediging("op-de-dag", "2025-03-31T02:00:00+02:00"), lediging("erna", "2025-04-01T02:00:00+02:00"))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2025) }

        assertThat(verbruik.inschrijfdatumOnvolledig).isTrue()
        assertThat(verbruik.ledigingen.map { it.fractieCode }).containsExactly("op-de-dag", "erna")
        assertThat(diftarPeriodes()).containsOnly("2025-03-31" to "2025-12-31")
    }

    @Test
    fun `JaarMaand maart 2025 geeft voor 2026 vanaf 1 januari en een volledige inschrijfdatum`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_MAAND_MAART_2025))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.inschrijfdatumOnvolledig).isFalse()
        assertThat(diftarPeriodes()).containsOnly("2026-01-01" to "2026-12-31")
    }

    @Test
    fun `Jaar 2025 geeft voor 2025 vanaf 31 december en een onvolledige inschrijfdatum`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_2025))
        ledigingen = listOf(lediging("ervoor", "2025-12-30T23:30:00+01:00"), lediging("op-de-dag", "2025-12-31T00:30:00+01:00"))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2025) }

        assertThat(verbruik.inschrijfdatumOnvolledig).isTrue()
        assertThat(verbruik.ledigingen.map { it.fractieCode }).containsExactly("op-de-dag")
        assertThat(diftarPeriodes()).containsOnly("2025-12-31" to "2025-12-31")
    }

    @Test
    fun `Jaar 2025 geeft voor 2026 vanaf 1 januari en een volledige inschrijfdatum`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_2025))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.inschrijfdatumOnvolledig).isFalse()
        assertThat(diftarPeriodes()).containsOnly("2026-01-01" to "2026-12-31")
    }

    // De inschrijfdatum en haar nauwkeurigheid in het resultaat (ticket #931): per vorm van de aanvang adreshouding één.

    @Test
    fun `een volledige aanvang adreshouding geeft de datum van de BRP met nauwkeurigheid DAG`() {
        brpAntwoord = personen(verblijfplaats(datumVan = DATUM_2025_03_10))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.inschrijfdatum).isEqualTo(LocalDate.of(2025, 3, 10))
        assertThat(verbruik.inschrijfdatumNauwkeurigheid).isEqualTo(Nauwkeurigheid.DAG)
        assertThat(verbruik.inschrijfdatumOnvolledig).isFalse()
    }

    @Test
    fun `JaarMaand geeft de laatste dag van de maand met nauwkeurigheid MAAND, ook als de periode niet met die dag begint`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_MAAND_MAART_2025))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.inschrijfdatum).isEqualTo(LocalDate.of(2025, 3, 31))
        assertThat(verbruik.inschrijfdatumNauwkeurigheid).isEqualTo(Nauwkeurigheid.MAAND)
        // De inschrijfdatum is en blijft bij benadering bekend; of het verbruik met die dag begint, is een apart gegeven.
        assertThat(verbruik.inschrijfdatumOnvolledig).isFalse()
    }

    @Test
    fun `Jaar geeft 31 december met nauwkeurigheid JAAR, ook als de periode niet met die dag begint`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_2025))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.inschrijfdatum).isEqualTo(LocalDate.of(2025, 12, 31))
        assertThat(verbruik.inschrijfdatumNauwkeurigheid).isEqualTo(Nauwkeurigheid.JAAR)
        assertThat(verbruik.inschrijfdatumOnvolledig).isFalse()
    }

    // Regel 4e: het bereik.

    @Test
    fun `belastingjaren is 2024 tot en met 2026 bij een inschrijfdatum in 2015, zonder Diftar aan te roepen`() {
        val jaren = TestTenants.metTenant { service.belastingjaren(burger) }

        assertThat(jaren).isEqualTo(AfvalBelastingjaren(2024, 2026))
        assertThat(brpServer.requestCount).isEqualTo(1)
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `belastingjaren is 2025 tot en met 2026 bij een inschrijfdatum op 10 maart 2025, zonder Diftar aan te roepen`() {
        brpAntwoord = personen(verblijfplaats(datumVan = DATUM_2025_03_10))

        assertThat(TestTenants.metTenant { service.belastingjaren(burger) }).isEqualTo(AfvalBelastingjaren(2025, 2026))
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `belastingjaren begint in het jaar van de inschrijfdatum als die later ligt`() {
        brpAntwoord = personen(verblijfplaats(datumVan = """{"type": "Datum", "datum": "2026-06-01"}"""))

        assertThat(TestTenants.metTenant { service.belastingjaren(burger) }).isEqualTo(AfvalBelastingjaren(2026, 2026))
    }

    @Test
    fun `een inschrijfdatum in een later jaar geeft PERIODE_ONGELDIG in beide functies`() {
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_2027))

        beideFuncties(burger) { aanroep -> assertFout(AfvalFout.PERIODE_ONGELDIG, aanroep) }

        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een belastingjaar buiten het bereik geeft PERIODE_ONGELDIG zonder Diftar aan te roepen`() {
        listOf(2023, 2027).forEach { jaar ->
            assertFout(AfvalFout.PERIODE_ONGELDIG) { service.afvalVerbruik(burger, jaar) }
        }

        assertThat(brpServer.requestCount).isEqualTo(2)
        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `een belastingjaar vóór het jaar van de inschrijfdatum geeft PERIODE_ONGELDIG zonder Diftar aan te roepen`() {
        brpAntwoord = personen(verblijfplaats(datumVan = DATUM_2025_03_10))

        assertFout(AfvalFout.PERIODE_ONGELDIG) { service.afvalVerbruik(burger, 2024) }

        assertThat(diftarServer.requestCount).isZero()
    }

    // Regel 4g: de toggle.

    @Test
    fun `toggle uit vraagt met precies de adresvelden van het BRP-woonadres en zonder verblijfsobjectIdentificatie`() {
        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.belastingjaar).isEqualTo(2026)
        assertThat(gate.evaluaties).isEqualTo(1)
        assertThat(diftarVerzoeken().map { it.first }).containsExactlyInAnyOrder(LEDIGINGEN, STORTINGEN)
        diftarVerzoeken().forEach { (_, query) ->
            assertThat(query).containsExactlyInAnyOrderEntriesOf(
                mapOf("postcode" to "1234AB", "huisnummer" to "12", "vanaf" to "2026-01-01", "totEnMet" to "2026-12-31", "pageSize" to "200"),
            )
        }
    }

    @Test
    fun `toggle uit neemt huisletter en huisnummertoevoeging uit het woonadres over`() {
        brpAntwoord = personen(verblijfplaats(adres = ADRES_MET_TOEVOEGING))

        TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        diftarVerzoeken().forEach { (_, query) ->
            assertThat(query).containsEntry("huisletter", "A").containsEntry("huisnummertoevoeging", "bis").doesNotContainKey("verblijfsobjectIdentificatie")
        }
    }

    @Test
    fun `een toggle die niet te evalueren is, gedraagt zich als uit`() {
        service = service(NepGate { throw IllegalStateException("de flagbron reageert niet") })

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.belastingjaar).isEqualTo(2026)
        diftarVerzoeken().forEach { (_, query) ->
            assertThat(query).containsEntry("postcode", "1234AB").doesNotContainKey("verblijfsobjectIdentificatie")
        }
    }

    @Test
    fun `een toggle die niet te evalueren is, logt een waarschuwing met alleen de klassenaam van de fout`() {
        service = service(NepGate { throw IllegalStateException("flagbron 1234AB onbereikbaar") })

        TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        val waarschuwingen = logAppender.list.filter { it.level == Level.WARN }
        assertThat(waarschuwingen).hasSize(1)
        val melding = waarschuwingen.single().formattedMessage
        assertThat(melding).contains("IllegalStateException")
        assertThat(melding).doesNotContain("1234AB", "flagbron")
        assertThat(waarschuwingen.single().throwableProxy).isNull()
    }

    @Test
    fun `toggle aan vraagt alleen met de verblijfsobjectIdentificatie`() {
        gate = NepGate(aan = true)
        service = service(gate)

        TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(gate.evaluaties).isEqualTo(1)
        assertThat(diftarVerzoeken().map { it.first }).containsExactlyInAnyOrder(LEDIGINGEN, STORTINGEN)
        diftarVerzoeken().forEach { (_, query) ->
            assertThat(query).containsExactlyInAnyOrderEntriesOf(
                mapOf("verblijfsobjectIdentificatie" to VERBLIJFSOBJECT, "vanaf" to "2026-01-01", "totEnMet" to "2026-12-31", "pageSize" to "200"),
            )
        }
    }

    @Test
    fun `toggle aan zonder Verblijfsobject geeft GEEN_ADRES, zonder terugval op de adresvelden`() {
        gate = NepGate(aan = true)
        service = service(gate)

        listOf(null, "", "  ").forEach { identificatie ->
            brpAntwoord = personen(verblijfplaats(verblijfsobject = identificatie))

            assertFout(AfvalFout.GEEN_ADRES) { service.afvalVerbruik(burger, 2026) }
        }

        assertThat(diftarServer.requestCount).isZero()
    }

    @Test
    fun `de toggle wordt één keer per aanroep geëvalueerd, met de tenant en de verwachte vlag`() {
        TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(gate.evaluaties).isEqualTo(1)

        assertThat(gate.vlag).isEqualTo(FeatureFlag("ops.afval.zoeken-op-verblijfsobject", ToggleType.OPS))
        assertThat(gate.context?.getValue(FeatureContextFactory.TENANT)).isEqualTo(Value(TestTenants.BOSRAND.value))
        assertThat(
            gate.context
                ?.asMap()
                ?.values
                .orEmpty()
                .map { it.toString() },
        ).doesNotContain(BSN)
    }

    @Test
    fun `de toggle is niet geëvalueerd als eerder is geweigerd`() {
        assertFout(AfvalFout.ALLEEN_VOOR_BURGER) { service.afvalVerbruik(bedrijf, 2026) }
        assertFout(AfvalFout.NIET_BIJ_MACHTIGING) { service.belastingjaren(burger(Inlogmiddel.DIGID_MACHTIGEN)) }
        assertFout(AfvalFout.PERIODE_ONGELDIG) { service.afvalVerbruik(burger, 2023) }

        assertThat(gate.evaluaties).isZero()
    }

    // Regel 4f en 4i: de periode en het datumfilter.

    @Test
    fun `de vanaf en totEnMet in de Diftar-aanvraag volgen het belastingjaar`() {
        listOf(2024, 2025, 2026).forEach { jaar -> TestTenants.metTenant { service.afvalVerbruik(burger, jaar) } }

        assertThat(diftarServer.requestCount).isEqualTo(6)
        assertThat(diftarPeriodes()).containsOnly("2024-01-01" to "2024-12-31", "2025-01-01" to "2025-12-31", "2026-01-01" to "2026-12-31")
    }

    @Test
    fun `ledigingen en stortingen buiten de periode, in Europe Amsterdam, zijn weggelaten`() {
        // 2024-12-31T23:30Z is in Amsterdam al 1 januari 2025; 2025-12-31T23:30Z is daar al 1 januari 2026.
        ledigingen =
            listOf(
                lediging("ervoor", "2024-12-31T22:30:00Z"),
                lediging("eerste-morgen", "2024-12-31T23:30:00Z"),
                lediging("midden", "2025-06-01T12:00:00+02:00"),
                lediging("laatste-avond", "2025-12-31T22:30:00Z"),
                lediging("erna", "2025-12-31T23:30:00Z"),
            )
        stortingen = listOf(storting("ervoor", "2024-12-31T22:30:00Z"), storting("midden", "2025-06-01T12:00:00+02:00"), storting("erna", "2025-12-31T23:30:00Z"))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2025) }

        assertThat(verbruik.ledigingen.map { it.fractieCode }).containsExactly("eerste-morgen", "midden", "laatste-avond")
        assertThat(verbruik.stortingen.map { it.fractieCode }).containsExactly("midden")
    }

    @Test
    fun `afvalVerbruik geeft het adres, het jaar, de ledigingen en de stortingen uit Diftar`() {
        brpAntwoord = personen(verblijfplaats(adres = ADRES_MET_TOEVOEGING))
        ledigingen = listOf(lediging("L1", DATUM_TIJD_2026))
        stortingen = listOf(storting("S1", DATUM_TIJD_2026))

        val verbruik = TestTenants.metTenant { service.afvalVerbruik(burger, 2026) }

        assertThat(verbruik.adres).isEqualTo(AfvalAdres("Marktstraat", 18, "A", "bis", "1234AB", "Bosrand"))
        assertThat(verbruik.belastingjaar).isEqualTo(2026)
        assertThat(verbruik.ledigingen.map { it.fractieCode }).containsExactly("L1")
        assertThat(verbruik.stortingen.map { it.fractieCode }).containsExactly("S1")
        assertThat(verbruik.inschrijfdatum).isEqualTo(LocalDate.of(2015, 1, 1))
        assertThat(verbruik.inschrijfdatumNauwkeurigheid).isEqualTo(Nauwkeurigheid.DAG)
        assertThat(verbruik.inschrijfdatumOnvolledig).isFalse()
        assertThat(diftarServer.requestCount).isEqualTo(2)
    }

    // Regel 4h: de fouten van Diftar.

    @Test
    fun `een 404 van Diftar op de ledigingen geeft ADRES_ONBEKEND`() {
        diftarStatus = mapOf(LEDIGINGEN to 404)

        assertFout(AfvalFout.ADRES_ONBEKEND) { service.afvalVerbruik(burger, 2026) }
    }

    @Test
    fun `een 404 van Diftar op de stortingen geeft ADRES_ONBEKEND`() {
        diftarStatus = mapOf(STORTINGEN to 404)

        assertFout(AfvalFout.ADRES_ONBEKEND) { service.afvalVerbruik(burger, 2026) }
    }

    @Test
    fun `een 500 op de ledigingen geeft een KoppelingException en nooit een lege lijst`() {
        diftarStatus = mapOf(LEDIGINGEN to 500)
        stortingen = listOf(storting("S1", DATUM_TIJD_2026))

        val fout = assertThrows<KoppelingException> { TestTenants.metTenant { service.afvalVerbruik(burger, 2026) } }

        assertThat(fout.status).isEqualTo(500)
    }

    @Test
    fun `een 500 op de stortingen geeft een KoppelingException en nooit een lege lijst`() {
        diftarStatus = mapOf(STORTINGEN to 500)
        ledigingen = listOf(lediging("L1", DATUM_TIJD_2026))

        val fout = assertThrows<KoppelingException> { TestTenants.metTenant { service.afvalVerbruik(burger, 2026) } }

        assertThat(fout.status).isEqualTo(500)
    }

    @Test
    fun `meer dan tien pagina's geeft PERIODE_ONGELDIG zonder de oorspronkelijke uitzondering als cause`() {
        blijftDoorverwijzen = true

        val fout = assertFout(AfvalFout.PERIODE_ONGELDIG) { service.afvalVerbruik(burger, 2026) }

        assertThat(fout.cause).isNull()
    }

    @Test
    fun `een paginalimiet van Diftar logt een waarschuwing zonder persoonsgegevens`() {
        blijftDoorverwijzen = true

        assertFout(AfvalFout.PERIODE_ONGELDIG) { service.afvalVerbruik(burger, 2026) }

        val waarschuwingen = logAppender.list.filter { it.level == Level.WARN }
        assertThat(waarschuwingen).hasSize(1)
        PERSONSGEGEVENS.forEach { assertThat(waarschuwingen.single().formattedMessage).doesNotContain(it) }
        assertThat(waarschuwingen.single().throwableProxy).isNull()
    }

    // Regel 3 en 5: geen persoonsgegevens in de tekstweergave of de melding.

    @Test
    fun `de toString van AfvalVerbruik en AfvalAdres bevat geen persoonsgegevens`() {
        val adres = AfvalAdres("Marktstraat", 12, "A", "bis", "1234AB", "Bosrand")
        val verbruik =
            AfvalVerbruik(
                adres = adres,
                belastingjaar = 2026,
                ledigingen = emptyList(),
                stortingen = emptyList(),
                inschrijfdatum = LocalDate.of(2015, 1, 1),
                inschrijfdatumNauwkeurigheid = Nauwkeurigheid.DAG,
                inschrijfdatumOnvolledig = true,
            )

        assertThat(adres.toString()).isEqualTo("AfvalAdres(***)")
        assertThat(verbruik.toString()).isEqualTo("AfvalVerbruik(belastingjaar=2026, ledigingen=0, stortingen=0, inschrijfdatumOnvolledig=true)")
        assertThat(verbruik.toString()).doesNotContain("2015-01-01")
        listOf(adres.toString(), verbruik.toString()).forEach { tekst -> assertThat(tekst).doesNotContain(PERSONSGEGEVENS) }
    }

    @Test
    fun `elke fout heeft een vaste code en melding zonder persoonsgegevens`() {
        assertThat(AfvalFout.entries.map { it.code to it.melding }).containsExactly(
            "AFVAL_ALLEEN_VOOR_BURGER" to "Afvalverbruik is alleen beschikbaar voor inwoners.",
            "AFVAL_NIET_BIJ_MACHTIGING" to "Afvalverbruik is niet beschikbaar als u namens iemand anders bent ingelogd.",
            "AFVAL_GEEN_ADRES" to "Er is geen woonadres in de gemeente bekend.",
            "AFVAL_INSCHRIJFDATUM_ONTBREEKT" to "De datum waarop u op dit adres bent ingeschreven, is niet bekend.",
            "AFVAL_PERIODE_ONGELDIG" to "Dit belastingjaar is niet beschikbaar.",
            "AFVAL_ADRES_ONBEKEND" to "Voor uw adres is geen afvalverbruik bekend.",
        )
        AfvalFout.entries.forEach { fout ->
            val melding = AfvalException(fout).message

            assertThat(melding).isEqualTo(fout.melding)
            assertThat(melding).doesNotContain(PERSONSGEGEVENS)
        }
    }

    @Test
    fun `de fouten die de service bij een echt adres gooit, noemen het adres, het BSN, het jaar, de datum en de bron niet`() {
        val gemeten = mutableListOf<AfvalException>()
        brpAntwoord = personen()
        gemeten += assertFout(AfvalFout.GEEN_ADRES) { service.afvalVerbruik(burger, 2026) }
        brpAntwoord = personen(verblijfplaats(datumVan = ONBEKEND))
        gemeten += assertFout(AfvalFout.INSCHRIJFDATUM_ONTBREEKT) { service.afvalVerbruik(burger, 2026) }
        brpAntwoord = personen(verblijfplaats(datumVan = JAAR_2027))
        gemeten += assertFout(AfvalFout.PERIODE_ONGELDIG) { service.afvalVerbruik(burger, 2026) }
        brpAntwoord = personen(verblijfplaats())
        gemeten += assertFout(AfvalFout.PERIODE_ONGELDIG) { service.afvalVerbruik(burger, 2027) }
        diftarStatus = mapOf(LEDIGINGEN to 404)
        gemeten += assertFout(AfvalFout.ADRES_ONBEKEND) { service.afvalVerbruik(burger, 2026) }
        diftarStatus = emptyMap()
        blijftDoorverwijzen = true
        gemeten += assertFout(AfvalFout.PERIODE_ONGELDIG) { service.afvalVerbruik(burger, 2026) }
        blijftDoorverwijzen = false
        gate = NepGate(aan = true)
        service = service(gate)
        brpAntwoord = personen(verblijfplaats(verblijfsobject = null))
        gemeten += assertFout(AfvalFout.GEEN_ADRES) { service.afvalVerbruik(burger, 2026) }
        gemeten += assertFout(AfvalFout.NIET_BIJ_MACHTIGING) { service.afvalVerbruik(burger(Inlogmiddel.DIGID, emptyList()), 2026) }

        assertThat(gemeten).hasSize(8)
        gemeten.forEach { fout ->
            assertThat(fout.message)
                .describedAs(fout.fout.name)
                .isNotNull()
                .doesNotContain(PERSONSGEGEVENS)
                .doesNotContain(BSN, "Diftar", "BRP", "2026", "2027")
            assertThat(fout.cause).isNull()
        }
    }

    /** De service met [gate] en een vaste klok (15 juni 2026, Europe Amsterdam), tegen de twee mockservers. */
    private fun service(
        gate: FeatureGate,
        gemeentecode: String? = GEMEENTE,
    ): AfvalService {
        val tenant =
            TestTenants.tenant(
                koppelingen =
                    mapOf(
                        "brp" to TestTenants.koppeling(brpServer.url("/").toString().trimEnd('/')),
                        "afval" to TestTenants.koppeling(diftarServer.url("/v1").toString(), auth = TenantKoppelingAuth(TenantKoppelingAuthType.GEEN)),
                    ),
                modules = mapOf("brp" to BrpConfiguratie()),
                gemeentecode = gemeentecode,
            )
        return AfvalService(
            brp = HaalCentraalBrpService(TestTenants.register(tenant), TestTenants.directory(tenant)),
            diftar = DiftarClient(TestTenants.register(tenant)),
            featureGate = gate,
            featureContextFactory = FeatureContextFactory(FeatureFlagProperties.Context()),
            tenantDirectory = TestTenants.directory(tenant),
            clock = Clock.fixed(Instant.parse("2026-06-15T10:00:00Z"), AMSTERDAM),
        )
    }

    /** Roept [aanroep] aan en eist [verwacht]; [aanroep] krijgt de tenantcontext van de testtenant. */
    private fun assertFout(
        verwacht: AfvalFout,
        aanroep: suspend () -> Any?,
    ): AfvalException {
        val fout = assertThrows<AfvalException> { TestTenants.metTenant { val _ = aanroep() } }
        assertThat(fout.fout).describedAs(fout.message).isEqualTo(verwacht)
        return fout
    }

    /** Voert [controle] uit voor de twee publieke functies van de service, elk met [authenticatie]. */
    private fun beideFuncties(
        authenticatie: PortalAuthentication,
        controle: (suspend () -> Any?) -> Unit,
    ) {
        controle { service.afvalVerbruik(authenticatie, 2026) }
        controle { service.belastingjaren(authenticatie) }
    }

    /** De paden en de query (naam naar waarde) van alle Diftar-verzoeken tot nu toe; mag vaker per test worden aangeroepen. */
    private fun diftarVerzoeken(): List<Pair<String, Map<String, String>>> {
        while (genomenVerzoeken.size < diftarServer.requestCount) {
            val verzoek = diftarServer.takeRequest()
            genomenVerzoeken.add(verzoek.requestUrl?.encodedPath.orEmpty() to query(verzoek))
        }
        return genomenVerzoeken.toList()
    }

    /** De `vanaf` en `totEnMet` van elk Diftar-verzoek tot nu toe. */
    private fun diftarPeriodes(): List<Pair<String?, String?>> = diftarVerzoeken().map { it.second["vanaf"] to it.second["totEnMet"] }

    private fun query(verzoek: RecordedRequest): Map<String, String> =
        verzoek.requestUrl?.query.orEmpty().split('&').filter { it.isNotEmpty() }.associate {
            it.substringBefore('=') to it.substringAfter('=', "")
        }

    private fun lediging(
        code: String,
        datumTijd: String,
    ) = """{"datumTijd":"$datumTijd","fractieCode":"$code","fractieOmschrijving":"GFT-afval","gewichtInKg":12.5}"""

    private fun storting(
        code: String,
        datumTijd: String,
    ) = """{"datumTijd":"$datumTijd","fractieCode":"$code","fractieOmschrijving":"GFT-afval","volumeInLiters":30}"""

    /** Een fout van de bron; de `detail` noemt persoonsgegevens die de service nooit mag doorgeven. */
    private fun fout(status: Int) =
        MockResponse()
            .setResponseCode(status)
            .addHeader("Content-Type", "application/problem+json")
            .setBody("""{"type":"about:blank","title":"Fout","status":$status,"detail":"Fout voor BSN 999994001 op 1234AB 12"}""")

    private fun json(
        status: Int,
        body: String,
    ) = MockResponse().setResponseCode(status).addHeader("Content-Type", "application/json").setBody(body)

    /** Het antwoord van de BRP op `/personen` met [verblijfplaatsen]; zonder argument is er geen persoon in het antwoord. */
    private fun personen(
        vararg verblijfplaatsen: String,
        gemeente: String? = GEMEENTE,
    ): MockResponse {
        val inschrijving = gemeente?.let { """, "gemeenteVanInschrijving": {"code": "$it", "omschrijving": "Gemeente"}""" }.orEmpty()
        return json(200, """{"type": "RaadpleegMetBurgerservicenummer", "personen": [${verblijfplaatsen.joinToString(",") { """{"verblijfplaats": $it$inschrijving}""" }}]}""")
    }

    /** De verblijfplaats van de testpersoon; [datumVan] en [verblijfsobject] zijn de invoeren waar de service op reageert. */
    private fun verblijfplaats(
        datumVan: String = DATUM_2015,
        verblijfsobject: String? = VERBLIJFSOBJECT,
        adres: String = ADRES,
    ): String {
        val objectIdentificatie = verblijfsobject?.let { """"adresseerbaarObjectIdentificatie": "$it", """ }.orEmpty()
        val aanvang = if (datumVan == "null") "" else """"datumVan": $datumVan, """
        return """{"type": "Adres", "functieAdres": {"code": "W", "omschrijving": "Woonadres"}, $objectIdentificatie$aanvang"verblijfadres": $adres}"""
    }

    private fun burger(
        inlogmiddel: Inlogmiddel,
        machtigingsbereikUuids: List<UUID>? = null,
    ) = authenticatie(Vertegenwoordigde.Burger(BSN), inlogmiddel, machtigingsbereikUuids)

    private fun authenticatie(
        vertegenwoordigde: Vertegenwoordigde,
        inlogmiddel: Inlogmiddel,
        machtigingsbereikUuids: List<UUID>? = null,
    ) = PortalAuthentication(
        Identiteit(
            Gebruiker("https://login.example/realms/bosrand", "c0ffee00-0000-4000-8000-000000000001", inlogmiddel, Betrouwbaarheidsniveau.SUBSTANTIEEL),
            vertegenwoordigde,
            machtigingsbereikUuids,
        ),
        emptyList(),
    )

    /** Een nep-feature-gate: altijd aan of uit, of met het [besluit] van de aanroeper; telt de evaluaties en onthoudt vlag en context. */
    private class NepGate(
        private val besluit: (EvaluationContext) -> Boolean,
    ) : FeatureGate {
        constructor(aan: Boolean) : this({ aan })

        var evaluaties: Int = 0
        var vlag: FeatureFlag? = null
        var context: EvaluationContext? = null

        override fun isEnabled(
            flag: FeatureFlag,
            context: EvaluationContext,
        ): Boolean {
            evaluaties++
            vlag = flag
            this.context = context
            return besluit(context)
        }
    }

    companion object {
        private val AMSTERDAM: ZoneId = ZoneId.of("Europe/Amsterdam")
        private const val BSN = "999994001"
        private const val GEMEENTE = "0518"
        private const val ANDERE_GEMEENTE = "0363"
        private const val VERBLIJFSOBJECT = "0518010000123456"
        private const val LEDIGINGEN = "/v1/ledigingen"
        private const val STORTINGEN = "/v1/stortingen"

        private const val DATUM_2015 = """{"type": "Datum", "datum": "2015-01-01"}"""
        private const val DATUM_2025_03_10 = """{"type": "Datum", "datum": "2025-03-10"}"""
        private const val JAAR_MAAND_MAART_2025 = """{"type": "JaarMaandDatum", "jaar": 2025, "maand": 3}"""
        private const val JAAR_2025 = """{"type": "JaarDatum", "jaar": 2025}"""
        private const val JAAR_2027 = """{"type": "JaarDatum", "jaar": 2027}"""
        private const val ONBEKEND = """{"type": "DatumOnbekend", "onbekend": true}"""

        /** Een datumTijd in 2026, midden in het belastingjaar van de meeste aanroepen. */
        private const val DATUM_TIJD_2026 = "2026-03-15T08:12:00+01:00"

        private const val ADRES =
            """{"officieleStraatnaam": "Marktstraat", "korteStraatnaam": "Marktstraat", "huisnummer": 12, "postcode": "1234AB", "woonplaats": "Bosrand"}"""
        private const val ADRES_MET_TOEVOEGING =
            """{"officieleStraatnaam": "Marktstraat", "korteStraatnaam": "Marktstraat", "huisnummer": 18, "huisletter": "A", "huisnummertoevoeging": "bis", "postcode": "1234AB", "woonplaats": "Bosrand"}"""

        /** Delen van het adres van de testpersoon die in geen enkele tekstweergave of melding mogen staan. */
        private val PERSONSGEGEVENS = listOf("1234AB", "Marktstraat", "Bosrand", BSN, VERBLIJFSOBJECT, "huisnummer")
    }
}