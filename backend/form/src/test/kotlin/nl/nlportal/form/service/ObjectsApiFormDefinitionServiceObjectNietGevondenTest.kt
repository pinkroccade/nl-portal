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
package nl.nlportal.form.service

import kotlinx.coroutines.reactor.ReactorContext
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.koppeling.NietGevondenException
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

class ObjectsApiFormDefinitionServiceObjectNietGevondenTest {
    private lateinit var bron: MockWebServer
    private lateinit var service: ObjectsApiFormDefinitionService

    @BeforeEach
    fun start() {
        bron = MockWebServer().also { it.start() }
        val tenant = TestTenants.tenant(koppelingen = mapOf("objectenapi" to TestTenants.koppeling(bron.url("/").toString().trimEnd('/'))))
        service = ObjectsApiFormDefinitionService(ObjectenApiService(ObjectsApiClient(TestTenants.register(tenant))))
    }

    @AfterEach
    fun stop() {
        bron.shutdown()
    }

    @Test
    fun `een formulierdefinitie die de Objecten API niet kent is niet gevonden`() =
        runTest(ReactorContext(TestTenants.tenantContext())) {
            bron.enqueue(MockResponse().setResponseCode(404))

            assertThrows<NietGevondenException> { service.getObjectsApiFormDefinitionById(UUID.randomUUID(), "https://objecttypes.example.nl/formulier") }
        }
}