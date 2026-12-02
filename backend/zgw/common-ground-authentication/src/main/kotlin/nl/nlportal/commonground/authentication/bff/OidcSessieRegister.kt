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
package nl.nlportal.commonground.authentication.bff

import org.springframework.data.redis.core.ReactiveStringRedisTemplate
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Het OIDC-sessieregister (T24, #523): welke portaalsessies bij welke sessie van de IdP horen (`sid` van het ID-token), per tenant.
 * Een back-channel logout noemt alleen de `sid`; het register vertaalt die naar de portaalsessies die ongeldig moeten. Het staat in
 * Redis (gedeeld tussen replica's): de logout kan op een andere replica binnenkomen dan waar de burger zijn sessie heeft. Adapters:
 * Redis (productie) en geheugen (tests). Een `sid` hoort bij één tenant; de sleutel bevat het OIN, zodat een gelijke `sid` bij een
 * andere tenant nooit iets raakt.
 */
interface OidcSessieRegister {
    /** Legt vast dat portaalsessie [sessieId] bij de IdP-sessie [sid] van tenant [oin] hoort; het item verdwijnt na [ttl]. */
    fun registreer(
        oin: String,
        sid: String,
        sessieId: String,
        ttl: Duration,
    ): Mono<Void>

    /** Geeft alle portaalsessies van [sid] bij [oin] en wist het register voor die `sid` (leest en verwijdert in één stap). */
    fun neem(
        oin: String,
        sid: String,
    ): Flux<String>
}

/** Redis: een set per `sid` (`SADD` en `EXPIRE`, `SPOP` bij het nemen), zodat meerdere portaalsessies bij één IdP-sessie kunnen horen. */
class RedisOidcSessieRegister(
    private val redis: ReactiveStringRedisTemplate,
) : OidcSessieRegister {
    override fun registreer(
        oin: String,
        sid: String,
        sessieId: String,
        ttl: Duration,
    ): Mono<Void> {
        val sleutel = sleutel(oin, sid)
        return redis
            .opsForSet()
            .add(sleutel, sessieId)
            .then(redis.expire(sleutel, ttl))
            .then()
    }

    override fun neem(
        oin: String,
        sid: String,
    ): Flux<String> = redis.opsForSet().pop(sleutel(oin, sid), MAX_PER_SID)

    private fun sleutel(
        oin: String,
        sid: String,
    ) = "nlp:sid:$oin:$sid"

    private companion object {
        const val MAX_PER_SID = 1000L
    }
}

/** Geheugen met een injecteerbare klok: de adapter voor tests zonder Redis. */
class GeheugenOidcSessieRegister(
    private val clock: Clock,
) : OidcSessieRegister {
    private class Item(
        val sessies: MutableSet<String>,
        var verloopt: Instant,
    )

    private val items = ConcurrentHashMap<String, Item>()

    override fun registreer(
        oin: String,
        sid: String,
        sessieId: String,
        ttl: Duration,
    ): Mono<Void> =
        Mono.fromRunnable {
            val nu = clock.instant()
            items.compute("$oin:$sid") { _, oud ->
                val item = oud?.takeIf { nu.isBefore(it.verloopt) } ?: Item(ConcurrentHashMap.newKeySet(), nu.plus(ttl))
                item.sessies += sessieId
                item.verloopt = nu.plus(ttl)
                item
            }
        }

    override fun neem(
        oin: String,
        sid: String,
    ): Flux<String> =
        Flux.defer {
            val item = items.remove("$oin:$sid")
            Flux.fromIterable(item?.takeIf { clock.instant().isBefore(it.verloopt) }?.sessies.orEmpty())
        }
}