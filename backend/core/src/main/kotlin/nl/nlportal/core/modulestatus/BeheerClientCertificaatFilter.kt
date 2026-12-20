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
package nl.nlportal.core.modulestatus

import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.http.HttpStatus
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono

/**
 * Tweede laag op het beheerendpoint naast HTTP Basic (ASVS 8.4.2): het verzoek moet over TLS binnenkomen met een
 * clientcertificaat. De TLS-laag valideert dat certificaat tegen de vertrouwde CA (`client-auth=want` of `need`); dit
 * filter weigert alleen een verzoek waarbij de TLS-laag er geen heeft gezien. Zo blijven de probes op dezelfde poort
 * (die geen certificaat tonen) werken, want dit filter hangt alleen aan de keten van het beheerendpoint.
 */
class BeheerClientCertificaatFilter : WebFilter {
    override fun filter(
        exchange: ServerWebExchange,
        chain: WebFilterChain,
    ): Mono<Void> {
        val certificaten = exchange.request.sslInfo?.peerCertificates
        if (certificaten.isNullOrEmpty()) {
            logger.warn { "Verzoek aan het beheerendpoint zonder clientcertificaat geweigerd" }
            exchange.response.statusCode = HttpStatus.UNAUTHORIZED
            return exchange.response.setComplete()
        }
        return chain.filter(exchange)
    }

    private companion object {
        val logger = KotlinLogging.logger {}
    }
}