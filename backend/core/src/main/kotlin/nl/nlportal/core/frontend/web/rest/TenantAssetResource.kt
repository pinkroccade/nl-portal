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
package nl.nlportal.core.frontend.web.rest

import io.github.oshai.kotlinlogging.KotlinLogging
import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.core.tenancy.TenantAsset
import nl.nlportal.core.tenancy.TenantAssetFout
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.tenancy.TenantDirectory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.core.env.Environment
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

private val logger = KotlinLogging.logger {}

private const val BEVEILIGINGSKOP = "default-src 'none'; style-src 'unsafe-inline'; sandbox"

/**
 * Serveert het logo en de favicon van de tenant van het verzoek uit de assetmap (`nl-portal.assetmap`, #1324): alleen het bestand dat
 * `thema.logo` of `thema.favicon` van die tenant onder [TenantAsset.PAD] noemt, nooit een ander bestand uit de map en nooit een bestand van een
 * andere tenant. De inhoud wordt bij elk verzoek met dezelfde controle gelezen als bij het opstarten ([TenantAsset.lees]), zodat een gewijzigde
 * ConfigMap direct geldt. Elke weigering is een 404 zonder reden, zodat het pad niet te raden of uit te lezen is.
 */
@ModuleEndpoint(ModuleEndpoint.KERN)
@RestController
@RequestMapping(value = [TenantAsset.PAD])
class TenantAssetResource(
    tenantDirectory: ObjectProvider<TenantDirectory>,
    environment: Environment,
) {
    /** Pas bij het eerste gebruik opgelost, zoals bij de frontendconfiguratie. */
    private val directory: TenantDirectory by lazy { tenantDirectory.getObject() }

    private val assetmap: Path? = environment.getProperty(TenantAsset.ASSETMAP)?.takeIf { it.isNotBlank() }?.let { Path.of(it) }

    @GetMapping("/{naam}")
    fun asset(
        @PathVariable naam: String,
        exchange: ServerWebExchange,
    ): Mono<ResponseEntity<ByteArray>> =
        TenantContext.currentMono().flatMap { oin ->
            val thema = (directory.forOin(oin) ?: throw TenantContextMissingException()).thema
            val map = assetmap
            if (map == null || naam !in setOfNotNull(TenantAsset.naamUit(thema.logo), TenantAsset.naamUit(thema.favicon))) {
                Mono.just(nietGevonden())
            } else {
                Mono
                    .fromCallable { TenantAsset.lees(naam, oin.value, map) }
                    .subscribeOn(Schedulers.boundedElastic())
                    .map { inhoud ->
                        val etag = "\"" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(inhoud.bytes), 0, 16) + "\""
                        if (exchange.checkNotModified(etag)) {
                            ResponseEntity
                                .status(HttpStatus.NOT_MODIFIED)
                                .eTag(etag)
                                .cacheControl(CacheControl.noCache())
                                .header("X-Content-Type-Options", "nosniff")
                                .header("Content-Security-Policy", BEVEILIGINGSKOP)
                                .build()
                        } else {
                            ResponseEntity
                                .ok()
                                .eTag(etag)
                                .cacheControl(CacheControl.noCache())
                                .contentType(MediaType.parseMediaType(inhoud.contentType))
                                .header("X-Content-Type-Options", "nosniff")
                                .header("Content-Security-Policy", BEVEILIGINGSKOP)
                                .body(inhoud.bytes)
                        }
                    }.onErrorResume(TenantAssetFout::class.java) { fout ->
                        logger.warn { "Tenant-asset niet geserveerd (${fout.soort}) voor tenant ${oin.value}: ${fout.message}" }
                        Mono.just(nietGevonden())
                    }
            }
        }

    private fun nietGevonden(): ResponseEntity<ByteArray> = ResponseEntity.notFound().build()
}