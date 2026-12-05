/*
 * Copyright 2015-2023 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.zgw.taak.graphql

import nl.nlportal.zgw.taak.MetTaakVlaggen
import tools.jackson.databind.JsonNode
import nl.nlportal.zgw.taak.ALLE_MACHTIGINGEN
import nl.nlportal.portal.authentication.test.WithBedrijfUser
import nl.nlportal.portal.authentication.test.WithBurgerUser
import nl.nlportal.zgw.taak.TaakFlagFile
import nl.nlportal.zgw.taak.TestHelper
import nl.nlportal.zgw.taak.domain.TaakSoort
import nl.nlportal.zgw.taak.domain.TaakStatus
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestInstance.Lifecycle.PER_CLASS
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.graphql.test.autoconfigure.tester.AutoConfigureHttpGraphQlTester
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.graphql.test.tester.HttpGraphQlTester

@MetTaakVlaggen
@SpringBootTest
@AutoConfigureHttpGraphQlTester
@AutoConfigureWebTestClient(timeout = "36000")
@TestInstance(PER_CLASS)
@Tag("integration")
internal class TaakQueryV2IT(
    @Autowired private val httpGraphQlTester: HttpGraphQlTester,
) {
    lateinit var server: MockWebServer

    @Autowired
    private lateinit var getTakenPayloadV2: String

    @Autowired
    private lateinit var getTaakByIdPayloadV2: String

    @Autowired
    private lateinit var getTaakByIdPayloadV2Bedrijf: String

    @BeforeEach
    internal fun setUp() {
        server = nl.nlportal.zgw.taak.ObjectenTestServer.server
        setupMockObjectsApiServer()
    }

    @AfterEach
    internal fun tearDown() {
    }

    @Test
    @WithBurgerUser("569312863")
    fun `should get list of tasks for burger`() {
        val responseBody =
            httpGraphQlTester
                .document(getTakenPayloadV2)
                .execute()
                .errors()
                .verify()
                .path("getTakenV2")
                .entity(JsonNode::class.java)
                .get()

        assertEquals(1, responseBody.get("number")?.intValue())
        assertEquals(1, responseBody.get("size")?.intValue())
        assertEquals(1, responseBody.get("totalPages")?.intValue())
        assertEquals(1, responseBody.get("totalElements")?.intValue())
        assertEquals(1, responseBody.get("numberOfElements")?.intValue())
        assertEquals("58fad5ab-dc2f-11ec-9075-f22a405ce708", responseBody.requiredAt("/content/0/id")?.stringValue())
        assertEquals(TaakStatus.OPEN.toString(), responseBody.requiredAt("/content/0/status")?.stringValue())
        assertEquals(TaakSoort.PORTAALFORMULIER.name, responseBody.requiredAt("/content/0/soort")?.stringValue())
        assertEquals("2023-09-20T18:25:43.524", responseBody.requiredAt("/content/0/verloopdatum")?.stringValue())
        assertEquals("http://localhost:8010/api/v2/objects/4e40fb4c-a29a-4e48-944b-c34a1ff6c8f4", responseBody.requiredAt("/content/0/portaalformulier/formulier/value")?.stringValue())
    }

    // Disabled durin migratiom from V1 to V2
    // @Test
    @WithBedrijfUser(kvkNummer = "14127293", machtigingsbereik = ALLE_MACHTIGINGEN)
    fun `should get list of tasks for bedrijf`() {
        val responseBody =
            httpGraphQlTester
                .document(getTakenPayloadV2)
                .execute()
                .errors()
                .verify()
                .path("getTakenV2")
                .entity(JsonNode::class.java)
                .get()

        assertEquals(1, responseBody.get("number")?.intValue())
        assertEquals(1, responseBody.get("size")?.intValue())
        assertEquals(2, responseBody.get("totalPages")?.intValue())
        assertEquals(2, responseBody.get("totalElements")?.intValue())
        assertEquals(1, responseBody.get("numberOfElements")?.intValue())
        assertEquals("58fad5ab-dc2f-11ec-9075-f22a405ce708", responseBody.requiredAt("/content/0/id")?.stringValue())
        assertEquals(TaakStatus.OPEN.toString(), responseBody.requiredAt("/content/0/status")?.stringValue())
        assertEquals(TaakSoort.PORTAALFORMULIER.name, responseBody.requiredAt("/content/0/soort")?.stringValue())
        assertEquals("2023-09-20T18:25:43.524", responseBody.requiredAt("/content/0/verloopdatum")?.stringValue())
        assertEquals("http://localhost:8010/api/v2/objects/4e40fb4c-a29a-4e48-944b-c34a1ff6c8f4", responseBody.requiredAt("/content/0/portaalformulier/formulier/value")?.stringValue())
        assertEquals("Jan", responseBody.requiredAt("/content/0/portaalformulier/data/voornaam")?.stringValue())
    }

    @Test
    @WithBedrijfUser(
        kvkNummer = "14127293",
        machtigingsbereik = "dd95bdee-c493-4757-bae3-fe0a5b5063f8",
    )
    fun `should get list of tasks for bedrijf with machtigingsbereik`() {
        val responseBody =
            httpGraphQlTester
                .document(getTakenPayloadV2)
                .execute()
                .errors()
                .verify()
                .path("getTakenV2")
                .entity(JsonNode::class.java)
                .get()

        assertEquals(1, responseBody.get("number")?.intValue())
        assertEquals(1, responseBody.get("size")?.intValue())
        assertEquals(1, responseBody.get("totalPages")?.intValue())
        assertEquals(1, responseBody.get("totalElements")?.intValue())
        assertEquals(1, responseBody.get("numberOfElements")?.intValue())
        assertEquals("2d725c07-2f26-4705-8637-438a42b5ac2d", responseBody.requiredAt("/content/0/id")?.stringValue())
        assertEquals(TaakStatus.OPEN.toString(), responseBody.requiredAt("/content/0/status")?.stringValue())
        assertEquals(TaakSoort.PORTAALFORMULIER.name, responseBody.requiredAt("/content/0/soort")?.stringValue())
        assertEquals("2023-09-20T18:25:43.524", responseBody.requiredAt("/content/0/verloopdatum")?.stringValue())
        assertEquals("http://localhost:8010/api/v2/objects/4e40fb4c-a29a-4e48-944b-c34a1ff6c8f4", responseBody.requiredAt("/content/0/portaalformulier/formulier/value")?.stringValue())
        assertEquals("Jan", responseBody.requiredAt("/content/0/portaalformulier/data/voornaam")?.stringValue())
    }

    @Test
    @WithBurgerUser("569312863")
    fun `should get task by id for burger`() {
        val responseBody =
            httpGraphQlTester
                .document(getTaakByIdPayloadV2)
                .execute()
                .errors()
                .verify()
                .path("getTaakByIdV2")
                .entity(JsonNode::class.java)
                .get()

        assertEquals("58fad5ab-dc2f-11ec-9075-f22a405ce707", responseBody.get("id")?.stringValue())
        assertEquals("http://localhost:8010/api/v2/objects/4e40fb4c-a29a-4e48-944b-c34a1ff6c8f4", responseBody.requiredAt("/portaalformulier/formulier/value")?.stringValue())
    }

    @Test
    @WithBedrijfUser(kvkNummer = "14127293", machtigingsbereik = ALLE_MACHTIGINGEN)
    fun `should get task by id for bedrijf`() {
        val responseBody =
            httpGraphQlTester
                .document(getTaakByIdPayloadV2Bedrijf)
                .execute()
                .errors()
                .verify()
                .path("getTaakByIdV2")
                .entity(JsonNode::class.java)
                .get()

        assertEquals("2d725c07-2f26-4705-8637-438a42b5ac2d", responseBody.get("id")?.stringValue())
        assertEquals(TaakStatus.OPEN.toString(), responseBody.get("status")?.stringValue())
        assertEquals("2023-09-20T18:25:43.524", responseBody.get("verloopdatum")?.stringValue())
        assertEquals("http://localhost:8010/api/v2/objects/4e40fb4c-a29a-4e48-944b-c34a1ff6c8f4", responseBody.requiredAt("/portaalformulier/formulier/value")?.stringValue())
        assertEquals("Jan", responseBody.requiredAt("/portaalformulier/data/voornaam")?.stringValue())
    }

    @Test
    @WithBedrijfUser(
        kvkNummer = "14127293",
        machtigingsbereik = "dd95bdee-c493-4757-bae3-fe0a5b5063f8",
    )
    fun `should get task by id for bedrijf and machtigingsbereik`() {
        val responseBody =
            httpGraphQlTester
                .document(getTaakByIdPayloadV2Bedrijf)
                .execute()
                .errors()
                .verify()
                .path("getTaakByIdV2")
                .entity(JsonNode::class.java)
                .get()

        assertEquals("2d725c07-2f26-4705-8637-438a42b5ac2d", responseBody.get("id")?.stringValue())
        assertEquals(TaakStatus.OPEN.toString(), responseBody.get("status")?.stringValue())
        assertEquals("2023-09-20T18:25:43.524", responseBody.get("verloopdatum")?.stringValue())
        assertEquals("http://localhost:8010/api/v2/objects/4e40fb4c-a29a-4e48-944b-c34a1ff6c8f4", responseBody.requiredAt("/portaalformulier/formulier/value")?.stringValue())
        assertEquals("Jan", responseBody.requiredAt("/portaalformulier/data/voornaam")?.stringValue())
    }

    @Test
    @WithBurgerUser("569312864")
    fun `should unauthorized get task by id for burger`() {
        httpGraphQlTester
            .document(getTaakByIdPayloadV2Bedrijf)
            .execute()
            .errors()
            .expect { it.extensions["code"] == "GEEN_TOEGANG" }
            .verify()
    }

    @Test
    @WithBurgerUser("569312865")
    fun `een storing van de Objecten API komt als KOPPELING_FOUT met een correlatieId bij de frontend`() {
        httpGraphQlTester
            .document(getTakenPayloadV2)
            .execute()
            .errors()
            .expect { it.extensions["code"] == "KOPPELING_FOUT" && !(it.extensions["correlatieId"] as? String).isNullOrBlank() }
            .verify()
    }

    fun setupMockObjectsApiServer() {
        val dispatcher: Dispatcher =
            object : Dispatcher() {
                @Throws(InterruptedException::class)
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path?.substringBefore('?')
                    val queryParams = request.path?.substringAfter('?')?.split('&') ?: emptyList()
                    val response =
                        when (request.method + " " + path) {
                            "GET /api/v2/objects" -> {
                                if (queryParams.any { it.contains("identificatie__value__exact__569312863") } &&
                                    queryParams.any {
                                        it.contains(
                                            "type=http://localhost:8010/api/v1/objecttypes/3e852115-277a-4570-873a-9a64be3aeb35",
                                        )
                                    }
                                ) {
                                    TestHelper.mockResponseFromFile("/data/get-bsn-task-list-v2.json")
                                } else if (queryParams.any { it.contains("identificatie__value__exact__569312863") }) {
                                    TestHelper.mockResponseFromFile("/data/get-bsn-task-list.json")
                                } else if (queryParams.any { it.contains("identificatie__value__exact__569312863") }) {
                                    TestHelper.mockResponseFromFile("/data/get-bsn-task-list-unauthorized-v2.json")
                                } else if (queryParams.any { it.contains("identificatie__value__exact__14127293") }) {
                                    TestHelper.mockResponseFromFile("/data/get-kvk-task-list-v2.json")
                                } else {
                                    MockResponse().setResponseCode(404)
                                }
                            }

                            "GET /api/v2/objects/58fad5ab-dc2f-11ec-9075-f22a405ce708" -> {
                                TestHelper.mockResponseFromFile("/data/get-taskv2.json")
                            }

                            "GET /api/v2/objects/2d725c07-2f26-4705-8637-438a42b5ac2d" -> {
                                TestHelper.mockResponseFromFile("/data/get-taskv2-bedrijf.json")
                            }

                            //
                            else -> {
                                MockResponse().setResponseCode(404)
                            }
                        }
                    return response
                }
            }
        server.dispatcher = dispatcher
    }
}