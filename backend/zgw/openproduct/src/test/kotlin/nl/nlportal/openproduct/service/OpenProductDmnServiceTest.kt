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

import com.jayway.jsonpath.InvalidPathException
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.koppeling.KoppelingProblem
import nl.nlportal.openproduct.client.OpenProductDmnClient
import nl.nlportal.openproduct.client.domain.OpenProductDmnRequest
import org.junit.jupiter.api.Assertions.assertTrue
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import nl.nlportal.openproduct.client.domain.OpenProductActie
import nl.nlportal.openproduct.client.domain.OpenProductActieMappingVariable
import nl.nlportal.openproduct.client.domain.OpenProductDmnResponse
import nl.nlportal.openproduct.client.domain.OpenProductDmnVariableType
import nl.nlportal.openproduct.client.domain.OpenProductFrequentie
import nl.nlportal.openproduct.client.domain.OpenProductProduct
import nl.nlportal.openproduct.client.domain.OpenProductProductProductType
import nl.nlportal.openproduct.client.domain.OpenProductToegestaneStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.test.assertFailsWith

class OpenProductDmnServiceTest {
    @Mock
    private lateinit var openProductDmnClient: OpenProductDmnClient

    @Mock
    private lateinit var openProductService: OpenProductService

    private lateinit var openProductDmnService: OpenProductDmnService

    @BeforeEach
    fun setUp() {
        MockitoAnnotations.openMocks(this)
        openProductDmnService = OpenProductDmnService(openProductDmnClient, openProductService)
    }

    @Test
    fun `should still fetch a decision when an actie's mapping has no product key`() =
        runTest {
            // given: an actie that only configures a "static" mapping, no "product" mapping -
            // kotlin:S6611 flagged the unguarded actie.mapping[ACTIE_MAPPING_KEY_PRODUCT]!! that
            // used to NPE here, which getDecision's own catch(Exception) swallowed into a silent
            // emptyList() - no decision was ever fetched, even though a DMN decision only needs
            // the static mapping to be useful.
            val actie =
                OpenProductActie(
                    uuid = UUID.randomUUID(),
                    naam = "test-actie",
                    url = "http://localhost/dmn",
                    mapping =
                        mapOf(
                            OpenProductDmnService.ACTIE_MAPPING_KEY_STATIC to
                                listOf(
                                    OpenProductActieMappingVariable(
                                        name = "staticVar",
                                        classType = OpenProductDmnVariableType.STRING,
                                        regex = null,
                                        value = "staticValue",
                                    ),
                                ),
                        ),
                )
            val expectedDecision = listOf(mapOf("result" to OpenProductDmnResponse("outcome", "String")))
            whenever(openProductDmnClient.getDecision(any(), any())).thenReturn(expectedDecision)

            // when
            val decision = openProductDmnService.getDecision(testProduct(), actie)

            // then: the DMN client was actually called and its result returned, instead of the
            // caught-NPE empty list.
            assertEquals(expectedDecision, decision)
        }

    @Test
    fun `getDecision propagates a client failure instead of swallowing it to an empty list`() =
        runTest {
            // red, pre-ADR-0003: this used to be caught by a blanket catch(Exception) and logged
            // away to an empty list, indistinguishable from "no decision configured".
            val actie =
                OpenProductActie(
                    uuid = UUID.randomUUID(),
                    naam = "test-actie",
                    url = "http://localhost/dmn",
                    mapping = null,
                )
            whenever(openProductDmnClient.getDecision(any(), any())).thenThrow(RuntimeException("Camunda is down"))

            assertFailsWith<RuntimeException> {
                openProductDmnService.getDecision(testProduct(), actie)
            }
        }

