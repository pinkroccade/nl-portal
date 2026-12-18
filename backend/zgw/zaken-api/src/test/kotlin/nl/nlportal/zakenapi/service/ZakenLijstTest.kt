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

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import kotlinx.coroutines.runBlocking
import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.zakenapi.domain.BronSleutel
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.zakenapi.domain.OntbrekendeBronReden
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.Locale
import java.util.UUID

/**
 * De samengestelde zakenlijst over twee bronnen (hoofdbron en leesbron): samenvoegen, deadlines en `ontbrekendeBronnen`. De tests
 * toetsen ZB-F1, ZB-F2, ZB-D1, ZB-D2 en ZB-M4 aan wat er naar elke bron gaat en wat de inwoner terugkrijgt.
 */
class ZakenLijstTest {
    private val typeA = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private lateinit var hoofd: MockWebServer
    private lateinit var lees: MockWebServer
    private lateinit var catalogi: MockWebServer
    private val logAppender = ListAppender<ILoggingEvent>()
    private val lijstLogger = LoggerFactory.getLogger(ZakenLijst::class.java) as Logger

    @BeforeEach
    fun start() {
        hoofd = MockWebServer().apply { start() }
        lees = MockWebServer().apply { start() }
        catalogi =
            MockWebServer().apply {
                start()
                // Elk zaaktype is bekend; een test die de catalogus laat falen vervangt dit.
                dispatcher =
                    object : Dispatcher() {
                        override fun dispatch(request: RecordedRequest) = MockResponse().setHeader("Content-Type", "application/json").setBody("""{"identificatie":"x","omschrijving":"o","isEindstatus":false}""")
                    }
            }
        logAppender.start()
        lijstLogger.level = Level.DEBUG
        lijstLogger.addAppender(logAppender)
    }

    @AfterEach
    fun stop() {
        lijstLogger.detachAppender(logAppender)
        listOf(hoofd, lees, catalogi).forEach { val _ = runCatching { it.shutdown() } }
    }

    private fun bedrijf(): PortalAuthentication = JwtBuilder().vertegenwoordigdeKvk("12345678").buildAuthentication()

    private fun basis(server: MockWebServer) = server.url("/").toString().trimEnd('/')

    private fun zaak(
        server: MockWebServer,
        nummer: Int,
        startdatum: String,
        identificatie: String = "Z$nummer",
    ): String {
        val uuid = UUID(0L, nummer.toLong())
        return """{"uuid":"$uuid","url":"${basis(server)}/zaken/api/v1/zaken/$uuid","identificatie":"$identificatie","omschrijving":"o",""" +
            """"zaaktype":"${basis(catalogi)}/catalogi/api/v1/zaaktypen/$typeA","startdatum":"$startdatum","einddatum":null,"status":null}"""
    }

    private fun pagina(
        totaal: Int = -1,
        next: String? = null,
        vararg zaken: String,
    ) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody("""{"count":${if (totaal < 0) zaken.size else totaal},"next":${next?.let { "\"$it\"" } ?: "null"},"previous":null,"results":[${zaken.joinToString(",")}]}""")

