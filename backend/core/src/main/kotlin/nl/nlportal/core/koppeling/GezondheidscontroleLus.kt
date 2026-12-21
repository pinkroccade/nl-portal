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
package nl.nlportal.core.koppeling

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.reactor.mono
import nl.nlportal.core.modulestatus.GezondheidscontroleProperties
import org.springframework.context.SmartLifecycle
import reactor.core.Disposable
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers

/**
 * Draait de actieve gezondheidscontrole (#667) op de achtergrond: elke [GezondheidscontroleProperties.interval], de eerste ronde een interval na het opstarten. Een mislukte ronde stopt de lus niet en logt alleen het type fout, nooit een URL of melding.
 */
class GezondheidscontroleLus(
    private val register: KoppelingRegister,
    private val instellingen: GezondheidscontroleProperties,
) : SmartLifecycle {
    private var abonnement: Disposable? = null

    override fun start() {
        // De eerste ronde een interval na het opstarten: de tenants en bronnen zijn dan klaar, en een start vuurt geen storm van aanroepen af.
        // onBackpressureDrop en concatMap: een trage ronde wordt nooit ingehaald door een volgende, de rondes overlappen niet.
        abonnement =
            Flux
                .interval(instellingen.interval, Schedulers.parallel())
                .onBackpressureDrop()
                .concatMap({ ronde() }, 1)
                .subscribe()
    }

    override fun stop() {
        abonnement?.dispose()
        abonnement = null
    }

    override fun isRunning() = abonnement?.isDisposed == false

    /** Eén ronde; een mislukte ronde stopt de lus niet en logt alleen het type fout. */
    private fun ronde(): Mono<Unit> =
        mono { register.controleer(instellingen.timeout) }
            .onErrorResume {
                logger.warn { "Een ronde van de gezondheidscontrole is mislukt (${it::class.simpleName})" }
                Mono.empty()
            }

    private companion object {
        val logger = KotlinLogging.logger {}
    }
}