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

import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.openproduct.client.domain.OpenProductActie
import nl.nlportal.openproduct.client.domain.OpenProductProduct
import nl.nlportal.openproduct.client.domain.ResultPage
import nl.nlportal.openproduct.tenant.OpenProductConfiguratie
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.portal.authentication.test.JwtBuilder
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.Answers
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

/**
 * Onder welke identificatie een prefill wordt vastgelegd (het BSN van een burger, het KvK-nummer van een bedrijf) en dat een
 * formulier-URL alleen naar een host uit `formulierHosts` van de tenant gaat.
 */
class OpenProductPrefillServiceTest {
    private lateinit var mockServer: MockWebServer
    private lateinit var service: OpenProductPrefillService
    private lateinit var product: OpenProductProduct

    @BeforeEach
    fun setUp() {
        mockServer = MockWebServer()
        mockServer.start()
        product = mock<OpenProductProduct>(defaultAnswer = Answers.RETURNS_DEEP_STUBS)
        service = service("https://formulier.example.nl/aanvragen")
    }

    @AfterEach
    fun tearDown() {
        mockServer.shutdown()
    }

    /** De service voor een tenant met `formulierHosts` `formulier.example.nl` en een actie met [formulierUrl]. */
    private fun service(
        formulierUrl: String,
        omgevingstype: Omgevingstype = Omgevingstype.TEST,
    ): OpenProductPrefillService {
        val actie = OpenProductActie(uuid = UUID.randomUUID(), naam = "aanvragen", url = formulierUrl)
        val openProductService = mock<OpenProductService>()
        runTest(ReactorContext(TestTenants.tenantContext())) {
            whenever(openProductService.getProduct(any(), eq(PRODUCT_ID))).thenReturn(product)
            whenever(openProductService.getActies(any(), any(), any())).thenReturn(ResultPage(count = 1, results = listOf(actie)))
        }
        val configuratie = OpenProductConfiguratie(formulierHosts = listOf("formulier.example.nl"), prefillObjectTypeUrl = "https://objecttypes.example.nl/prefill")
        val tenant = TestTenants.tenant(modules = mapOf("openproduct" to configuratie)).copy(omgevingstype = omgevingstype)
        return OpenProductPrefillService(
            ObjectsApiClient(TestTenants.register(TestTenants.tenant(koppelingen = mapOf("objectenapi" to TestTenants.koppeling(mockServer.url("/").toString().trimEnd('/')))))),
            openProductService,
            TestTenants.directory(tenant),
        )
    }

    @Test
    fun `a prefill for a bedrijf is stored under the KvK number`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            val identificatie = prefillIdentificatie(JwtBuilder().vertegenwoordigdeKvk("12345678").buildAuthentication())

            assertEquals("kvk", identificatie["type"].asString())
            assertEquals("12345678", identificatie["value"].asString())
        }

    @Test
    fun `a prefill for a burger is stored under the BSN`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            val identificatie = prefillIdentificatie(JwtBuilder().vertegenwoordigdeBsn("123456782").buildAuthentication())

            assertEquals("bsn", identificatie["type"].asString())
            assertEquals("123456782", identificatie["value"].asString())
        }

    @Test
    fun `een formulier-URL naar een host uit het tenantbestand komt bij de frontend`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            enqueueObject()

            val response = service.prefill(burger(), PRODUCT_ID, "aanvragen")

            assertEquals("https://formulier.example.nl/aanvragen", response.formulierUrl)
        }

    @Test
    fun `een formulier-URL buiten het tenantbestand wordt geweigerd zonder de URL te noemen en zonder prefill-object aan te maken`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            val urls =
                listOf(
                    "https://evil.example.com/aanvragen",
                    "http://formulier.example.nl/aanvragen",
                    "https://gebruiker:geheim@formulier.example.nl/aanvragen",
                    "https://formulier.example.nl\\@evil.example.com/x",
                )
            for (url in urls) {
                val fout = assertThrows<KoppelingException> { service(url).prefill(burger(), PRODUCT_ID, "aanvragen") }

                assertEquals(KoppelingFoutsoort.HOST_BINDING, fout.soort)
                assertFalse(fout.message.orEmpty().contains("evil") || fout.message.orEmpty().contains("geheim"))
            }

            assertEquals(0, mockServer.requestCount)
        }

    @Test
    fun `http naar localhost is niet toegestaan in een testtenant`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            assertThrows<KoppelingException> { service("http://localhost/x").prefill(burger(), PRODUCT_ID, "aanvragen") }
        }

    private fun burger() = JwtBuilder().vertegenwoordigdeBsn("123456782").buildAuthentication()

    private fun enqueueObject() {
        mockServer.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setResponseCode(201)
                .setBody(
                    """{"uuid":"$OBJECT_ID","type":"t","record":{"index":1,"typeVersion":1,"data":{"nonce":"n","identificatie":{"type":"bsn","value":"1"},"data":{}},"startAt":"2026-01-01"}}""",
                ),
        )
    }

    private suspend fun prefillIdentificatie(authentication: PortalAuthentication): tools.jackson.databind.JsonNode {
        enqueueObject()

        val response = service.prefill(authentication, PRODUCT_ID, "aanvragen")

        assertEquals(UUID.fromString(OBJECT_ID), response.objectId)
        val body = JsonMapper().readTree(mockServer.takeRequest().body.readUtf8())
        return body["record"]["data"]["identificatie"]
    }

    private companion object {
        val PRODUCT_ID: UUID = UUID.fromString("9f8e8009-2d1c-40ae-931e-c08861ba7207")
        const val OBJECT_ID = "dd328a2e-7b8e-4809-be28-f9f894c11c34"
    }
}