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
import reactor.core.publisher.Mono
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Kortlevende opslag voor de pre-auth-sessie (de lopende login). Elke waarde heeft een TTL en [neem] geeft hem hooguit
 * één keer terug (replaybescherming). Adapters: Redis (productie, gedeeld tussen replica's) en geheugen (tests).
 */
interface EenmaligeOpslag {
    fun zet(
        sleutel: String,
        waarde: String,
        ttl: Duration,
    ): Mono<Void>

    fun lees(sleutel: String): Mono<String>

    /** Leest en verwijdert in één stap. */
    fun neem(sleutel: String): Mono<String>

    fun verwijder(sleutel: String): Mono<Void>

    /** Zet [waarde] alleen als [sleutel] nog niet bestaat (met een TTL van [ttl]) en geeft terug of dat gelukt is: de basis van replaybescherming. */
    fun zetAlsNieuw(
        sleutel: String,
        waarde: String,
        ttl: Duration,
    ): Mono<Boolean>

    /** Telt één op bij de teller van [sleutel] en geeft de nieuwe stand; de eerste telling zet de sleutel met een TTL van [venster]. */
    fun tel(
        sleutel: String,
        venster: Duration,
    ): Mono<Long>
}

/** Redis: `SET` met TTL en `GETDEL`; geen persistentie en ACL zijn een zaak van de Redis-instantie. */
class RedisEenmaligeOpslag(
    private val redis: ReactiveStringRedisTemplate,
) : EenmaligeOpslag {
    override fun zet(
        sleutel: String,
        waarde: String,
        ttl: Duration,
    ): Mono<Void> = redis.opsForValue().set(sleutel, waarde, ttl).then()

    override fun lees(sleutel: String): Mono<String> = redis.opsForValue().get(sleutel)

    override fun neem(sleutel: String): Mono<String> = redis.opsForValue().getAndDelete(sleutel)

    override fun verwijder(sleutel: String): Mono<Void> = redis.delete(sleutel).then()

    override fun zetAlsNieuw(
        sleutel: String,
        waarde: String,
        ttl: Duration,
    ): Mono<Boolean> = redis.opsForValue().setIfAbsent(sleutel, waarde, ttl)

    /** `SET NX` met TTL en daarna `INCR`: een teller zonder TTL (en dus zonder einde bij `noeviction`) kan niet ontstaan. */
    override fun tel(
        sleutel: String,
        venster: Duration,
    ): Mono<Long> = redis.opsForValue().setIfAbsent(sleutel, "0", venster).then(redis.opsForValue().increment(sleutel))
}

/** Geheugen met een injecteerbare klok: de adapter voor tests zonder Redis. */
class GeheugenEenmaligeOpslag(
    private val clock: Clock,
) : EenmaligeOpslag {
    private class Item(
        val waarde: String,
        val verloopt: Instant,
    )

    private val items = ConcurrentHashMap<String, Item>()

    override fun zet(
        sleutel: String,
        waarde: String,
        ttl: Duration,
    ): Mono<Void> =
        Mono.fromRunnable {
            items[sleutel] = Item(waarde, clock.instant().plus(ttl))
        }

    override fun lees(sleutel: String): Mono<String> = Mono.defer { Mono.justOrEmpty(geldig(items[sleutel])) }

    override fun neem(sleutel: String): Mono<String> = Mono.defer { Mono.justOrEmpty(geldig(items.remove(sleutel))) }

    override fun verwijder(sleutel: String): Mono<Void> = Mono.fromRunnable { items.remove(sleutel) }

    override fun zetAlsNieuw(
        sleutel: String,
        waarde: String,
        ttl: Duration,
    ): Mono<Boolean> =
        Mono.fromSupplier {
            val nu = clock.instant()
            var nieuw = false
            items.compute(sleutel) { _, oud ->
                if (oud == null || !nu.isBefore(oud.verloopt)) {
                    nieuw = true
                    Item(waarde, nu.plus(ttl))
                } else {
                    oud
                }
            }
            nieuw
        }

    override fun tel(
        sleutel: String,
        venster: Duration,
    ): Mono<Long> =
        Mono.fromSupplier {
            val nu = clock.instant()
            val item =
                items.compute(sleutel) { _, oud ->
                    if (oud == null || !nu.isBefore(oud.verloopt)) Item("1", nu.plus(venster)) else Item((oud.waarde.toLong() + 1).toString(), oud.verloopt)
                }
            checkNotNull(item).waarde.toLong()
        }

    private fun geldig(item: Item?): String? = item?.takeIf { clock.instant().isBefore(it.verloopt) }?.waarde
}