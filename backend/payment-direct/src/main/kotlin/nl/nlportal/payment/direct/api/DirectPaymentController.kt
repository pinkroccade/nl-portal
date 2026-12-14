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
package nl.nlportal.payment.direct.api

import nl.nlportal.core.koppeling.NietGevondenException
import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.payment.direct.service.DirectPaymentService
import nl.nlportal.payment.direct.service.DirectPaymentWebhookService
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.server.reactive.ServerHttpRequest
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

@ModuleEndpoint("payment-direct")
@RestController
@RequestMapping(value = ["/api/public"])
class DirectPaymentController(
    private val directPaymentWebhookService: DirectPaymentWebhookService,
) {
    @PostMapping(value = ["/payment/direct/postsale"])
    suspend fun postSale(
        httpServletRequest: ServerHttpRequest,
        @RequestBody directPaymentWebhookRequest: String,
    ): ResponseEntity<String> =
        try {
            ResponseEntity.ok(
                directPaymentWebhookService.handlePostSale(
                    httpServletRequest.headers,
                    directPaymentWebhookRequest,
                ),
            )
        } catch (e: NietGevondenException) {
            // De betaalprovider ziet voor een onbekende taak een 404, zoals voorheen.
            throw ResponseStatusException(HttpStatus.NOT_FOUND)
        }
}