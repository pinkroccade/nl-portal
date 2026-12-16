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
package nl.nlportal.payment.direct.api

import kotlinx.coroutines.runBlocking
import nl.nlportal.core.koppeling.NietGevondenException
import nl.nlportal.payment.direct.service.DirectPaymentWebhookService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.server.reactive.ServerHttpRequest
import org.springframework.web.server.ResponseStatusException

class DirectPaymentControllerTest {
    @Test
    fun `een onbekende taak is voor de betaalprovider een 404`() {
        val service = mock<DirectPaymentWebhookService> { onBlocking { handlePostSale(any(), any()) } doThrow NietGevondenException() }
        val verzoek = mock<ServerHttpRequest> { on { headers } doReturn HttpHeaders() }

        val fout = assertThrows<ResponseStatusException> { runBlocking { DirectPaymentController(service).postSale(verzoek, "{}") } }

        assertThat(fout.statusCode).isEqualTo(HttpStatus.NOT_FOUND)
    }
}