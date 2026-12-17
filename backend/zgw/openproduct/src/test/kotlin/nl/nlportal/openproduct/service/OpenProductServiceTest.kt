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
package nl.nlportal.openproduct.service

import kotlinx.coroutines.test.runTest
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.documentenapi.service.DocumentenApiService
import kotlinx.coroutines.reactor.ReactorContext
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.koppeling.KoppelingProblem
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.openproduct.openProductGeheimen
import nl.nlportal.openproduct.openProductTestTenant
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.client.domain.OpenProductUrl
import nl.nlportal.zakenapi.domain.Zaak
import nl.nlportal.zakenapi.service.ZaakBron
import nl.nlportal.zakenapi.service.ZaakBronnen
import kotlinx.coroutines.runBlocking
import nl.nlportal.zgw.taak.service.TaakService
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.util.UUID
import kotlin.test.assertFailsWith

/**
 * Covers the failure-policy categories from ADR 0003: get-by-id (only an upstream 404 becomes
 * null, everything else propagates), list (always propagates), and loop/enrichment (one failing
 * item is logged and skipped, the rest of the list survives).
 */
class OpenProductServiceTest {
    @Mock
    private lateinit var documentenApiService: DocumentenApiService

    @Mock
    private lateinit var taakService: TaakService

    @Mock
    private lateinit var zaakBronnen: ZaakBronnen

    @Mock
    private lateinit var hoofdbron: ZaakBron

    private lateinit var mockServer: MockWebServer
    private lateinit var openProductTypeClient: OpenProductTypeClient
    private lateinit var openProductService: OpenProductService

    @BeforeEach
    fun setUp() {
        MockitoAnnotations.openMocks(this)
        runBlocking { whenever(zaakBronnen.hoofdbron()).thenReturn(hoofdbron) }

        mockServer = MockWebServer()
        mockServer.start()
        val host = "http://${mockServer.hostName}:${mockServer.port}"
        val tenant = openProductTestTenant(host)
        val register = TestTenants.register(tenant, geheimen = openProductGeheimen(tenant))

        openProductTypeClient = OpenProductTypeClient(register)
        val openProductClient = OpenProductClient(register)

        openProductService =
            OpenProductService(
                openProductClient = openProductClient,
                openProductTypeClient = openProductTypeClient,
                zaakBronnen = zaakBronnen,
                machtigingsbereik = Machtigingsbereik { Bereik.Onbeperkt },
                documentenApiService = documentenApiService,
                taakService = taakService,
            )
    }

    @AfterEach
    fun tearDown() {
        mockServer.shutdown()
    }

    // --- voorbeeld van zaken (getThemaZaken met pageSize) ---

    private fun zaak(
        nummer: Int,
        startdatum: String,
    ) = Zaak(
        uuid = UUID(0L, nummer.toLong()),
        url = "https://zaken.example/zaken/$nummer",
        identificatie = "Z$nummer",
        omschrijving = "o",
        zaaktype = "https://catalogi.example/zaaktypen/1",
        startdatum = LocalDate.parse(startdatum),
        einddatum = null,
        status = null,
    )

    @Test
    fun `een voorbeeld van zaken is de nieuwste eerst en niet de eerste die de bron gaf`() {
        val alle = listOf(zaak(1, "2025-01-01"), zaak(2, "2026-03-01"), zaak(3, "2024-01-01"), zaak(4, "2026-02-01"))

        assertEquals(listOf("Z2", "Z4"), alle.voorbeeldNieuwsteEerst(2).map { it.identificatie })
        assertEquals(listOf("Z2", "Z4", "Z1", "Z3"), alle.voorbeeldNieuwsteEerst(null).map { it.identificatie })
    }

    // --- get-by-id category (e.g. getProductType) ---

    @Test
    fun `getProductType - upstream 404 becomes null`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            mockServer.enqueue(MockResponse().setResponseCode(404))

            val result = openProductService.getProductType(UUID.randomUUID())

            assertNull(result)
        }

    @Test
    fun `getProductType - upstream 500 propagates instead of being swallowed to null`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            // red, pre-ADR-0003: this used to be caught by a blanket catch(Exception) and logged
            // away to null, indistinguishable from a legitimate "not found".
            mockServer.enqueue(MockResponse().setResponseCode(500))

            assertFailsWith<KoppelingException> {
                openProductService.getProductType(UUID.randomUUID())
            }
        }

    // --- list category (e.g. getActies) ---

    @Test
    fun `getActies - upstream failure propagates instead of a silent empty page`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            // red, pre-ADR-0003: this used to be caught by a blanket catch(Exception) and logged
            // away to an empty ResultPage, indistinguishable from "no acties configured".
            mockServer.enqueue(MockResponse().setResponseCode(500))

            assertFailsWith<KoppelingException> {
                openProductService.getActies(pageNumber = 1, pageSize = 10)
            }
        }

    // --- loop/enrichment category (e.g. getProductZaken) ---

    @Test
    fun `getProductZaken - a failing zaak is skipped, the rest of the list survives`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            val authentication = JwtBuilder().vertegenwoordigdeBsn("123456789").buildAuthentication()
            val okZaakId = UUID.randomUUID()
            val brokenZaakId = UUID.randomUUID()
            val zaak =
                Zaak(
                    uuid = okZaakId,
                    url = "http://localhost/zaken/$okZaakId",
                    identificatie = "ZAAK-1",
                    omschrijving = "test",
                    zaaktype = "http://localhost/zaaktype",
                    startdatum = LocalDate.now(),
                    einddatum = null,
                    status = null,
                )

            whenever(hoofdbron.zaak(uuid = eq(okZaakId), authentication = any())).thenReturn(zaak)
            whenever(hoofdbron.zaak(uuid = eq(brokenZaakId), authentication = any()))
                .thenThrow(bronStoring())

            val result =
                openProductService.getProductZaken(
                    authentication = authentication,
                    zaken =
                        listOf(
                            OpenProductUrl(url = "http://localhost/zaken/$brokenZaakId"),
                            OpenProductUrl(url = "http://localhost/zaken/$okZaakId"),
                        ),
                )

            assertEquals(listOf(zaak), result)
        }

    @Test
    fun `getProductZaken - an error that is not a source failure propagates`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            val authentication = JwtBuilder().vertegenwoordigdeBsn("123456789").buildAuthentication()
            val zaakId = UUID.randomUUID()
            whenever(hoofdbron.zaak(uuid = eq(zaakId), authentication = any()))
                .thenThrow(IllegalStateException("programmeerfout"))

            assertFailsWith<IllegalStateException> {
                openProductService.getProductZaken(
                    authentication = authentication,
                    zaken = listOf(OpenProductUrl(url = "http://localhost/zaken/$zaakId")),
                )
            }
        }

    private fun bronStoring() =
        KoppelingException(
            koppeling = "zaken-api",
            soort = KoppelingFoutsoort.NETWERK,
            problem = KoppelingProblem(title = "De bron is niet bereikbaar", status = 502),
        )
}