    @Test
    fun `getProductDecision skips an actie whose decision fails, the rest of the list survives`() =
        runTest {
            val product = testProduct()
            val okActie =
                OpenProductActie(
                    uuid = UUID.randomUUID(),
                    naam = "ok-actie",
                    url = "http://localhost/dmn/ok",
                    mapping =
                        mapOf(
                            OpenProductDmnService.ACTIE_MAPPING_KEY_STATIC to
                                listOf(
                                    OpenProductActieMappingVariable(
                                        name = "staticVar",
                                        classType = OpenProductDmnVariableType.STRING,
                                        regex = null,
                                        value = "staticValue",
                                    ),
                                ),
                        ),
                )
            val brokenActie =
                OpenProductActie(
                    uuid = UUID.randomUUID(),
                    naam = "broken-actie",
                    url = "http://localhost/dmn/broken",
                    mapping =
                        mapOf(
                            OpenProductDmnService.ACTIE_MAPPING_KEY_STATIC to
                                listOf(
                                    OpenProductActieMappingVariable(
                                        name = "staticVar",
                                        classType = OpenProductDmnVariableType.STRING,
                                        regex = null,
                                        value = "staticValue",
                                    ),
                                ),
                        ),
                )
            val expectedDecision = listOf(mapOf("result" to OpenProductDmnResponse("outcome", "String")))

            whenever(openProductService.getProductActies(product.producttype.uuid))
                .thenReturn(listOf(brokenActie, okActie))
            whenever(openProductDmnClient.getDecision(url = eq(brokenActie.url), dmnRequest = any()))
                .thenThrow(
                    KoppelingException(
                        koppeling = "openproduct-dmn",
                        soort = KoppelingFoutsoort.NETWERK,
                        problem = KoppelingProblem(title = "De bron is niet bereikbaar", status = 502),
                    ),
                )
            whenever(openProductDmnClient.getDecision(url = eq(okActie.url), dmnRequest = any()))
                .thenReturn(expectedDecision)

            val decisions = openProductDmnService.getProductDecision(product)

            assertEquals(expectedDecision, decisions)
        }

    @Test
    fun `een variabele die niet uit het product te halen is, gaat niet als lege string naar de beslissing`() =
        runTest {
            val actie =
                OpenProductActie(
                    uuid = UUID.randomUUID(),
                    naam = "test-actie",
                    url = "http://localhost/dmn",
                    mapping =
                        mapOf(
                            OpenProductDmnService.ACTIE_MAPPING_KEY_PRODUCT to
                                listOf(
                                    OpenProductActieMappingVariable(
                                        name = "bestaatNiet",
                                        classType = OpenProductDmnVariableType.STRING,
                                        regex = "$.bestaat.niet",
                                        value = null,
                                    ),
                                ),
                        ),
                )
            whenever(openProductDmnClient.getDecision(any(), any())).thenReturn(emptyList())

            openProductDmnService.getDecision(testProduct(), actie)

            val verzoek = argumentCaptor<OpenProductDmnRequest>()
            verify(openProductDmnClient).getDecision(any(), verzoek.capture())
            assertTrue(
                verzoek.firstValue.mapping.variables
                    .isEmpty(),
            )
        }

    @Test
    fun `een ongeldige expressie voor een productvariabele laat het verzoek falen en roept de bron niet aan`() =
        runTest {
            val actie =
                OpenProductActie(
                    uuid = UUID.randomUUID(),
                    naam = "test-actie",
                    url = "http://localhost/dmn",
                    mapping =
                        mapOf(
                            OpenProductDmnService.ACTIE_MAPPING_KEY_PRODUCT to
                                listOf(
                                    OpenProductActieMappingVariable(
                                        name = "kapot",
                                        classType = OpenProductDmnVariableType.STRING,
                                        regex = "\$[",
                                        value = null,
                                    ),
                                ),
                        ),
                )

            assertFailsWith<InvalidPathException> {
                openProductDmnService.getDecision(testProduct(), actie)
            }

            verifyNoInteractions(openProductDmnClient)
        }

    @Test
    fun `getActieDecision zonder gevonden product geeft een lege lijst en roept de bron niet aan`() =
        runTest {
            whenever(openProductService.getProduct(any(), any())).thenReturn(null)

            val resultaat = openProductDmnService.getActieDecision(mock(), "naam", UUID.randomUUID())

            assertEquals(emptyList<Any>(), resultaat)
            verifyNoInteractions(openProductDmnClient)
        }

    private fun testProduct(): OpenProductProduct {
        val now = ZonedDateTime.now()
        return OpenProductProduct(
            uuid = UUID.randomUUID(),
            naam = "test-product",
            aanmaakDatum = now,
            updateDatum = now,
            producttype =
                OpenProductProductProductType(
                    uuid = UUID.randomUUID(),
                    code = "TEST",
                    uniformeProductNaam = "test-uniform-naam",
                    aanmaakDatum = now,
                    updateDatum = now,
                ),
            status = OpenProductToegestaneStatus.ACTIEF,
            frequentie = OpenProductFrequentie.EENMALIG,
        )
    }
}