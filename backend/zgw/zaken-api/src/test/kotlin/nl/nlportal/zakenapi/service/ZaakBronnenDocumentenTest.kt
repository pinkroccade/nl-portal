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
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.util.ModuleNotConfiguredException
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.test.JwtBuilder
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

/**
 * De download van een document van een leesbron (ZB-Z7): de documenten-URL moet onder de documentenkoppeling van die bron vallen, het
 * document moet binnen de witlijsten van de tenant liggen, en de bron moet de zaak aan de inwoner geven. Het laatste geldt alleen voor
 * zover de bron het rolfilter toepast: de test bewijst dat wij het vragen en een leeg antwoord weigeren, niet dat de bron filtert.
 */
class ZaakBronnenDocumentenTest {
    private val zaakId = UUID.fromString("a1b2c3d4-0000-4000-8000-000000000001")
    private val zaakDocumentId = "9d3c2f64-6a1b-4e7a-8c55-1f0b7a2d4e90"
    private val documentId = "5e2b1a77-3c4d-4f8e-9a10-2b3c4d5e6f70"
    private lateinit var opstelling: ZaakBronnenOpstelling

    @BeforeEach
    fun start() {
        opstelling = ZaakBronnenOpstelling()
    }

    @AfterEach
    fun stop() = opstelling.close()

    private fun burger(): PortalAuthentication = JwtBuilder().vertegenwoordigdeBsn("123456782").buildAuthentication()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun documentJson(
        basis: String,
        status: String = "definitief",
        vertrouwelijkheid: String = "openbaar",
    ) = json(
        """{"url":"$basis/documenten/api/v1/enkelvoudiginformatieobjecten/$documentId","identificatie":"D1","creatiedatum":"2026-01-01","titel":"t",""" +
            """"formaat":"application/pdf","bestandsnaam":"t.pdf","bestandsomvang":1,"status":"$status","vertrouwelijkheidaanduiding":"$vertrouwelijkheid"}""",
    )

    /** De leesbron kent het zaakdocument, en geeft de zaak aan de inwoner (`zaakGevonden`) of niet. */
    private fun leesbron(
        informatieobjectUrl: String,
        zaakGevonden: Boolean = true,
    ) {
        opstelling.lees.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val pad = request.requestUrl!!.encodedPath
                    val zaakUrl = "${opstelling.basis(opstelling.lees)}/zaken/api/v1/zaken/$zaakId"
                    return when {
                        pad.contains("/zaakinformatieobjecten/") -> {
                            json("""{"uuid":"$zaakDocumentId","informatieobject":"$informatieobjectUrl","zaak":"$zaakUrl"}""")
                        }

                        pad.endsWith("/_zoek") && zaakGevonden -> {
                            json(
                                """{"count":1,"next":null,"previous":null,"results":[{"uuid":"$zaakId","url":"$zaakUrl","identificatie":"Z1","omschrijving":"o",""" +
                                    """"zaaktype":"${opstelling.basis(opstelling.catalogiLees)}/catalogi/api/v1/zaaktypen/496f51fd-ccdb-406e-805a-e7602ae78a2b",""" +
                                    """"startdatum":"2026-01-01","einddatum":null,"status":null}]}""",
                            )
                        }

                        pad.endsWith("/_zoek") -> {
                            json("""{"count":0,"next":null,"previous":null,"results":[]}""")
                        }

                        else -> {
                            MockResponse().setResponseCode(404)
                        }
                    }
                }
            }
    }

    private fun documentUrlLees() = "${opstelling.basis(opstelling.documentenLees)}/documenten/api/v1/enkelvoudiginformatieobjecten/$documentId"

    @Test
    fun `een document dat voldoet geeft metadata en een stroom, als vergelijking voor de weigeringen hieronder`() =
        runTest {
            leesbron(documentUrlLees())
            opstelling.documentenLees.enqueue(documentJson(opstelling.basis(opstelling.documentenLees)))

            val (document, inhoud) = TestTenants.alsTenant(BOSRAND) { opstelling.bronnen().bron(BronSleutel("lees")).documentInhoud(zaakDocumentId, burger()) }

            assertThat(document).isNotNull()
            assertThat(inhoud).isNotNull()
            assertThat(opstelling.documentenLees.takeRequest().path).endsWith("/enkelvoudiginformatieobjecten/$documentId")
        }

    @Test
    fun `een documenten-URL op een andere host dan de documentenkoppeling van de leesbron wordt geweigerd zonder aanroep`() =
        runTest {
            leesbron("http://aanvaller.example/documenten/api/v1/enkelvoudiginformatieobjecten/$documentId")

            TestTenants.alsTenant(BOSRAND) {
                assertThrows<ModuleNotConfiguredException> { opstelling.bronnen().bron(BronSleutel("lees")).documentInhoud(zaakDocumentId, burger()) }
            }

            assertThat(opstelling.documentenLees.requestCount).isZero()
            assertThat(opstelling.documentenHoofd.requestCount).isZero()
        }

    @Test
    fun `een documenten-URL op de documentenkoppeling van de hoofdbron geldt niet voor de leesbron`() =
        runTest {
            leesbron("${opstelling.basis(opstelling.documentenHoofd)}/documenten/api/v1/enkelvoudiginformatieobjecten/$documentId")

            TestTenants.alsTenant(BOSRAND) {
                assertThrows<ModuleNotConfiguredException> { opstelling.bronnen().bron(BronSleutel("lees")).documentInhoud(zaakDocumentId, burger()) }
            }

            assertThat(opstelling.documentenHoofd.requestCount).isZero()
        }

    @Test
    fun `een document buiten de witlijsten van de tenant geeft geen inhoud en de inhoud wordt niet opgehaald`() =
        runTest {
            leesbron(documentUrlLees())
            val basis = opstelling.basis(opstelling.documentenLees)
            listOf("in_bewerking" to "openbaar", "definitief" to "geheim").forEach { (status, vertrouwelijkheid) ->
                opstelling.documentenLees.enqueue(documentJson(basis, status, vertrouwelijkheid))

                val uitkomst = TestTenants.alsTenant(BOSRAND) { opstelling.bronnen().bron(BronSleutel("lees")).documentInhoud(zaakDocumentId, burger()) }

                assertThat(uitkomst).isEqualTo(null to null)
            }

            // Alleen de metadata is opgehaald, nooit /download.
            assertThat(opstelling.documentenLees.requestCount).isEqualTo(2)
            repeat(2) { assertThat(opstelling.documentenLees.takeRequest().path).doesNotContain("/download") }
        }

    @Test
    fun `een inwoner zonder rol op de zaak van de leesbron krijgt geen document en de documentenkoppeling wordt niet aangeroepen`() =
        runTest {
            leesbron(documentUrlLees(), zaakGevonden = false)

            TestTenants.alsTenant(BOSRAND) {
                assertThrows<GeenToegangException> { opstelling.bronnen().bron(BronSleutel("lees")).documentInhoud(zaakDocumentId, burger()) }
            }

            assertThat(opstelling.documentenLees.requestCount).isZero()
            // Wij vragen de bron om het rolfilter; of de bron het toepast is aan de bron.
            val zoek = generateSequence { opstelling.lees.takeRequest(0, java.util.concurrent.TimeUnit.MILLISECONDS) }.first { it.path!!.endsWith("/_zoek") }
            assertThat(zoek.body.readUtf8()).contains("123456782").contains("initiator")
        }
}