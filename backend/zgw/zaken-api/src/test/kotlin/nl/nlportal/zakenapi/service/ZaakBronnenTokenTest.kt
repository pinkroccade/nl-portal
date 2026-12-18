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

import nl.nlportal.zakenapi.domain.BronSleutel
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.test.JwtBuilder
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Base64
import java.util.UUID

/**
 * Het token van een koppeling blijft bij zijn eigen component (ZB-O2): elke ZGW-component van een bron (zaken, catalogi, documenten) is een
 * eigen koppeling met een eigen `client_id`, en geen aanvraag aan een component draagt het token van een andere. De zes servers hebben elk
 * een eigen `client_id`; de test leest per aanvraag de claim uit de `Authorization`-header.
 */
class ZaakBronnenTokenTest {
    private val typeA = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val zaakId = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000001")
    private val zaakDocumentId = "9d3c2f64-6a1b-4e7a-8c55-1f0b7a2d4e90"
    private val documentId = "5e2b1a77-3c4d-4f8e-9a10-2b3c4d5e6f70"
    private lateinit var opstelling: ZaakBronnenOpstelling
    private val aanvragen = mutableListOf<Pair<MockWebServer, RecordedRequest>>()

    @BeforeEach
    fun start() {
        opstelling = ZaakBronnenOpstelling()
        // Een server die alles antwoordt wat de bron nodig heeft, en elke aanvraag onthoudt.
        opstelling.alleServers().forEach { server ->
            server.dispatcher =
                object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        synchronized(aanvragen) { aanvragen += server to request }
                        return antwoord(server, request.requestUrl!!.encodedPath)
                    }
                }
        }
    }

    @AfterEach
    fun stop() = opstelling.close()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun antwoord(
        server: MockWebServer,
        pad: String,
    ): MockResponse =
        when {
            pad.endsWith("/rollen") -> {
                json("""{"count":1,"next":null,"previous":null,"results":[{"uuid":"$zaakId","zaak":"x"}]}""")
            }

            pad.endsWith("/zaken/api/v1/zaken/$zaakId") -> {
                json(zaakJson(server))
            }

            pad.endsWith("/_zoek") -> {
                val zaakUrl = "${opstelling.basis(server)}/zaken/api/v1/zaken/$zaakId"
                val catalogi = if (server == opstelling.lees) opstelling.catalogiLees else opstelling.catalogiHoofd
                json(
                    """{"count":1,"next":null,"previous":null,"results":[{"uuid":"$zaakId","url":"$zaakUrl","identificatie":"Z1","omschrijving":"o",""" +
                        """"zaaktype":"${opstelling.basis(catalogi)}/catalogi/api/v1/zaaktypen/$typeA","startdatum":"2026-01-01","einddatum":null,"status":null}]}""",
                )
            }

            pad.contains("/zaakinformatieobjecten/") -> {
                json("""{"uuid":"$zaakDocumentId","informatieobject":"${opstelling.basis(if (server == opstelling.hoofd) opstelling.documentenHoofd else opstelling.documentenLees)}/documenten/api/v1/enkelvoudiginformatieobjecten/$documentId","zaak":"${opstelling.basis(server)}/zaken/api/v1/zaken/$zaakId"}""")
            }

            pad.contains("/enkelvoudiginformatieobjecten/") -> {
                json(
                    """{"url":"${opstelling.basis(server)}$pad","identificatie":"D1","creatiedatum":"2026-01-01","titel":"t","formaat":"application/pdf",""" +
                        """"bestandsnaam":"t.pdf","bestandsomvang":1,"status":"definitief","vertrouwelijkheidaanduiding":"openbaar"}""",
                )
            }

            else -> {
                json("""{"identificatie":"x","omschrijving":"o","isEindstatus":false}""")
            }
        }

    private fun zaakJson(server: MockWebServer): String {
        val catalogi = if (server == opstelling.lees) opstelling.catalogiLees else opstelling.catalogiHoofd
        return """{"uuid":"$zaakId","url":"${opstelling.basis(server)}/zaken/api/v1/zaken/$zaakId","identificatie":"Z1","omschrijving":"o",""" +
            """"zaaktype":"${opstelling.basis(catalogi)}/catalogi/api/v1/zaaktypen/$typeA","startdatum":"2026-01-01","einddatum":null,"status":null}"""
    }

    private fun burger(): PortalAuthentication = JwtBuilder().vertegenwoordigdeBsn("123456782").buildAuthentication()

    private fun clientClaim(authorization: String?): String? {
        val payload = authorization!!.removePrefix("Bearer ").split(".")[1]
        return Regex(""""client_id":"([^"]+)"""").find(String(Base64.getUrlDecoder().decode(payload)))?.groupValues?.get(1)
    }

    @Test
    fun `elke aanvraag van de leesbron draagt alleen het token van de koppeling van de component waar ze aankomt`() =
        runTest {
            val bronnen = opstelling.bronnen()
            val lees = TestTenants.alsTenant(BOSRAND) { bronnen.bron(BronSleutel("lees")) }

            TestTenants.alsTenant(BOSRAND) {
                val zaak = lees.zaken(burger()).content.single()
                lees.zaaktype(zaak.zaaktype)
                lees.documentInhoud(zaakDocumentId, burger())
                // En de hoofdbron, zodat een token dat tussen bronnen lekt ook opvalt.
                val hoofd = bronnen.hoofdbron()
                hoofd.zaken(burger())
                hoofd.zaaktype("${opstelling.basis(opstelling.catalogiHoofd)}/catalogi/api/v1/zaaktypen/$typeA")
                hoofd.documentInhoud(zaakDocumentId, burger())
            }

            // Elke component van de leesbron is bereikt, anders bewijst de test niets over die component.
            opstelling.alleServers().forEach { server ->
                assertThat(aanvragen.filter { it.first == server }).describedAs("aanvragen aan ${opstelling.clientIds[server]}").isNotEmpty()
            }
            aanvragen.forEach { (server, aanvraag) ->
                assertThat(clientClaim(aanvraag.getHeader("Authorization")))
                    .describedAs("token bij ${aanvraag.path} op de server van ${opstelling.clientIds[server]}")
                    .isEqualTo(opstelling.clientIds[server])
            }
        }
}