    private fun antwoordt(
        server: MockWebServer,
        code: Int,
        body: String = "",
    ) {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/problem+json").setBody(body)
            }
    }

    private fun lijst(
        bereik: Bereik = Bereik.Onbeperkt,
        tweedeBron: Boolean = true,
        leesDeadline: Duration? = null,
        maxPaginagrootte: Int? = null,
        maxAantal: Int? = null,
    ): ZakenLijst {
        val configuratie: ZakenConfiguratie =
            if (tweedeBron) {
                ZakenTestConfiguratie
                    .metBronnen(
                        ZakenTestConfiguratie.bron(label = "Zaken"),
                        ZakenTestConfiguratie.bron(sleutel = "lees", zaken = "zakenapi-lees", catalogi = "catalogiapi-lees", label = "Vergunningsysteem", deadline = leesDeadline),
                        hoofdbron = ZakenTestConfiguratie.HOOFDBRON,
                    ).copy(maxPaginagrootte = maxPaginagrootte, maxAantal = maxAantal)
            } else {
                ZakenTestConfiguratie.enkeleBron().copy(maxPaginagrootte = maxPaginagrootte, maxAantal = maxAantal)
            }
        val tenant =
            TestTenants.tenant(
                BOSRAND,
                koppelingen =
                    mapOf(
                        "zakenapi" to TestTenants.zgwKoppeling(basis(hoofd), "bosrand", "zaken-secret", oin = BOSRAND),
                        "catalogiapi" to TestTenants.zgwKoppeling(basis(catalogi), "bosrand", "catalogi-secret", oin = BOSRAND),
                        "zakenapi-lees" to TestTenants.zgwKoppeling(basis(lees), "bosrand", "zaken-secret", oin = BOSRAND),
                        "catalogiapi-lees" to TestTenants.zgwKoppeling(basis(catalogi), "bosrand", "catalogi-secret", oin = BOSRAND),
                    ),
                modules = mapOf(ZakenTenantConfiguratie.NAAM to configuratie),
            )
        val register = TestTenants.register(tenant)
        return ZakenLijst(
            ZaakBronnen(TestTenants.directory(tenant), register, CatalogiApiClient(register), mock<DocumentenApiService>(), mock<DocumentenApiClient>(), mock<ObjectenApiService>(), Machtigingsbereik { bereik }, CatalogusCache()),
        )
    }

    private suspend fun ZakenLijst.haal(
        page: Int = 1,
        pageSize: Int? = null,
        taal: Locale = Locale.forLanguageTag("nl"),
    ) = zaken(bedrijf(), ZaakVraag(page = page, pageSize = pageSize), taal)

    @Test
    fun `twee bronnen worden samengevoegd op startdatum aflopend en de pagina volgt uit de samenvoeging`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"), zaak(hoofd, 2, "2026-01-01"))))
            lees.enqueue(pagina(zaken = arrayOf(zaak(lees, 3, "2026-02-01"), zaak(lees, 4, "2025-12-01"))))

            val eerste = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 3) }

            assertThat(eerste.content.map { it.identificatie }).containsExactly("Z1", "Z3", "Z2")
            assertThat(eerste.content.map { it.bron?.waarde }).containsExactly("zaken", "lees", "zaken")
            assertThat(eerste.totalElements).isEqualTo(4)
            assertThat(eerste.ontbrekendeBronnen).isEmpty()
        }

    @Test
    fun `de tweede pagina geeft de rest en elke bron levert page maal pageSize`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"), zaak(hoofd, 2, "2026-01-01"))))
            lees.enqueue(pagina(zaken = arrayOf(zaak(lees, 3, "2026-02-01"), zaak(lees, 4, "2025-12-01"))))

            val tweede = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 2, pageSize = 2) }

            assertThat(tweede.content.map { it.identificatie }).containsExactly("Z2", "Z4")
            assertThat(tweede.number).isEqualTo(2)
            assertThat(tweede.size).isEqualTo(2)
        }

    @Test
    fun `gelijke startdatum geeft een vaste volgorde, ongeacht welke bron het eerst antwoordt`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 2, "2026-01-01", "B"), zaak(hoofd, 1, "2026-01-01", "A"))))
            lees.enqueue(pagina(zaken = arrayOf(zaak(lees, 3, "2026-01-01", "A"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            // Op identificatie, dan bronsleutel (lees voor zaken), dan uuid.
            assertThat(pagina.content.map { it.identificatie to it.bron?.waarde }).containsExactly("A" to "lees", "A" to "zaken", "B" to "zaken")
        }

    @Test
    fun `de bron krijgt geen pageSize, wel de ordering, en volgende pagina's tot er genoeg zijn`() =
        runBlocking {
            val volgende = "${basis(hoofd)}/zaken/api/v1/zaken/_zoek?page=2"
            hoofd.enqueue(pagina(totaal = 3, next = volgende, zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"), zaak(hoofd, 2, "2026-02-01"))))
            hoofd.enqueue(pagina(totaal = 3, zaken = arrayOf(zaak(hoofd, 3, "2026-01-01"))))
            lees.enqueue(pagina())

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 3) }

            assertThat(pagina.content).hasSize(3)
            val eerste = hoofd.takeRequest()
            val tweede = hoofd.takeRequest()
            assertThat(eerste.path).doesNotContain("pageSize")
            assertThat(eerste.body.readUtf8()).contains("\"ordering\":[\"-startdatum\"]")
            assertThat(tweede.path).contains("page=2").doesNotContain("pageSize")
        }

    @Test
    fun `een bron die genoeg heeft op de eerste pagina krijgt geen tweede aanvraag`() =
        runBlocking {
            hoofd.enqueue(pagina(totaal = 100, next = "${basis(hoofd)}/zaken/api/v1/zaken/_zoek?page=2", zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"), zaak(hoofd, 2, "2026-02-01"))))
            lees.enqueue(pagina())

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 2) }

            assertThat(hoofd.requestCount).isEqualTo(1)
            assertThat(pagina.totalElements).isEqualTo(100)
        }

    @Test
    fun `leesbron 500 geeft de zaken van de hoofdbron en een ontbrekende bron met label en referentie`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            antwoordt(lees, 500)

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            assertThat(pagina.content).hasSize(1)
            assertThat(pagina.totalElements).isEqualTo(1)
            assertThat(pagina.ontbrekendeBronnen).singleElement().satisfies({
                assertThat(it.bronlabel).isEqualTo("Vergunningsysteem")
                assertThat(it.correlatieId).isNotBlank()
                assertThat(it.reden).isEqualTo(OntbrekendeBronReden.NIET_BEREIKBAAR)
            })
        }

    @Test
    fun `het label volgt de taal van de aanvraag met nl als terugval`() =
        runBlocking {
            hoofd.enqueue(pagina())
            antwoordt(lees, 500)

            val engels = TestTenants.alsTenant(BOSRAND) { lijst().haal(taal = Locale.forLanguageTag("en")) }
            hoofd.enqueue(pagina())
            val duits = TestTenants.alsTenant(BOSRAND) { lijst().haal(taal = Locale.GERMAN) }

            assertThat(engels.ontbrekendeBronnen.single().bronlabel).isEqualTo("Vergunningsysteem (en)")
            assertThat(duits.ontbrekendeBronnen.single().bronlabel).isEqualTo("Vergunningsysteem")
        }

    @Test
    fun `leesbron 401 is een ontbrekende bron met reden GEWEIGERD en geen fout`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            antwoordt(lees, 401)

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            assertThat(pagina.content).hasSize(1)
            assertThat(pagina.ontbrekendeBronnen.single().reden).isEqualTo(OntbrekendeBronReden.GEWEIGERD)
        }

    @Test
    fun `een leesbron waarvan de catalogus faalt is een ontbrekende bron en laat de hoofdbron zien`() =
        runBlocking {
            val typeB = UUID.fromString("22222222-2222-4222-8222-222222222222")
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            lees.enqueue(pagina(zaken = arrayOf(zaak(lees, 2, "2026-03-02").replace("$typeA", "$typeB"))))
            catalogi.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest) =
                        if (request.path.orEmpty().contains("$typeB")) {
                            MockResponse().setResponseCode(500)
                        } else {
                            MockResponse().setHeader("Content-Type", "application/json").setBody("""{"identificatie":"x","omschrijving":"o","isEindstatus":false}""")
                        }
                }

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            assertThat(pagina.content.map { it.bron?.waarde }).containsExactly("zaken")
            assertThat(pagina.ontbrekendeBronnen.single().bronlabel).isEqualTo("Vergunningsysteem")
        }

    @Test
    fun `een lege lijst met een falende bron heeft een lege content en een ontbrekende bron`() =
        runBlocking {
            hoofd.enqueue(pagina())
            antwoordt(lees, 500)

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            assertThat(pagina.content).isEmpty()
            assertThat(pagina.ontbrekendeBronnen).hasSize(1)
        }

    @Test
    fun `een falende hoofdbron laat de leesbron zien`() =
        runBlocking {
            antwoordt(hoofd, 503)
            lees.enqueue(pagina(zaken = arrayOf(zaak(lees, 1, "2026-03-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            assertThat(pagina.content.single().bron).isEqualTo(BronSleutel("lees"))
            assertThat(pagina.ontbrekendeBronnen.single().bronlabel).isEqualTo("Zaken")
        }

    @Test
    fun `beide bronnen falen is de koppelingsfout met correlatieId`() =
        runBlocking {
            antwoordt(hoofd, 500)
            antwoordt(lees, 500)

            val fout = TestTenants.alsTenant(BOSRAND) { assertThrows<KoppelingException> { lijst().haal() } }

            assertThat(fout.correlatieId).isNotBlank()
        }

    @Test
    fun `een enkele bron die faalt is de koppelingsfout`() =
        runBlocking {
            antwoordt(hoofd, 500)

            TestTenants.alsTenant(BOSRAND) { assertThrows<KoppelingException> { lijst(tweedeBron = false).haal() } }
        }

    @Test
    fun `een enkele bron geeft een pagina zonder ontbrekende bronnen`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false).haal() }

            assertThat(pagina.content).hasSize(1)
            assertThat(pagina.ontbrekendeBronnen).isEmpty()
        }

    @Test
    fun `een 404 met een BSN in het detail komt nergens in de ontbrekende bron of de log`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            antwoordt(lees, 404, """{"type":"x","title":"Niet gevonden","status":404,"detail":"BSN 999993653 niet gevonden bij ${basis(lees)}/zaken/api/v1/zaken/${UUID(0, 9)}"}""")

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            val ontbrekend = pagina.ontbrekendeBronnen.single()
            assertThat(ontbrekend.toString()).doesNotContain("999993653").doesNotContain("/zaken/api")
            val logregels = logAppender.list.joinToString("\n") { it.formattedMessage }
            assertThat(logregels).contains("lees").contains(ontbrekend.correlatieId)
            assertThat(logregels).doesNotContain("999993653").doesNotContain("/zaken/api").doesNotContain("12345678")
        }

    @Test
    fun `een geslaagde bevraging logt alleen de bronsleutel en geen zaak-URL of BSN`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            lees.enqueue(pagina())

            TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            val logregels = logAppender.list.joinToString("\n") { it.formattedMessage }
            assertThat(logregels).contains("'zaken'").doesNotContain("/zaken/api").doesNotContain("12345678")
        }

    @Test
    fun `een leesbron die na de deadline antwoordt is een trage bron en de lijst wacht niet`() {
        hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
        lees.enqueue(pagina(zaken = arrayOf(zaak(lees, 2, "2026-03-02"))).setHeadersDelay(3, java.util.concurrent.TimeUnit.SECONDS))

        val begin = System.nanoTime()
        val pagina = runBlocking { TestTenants.alsTenant(BOSRAND) { lijst(leesDeadline = Duration.ofMillis(400)).haal() } }
        val duur = Duration.ofNanos(System.nanoTime() - begin)

        assertThat(duur).isLessThan(Duration.ofMillis(2500))
        assertThat(pagina.content.map { it.bron?.waarde }).containsExactly("zaken")
        assertThat(pagina.ontbrekendeBronnen.single().reden).isEqualTo(OntbrekendeBronReden.TE_TRAAG)
    }

    @Test
    fun `een te grote pageSize geeft de bekende fout zonder aanvraag bij welke bron ook`() =
        runBlocking {
            val fout = TestTenants.alsTenant(BOSRAND) { assertThrows<ZakenException> { lijst().haal(pageSize = 1000) } }

            assertThat(fout.fout).isEqualTo(ZakenFout.PAGINERING_ONGELDIG)
            assertThat(hoofd.requestCount + lees.requestCount + catalogi.requestCount).isZero()
        }

    @Test
    fun `een ongeldige pagina of paginagrootte geeft dezelfde fout zonder aanvraag`() =
        runBlocking {
            TestTenants.alsTenant(BOSRAND) {
                val l = lijst()
                listOf(1000 to 1000, 0 to 10, -1 to 10, 1 to 0, 1 to -5).forEach { (pagina, grootte) ->
                    assertThrows<ZakenException> { l.haal(page = pagina, pageSize = grootte) }
                }
                // De grens zelf is toegestaan.
                hoofd.enqueue(pagina())
                lees.enqueue(pagina())
                assertThat(l.haal(page = 10, pageSize = 50).content).isEmpty()
            }
        }

    @Test
    fun `een bron zonder zaaktypen in het bereik wordt niet aangeroepen en is geen ontbrekende bron`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            val bereik = Bereik.Beperkt(zaaktypen = setOf(typeA))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(bereik).haal() }

            assertThat(lees.requestCount).isZero()
            assertThat(pagina.content).hasSize(1)
            assertThat(pagina.ontbrekendeBronnen).isEmpty()
        }

    @Test
    fun `een bron met meer pagina's dan de grens is een ontbrekende bron met reden TE_GROOT`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            lees.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest) = pagina(totaal = 1000000, next = "${basis(lees)}/zaken/api/v1/zaken/_zoek?page=2")
                }
            // Elke pagina is leeg terwijl er meer zouden komen: nooit genoeg items, dus de pager stopt bij zijn grens.

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal() }

            assertThat(pagina.ontbrekendeBronnen.single().reden).isEqualTo(OntbrekendeBronReden.TE_GROOT)
            assertThat(pagina.content).hasSize(1)
        }

    private fun volgendeVan(server: MockWebServer) = "${basis(server)}/zaken/api/v1/zaken/_zoek?page=2"

    @Test
    fun `een bron die ordering negeert en meer zaken heeft dan gevraagd is een ontbrekende bron met reden TE_GROOT`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            // Oplopend terwijl aflopend gevraagd is, en de bron heeft er 10: de eerste twee zijn niet de nieuwste twee.
            lees.enqueue(pagina(totaal = 10, next = volgendeVan(lees), zaken = arrayOf(zaak(lees, 2, "2026-01-01"), zaak(lees, 3, "2026-02-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 2) }

            assertThat(pagina.content.map { it.bron?.waarde }).containsExactly("zaken")
            assertThat(pagina.totalElements).isEqualTo(1)
            assertThat(pagina.ontbrekendeBronnen).singleElement().satisfies({
                assertThat(it.bronlabel).isEqualTo("Vergunningsysteem")
                assertThat(it.reden).isEqualTo(OntbrekendeBronReden.TE_GROOT)
                assertThat(it.correlatieId).isNotBlank()
            })
        }

    @Test
    fun `een bron die ordering negeert maar alle zaken binnen de selectie heeft is geen ontbrekende bron en wordt hier gesorteerd`() =
        runBlocking {
            hoofd.enqueue(pagina())
            lees.enqueue(pagina(zaken = arrayOf(zaak(lees, 2, "2026-01-01"), zaak(lees, 3, "2026-02-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 5) }

            assertThat(pagina.content.map { it.identificatie }).containsExactly("Z3", "Z2")
            assertThat(pagina.ontbrekendeBronnen).isEmpty()
        }

    @Test
    fun `een bron die ordering pas tussen twee pagina's van de bron schendt is ook een ontbrekende bron`() =
        runBlocking {
            hoofd.enqueue(pagina(zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"))))
            lees.enqueue(pagina(totaal = 10, next = volgendeVan(lees), zaken = arrayOf(zaak(lees, 2, "2026-02-01"))))
            lees.enqueue(pagina(totaal = 10, next = volgendeVan(lees), zaken = arrayOf(zaak(lees, 3, "2026-05-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 2) }

            assertThat(pagina.ontbrekendeBronnen.single().reden).isEqualTo(OntbrekendeBronReden.TE_GROOT)
            assertThat(pagina.content.map { it.bron?.waarde }).containsExactly("zaken")
        }

    @Test
    fun `als elke bron ordering negeert is het een lege pagina met ontbrekende bronnen en geen fout`() =
        runBlocking {
            hoofd.enqueue(pagina(totaal = 10, next = volgendeVan(hoofd), zaken = arrayOf(zaak(hoofd, 1, "2026-01-01"), zaak(hoofd, 2, "2026-02-01"))))
            lees.enqueue(pagina(totaal = 10, next = volgendeVan(lees), zaken = arrayOf(zaak(lees, 3, "2026-01-01"), zaak(lees, 4, "2026-02-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 2) }

            assertThat(pagina.content).isEmpty()
            assertThat(pagina.ontbrekendeBronnen).hasSize(2).allSatisfy({ assertThat(it.reden).isEqualTo(OntbrekendeBronReden.TE_GROOT) })
        }

    @Test
    fun `de logregel van een bron die ordering negeert noemt alleen sleutel en referentie`() =
        runBlocking {
            hoofd.enqueue(pagina())
            lees.enqueue(pagina(totaal = 10, next = volgendeVan(lees), zaken = arrayOf(zaak(lees, 2, "2026-01-01"), zaak(lees, 3, "2026-02-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 2) }

            val logregels = logAppender.list.joinToString("\n") { it.formattedMessage }
            assertThat(logregels).contains("'lees'").contains("volgorde").contains(pagina.ontbrekendeBronnen.single().correlatieId)
            assertThat(logregels).doesNotContain("/zaken/api").doesNotContain("12345678")
        }

    @Test
    fun `de limieten volgen de tenantconfiguratie en vallen terug op 50 en 500`() =
        runBlocking {
            TestTenants.alsTenant(BOSRAND) {
                // Zonder configuratie: 50 per pagina.
                assertThrows<ZakenException> { lijst().haal(page = 1, pageSize = 51) }
                // Strenger ingesteld: 10 per pagina en 30 in totaal.
                val streng = lijst(maxPaginagrootte = 10, maxAantal = 30)
                assertThrows<ZakenException> { streng.haal(page = 1, pageSize = 11) }
                hoofd.enqueue(pagina())
                lees.enqueue(pagina())
                assertThat(streng.haal(page = 3, pageSize = 10).content).isEmpty()
                // Ruimer ingesteld: 100 per pagina is nu toegestaan.
                hoofd.enqueue(pagina())
                lees.enqueue(pagina())
                assertThat(lijst(maxPaginagrootte = 100, maxAantal = 100).haal(page = 1, pageSize = 100).content).isEmpty()
            }
        }

    @Test
    fun `totalElements is een bovengrens en wat het bereikfilter op ongelezen pagina's weghaalt telt nog mee`() =
        runBlocking {
            // De bron kent 100 zaken en de eerste pagina is genoeg voor de selectie: hoeveel van de rest in het bereik valt, is onbekend.
            hoofd.enqueue(pagina(totaal = 100, next = volgendeVan(hoofd), zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"), zaak(hoofd, 2, "2026-02-01"))))
            lees.enqueue(pagina())

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst().haal(page = 1, pageSize = 2) }

            assertThat(pagina.totalElements).isEqualTo(100)
            assertThat(pagina.content).hasSize(2)
        }

    @Test
    fun `page maal pageSize boven maxAantal is geen fout maar een melding dat er meer zaken zijn dan we kunnen tonen`() =
        runBlocking {
            // Alleen een hoofdbron; de bron heeft 10 zaken, de tenant laat er 3 zien. Pagina 2 van 2 begint op zaak 3 en loopt over de grens.
            hoofd.enqueue(pagina(totaal = 10, next = volgendeVan(hoofd), zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"), zaak(hoofd, 2, "2026-02-01"), zaak(hoofd, 3, "2026-01-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false, maxAantal = 3).haal(page = 2, pageSize = 2) }

            assertThat(pagina.content.map { it.identificatie }).containsExactly("Z3")
            assertThat(pagina.afgekapt).isTrue()
            assertThat(pagina.totalElements).isEqualTo(3)
            assertThat(pagina.ontbrekendeBronnen).isEmpty()
        }

    @Test
    fun `een pagina volledig voorbij maxAantal geeft zonder aanvraag een lege pagina met de melding`() =
        runBlocking {
            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false, maxAantal = 2).haal(page = 2, pageSize = 2) }

            assertThat(pagina.content).isEmpty()
            assertThat(pagina.afgekapt).isTrue()
            assertThat(pagina.totalElements).isEqualTo(2)
            assertThat(hoofd.requestCount + lees.requestCount + catalogi.requestCount).isZero()
            // Een absurd paginanummer loopt niet over in een Int en vraagt ook geen bron.
            assertThat(TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false).haal(page = Int.MAX_VALUE, pageSize = 50) }.afgekapt).isTrue()
            assertThat(hoofd.requestCount).isZero()
        }

    @Test
    fun `een bron met meer zaken dan maxAantal geeft ook op de eerste pagina de melding en een totaal dat niet boven maxAantal komt`() =
        runBlocking {
            hoofd.enqueue(pagina(totaal = 700, next = volgendeVan(hoofd), zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"), zaak(hoofd, 2, "2026-02-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false, maxAantal = 500).haal(page = 1, pageSize = 2) }

            assertThat(pagina.afgekapt).isTrue()
            assertThat(pagina.totalElements).isEqualTo(500)
        }

    @Test
    fun `een bron die alles binnen het budget gaf is volledig en geeft geen melding, ook zonder count en met een genegeerde volgorde`() =
        runBlocking {
            hoofd.enqueue(pagina(totaal = 0, zaken = arrayOf(zaak(hoofd, 1, "2026-01-01"), zaak(hoofd, 2, "2026-03-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false).haal(page = 1, pageSize = 5) }

            assertThat(pagina.content.map { it.identificatie }).containsExactly("Z2", "Z1")
            assertThat(pagina.afgekapt).isFalse()
            assertThat(pagina.ontbrekendeBronnen).isEmpty()
            assertThat(pagina.totalElements).isEqualTo(2)
        }

    @Test
    fun `een vol budget zonder bruikbare count en met een aflopende volgorde meldt dat de lijst mogelijk onvolledig is`() =
        runBlocking {
            hoofd.enqueue(pagina(totaal = 0, next = volgendeVan(hoofd), zaken = arrayOf(zaak(hoofd, 1, "2026-03-01"), zaak(hoofd, 2, "2026-02-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false).haal(page = 1, pageSize = 2) }

            assertThat(pagina.content).hasSize(2)
            assertThat(pagina.afgekapt).isTrue()
            assertThat(pagina.ontbrekendeBronnen).isEmpty()
        }

    @Test
    fun `een vol budget zonder bruikbare count en met een niet-aflopende volgorde is een ontbrekende bron, ook als de bron next of count weglaat`() =
        runBlocking {
            hoofd.enqueue(pagina(totaal = 0, next = volgendeVan(hoofd), zaken = arrayOf(zaak(hoofd, 1, "2026-01-01"), zaak(hoofd, 2, "2026-02-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false).haal(page = 1, pageSize = 2) }

            assertThat(pagina.content).isEmpty()
            assertThat(pagina.ontbrekendeBronnen.single().reden).isEqualTo(OntbrekendeBronReden.TE_GROOT)
        }

    @Test
    fun `een vol budget waarvan count gelijk is aan het gelezen aantal is volledig`() =
        runBlocking {
            hoofd.enqueue(pagina(totaal = 2, zaken = arrayOf(zaak(hoofd, 1, "2026-01-01"), zaak(hoofd, 2, "2026-02-01"))))

            val pagina = TestTenants.alsTenant(BOSRAND) { lijst(tweedeBron = false).haal(page = 1, pageSize = 2) }

            assertThat(pagina.content.map { it.identificatie }).containsExactly("Z2", "Z1")
            assertThat(pagina.afgekapt).isFalse()
            assertThat(pagina.ontbrekendeBronnen).isEmpty()
        }
}