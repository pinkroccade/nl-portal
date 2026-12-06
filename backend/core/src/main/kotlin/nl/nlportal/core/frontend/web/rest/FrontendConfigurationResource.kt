/*
 * Copyright 2015-2025 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.core.frontend.web.rest

import nl.nlportal.core.featureflag.FeatureContextFactory
import nl.nlportal.core.frontend.domain.FrontendData
import nl.nlportal.core.frontend.service.FrontendConfigurationService
import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.util.Mapper
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.server.ServerWebExchange
import java.security.MessageDigest
import java.util.HexFormat
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono

@ModuleEndpoint(ModuleEndpoint.KERN)
@RestController
@RequestMapping(value = ["/api/public/frontend"])
class FrontendConfigurationResource(
    private val frontendConfigurationService: FrontendConfigurationService,
    private val featureContextFactory: FeatureContextFactory,
) {
    /**
     * De configuratie van de tenant van het verzoek, met een sterke `ETag` over de inhoud: een ongewijzigd antwoord geeft op
     * `If-None-Match` een 304 zonder body. `no-cache` laat de browser steeds hervalideren, zodat een wijziging direct zichtbaar is.
     */
    @GetMapping(value = [""])
    fun features(exchange: ServerWebExchange): Mono<ResponseEntity<FrontendData>> =
        TenantContext.currentMono().flatMap { oin ->
            featureContextFactory.current().map { context ->
                val data = frontendConfigurationService.getFrontendData(oin, context)
                val etag = etag(data)
                if (exchange.checkNotModified(etag)) {
                    ResponseEntity
                        .status(HttpStatus.NOT_MODIFIED)
                        .eTag(etag)
                        .cacheControl(CacheControl.noCache())
                        .build()
                } else {
                    ResponseEntity
                        .ok()
                        .eTag(etag)
                        .cacheControl(CacheControl.noCache())
                        .header("Content-Type", "application/json")
                        .body(data)
                }
            }
        }

    private fun etag(data: FrontendData): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(Mapper.get().writeValueAsBytes(data))
        return "\"" + HexFormat.of().formatHex(hash, 0, 16) + "\""
    }
}