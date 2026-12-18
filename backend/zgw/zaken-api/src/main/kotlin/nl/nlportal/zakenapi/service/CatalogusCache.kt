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
package nl.nlportal.zakenapi.service

import com.github.benmanes.caffeine.cache.AsyncCache
import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.Expiry
import com.github.benmanes.caffeine.cache.Ticker
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.future.await
import kotlinx.coroutines.reactor.mono
import nl.nlportal.catalogiapi.domain.ResultaatType
import nl.nlportal.catalogiapi.domain.StatusType
import nl.nlportal.catalogiapi.domain.ZaakStatusType
import nl.nlportal.catalogiapi.domain.ZaakType
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantContext
import java.time.Duration

/**
 * Vluchtige in-process cache voor catalogusobjecten van een zaakbron (ADR 0017: uitval kost alleen snelheid, geen back-up, begrensde TTL).
 * Eén zaaktype of statustype dat in een lijst van twintig zaken voorkomt, kost zo één aanroep naar de bron in plaats van twintig.
 *
 * - De sleutel is (OIN uit de tenantcontext, bronsleutel, soort, volledige URL): een tenant of bron ziet nooit het antwoord van een andere (ZB-C1).
 * - Alleen de vier catalogussoorten hebben een methode; er is geen generieke `put`, dus een zaak, status, rol of document gaat er niet in (ZB-C2).
 * - De omvang is begrensd en elke entry heeft de TTL van zijn bron (ZB-C3).
 * - Een fout, een 404 of een lege lijst wordt niet bewaard (ZB-C4); gelijktijdige aanvragen voor dezelfde sleutel delen één aanroep.
 */
class CatalogusCache(
    maximumSize: Long = STANDAARD_MAXIMUM,
    ticker: Ticker = Ticker.systemTicker(),
) {
    private val cache: AsyncCache<Sleutel, Bewaard> =
        Caffeine
            .newBuilder()
            .maximumSize(maximumSize)
            .ticker(ticker)
            .expireAfter(
                object : Expiry<Sleutel, Bewaard> {
                    override fun expireAfterCreate(
                        key: Sleutel,
                        value: Bewaard,
                        currentTime: Long,
                    ): Long = value.ttl.toNanos()

                    override fun expireAfterUpdate(
                        key: Sleutel,
                        value: Bewaard,
                        currentTime: Long,
                        currentDuration: Long,
                    ): Long = value.ttl.toNanos()

                    override fun expireAfterRead(
                        key: Sleutel,
                        value: Bewaard,
                        currentTime: Long,
                        currentDuration: Long,
                    ): Long = currentDuration
                },
            ).buildAsync()

    suspend fun zaaktype(
        bron: String,
        url: String,
        ttl: Duration,
        laad: suspend () -> ZaakType,
    ): ZaakType = haal(Soort.ZAAKTYPE, bron, url, ttl, laad)

    suspend fun statustype(
        bron: String,
        url: String,
        ttl: Duration,
        laad: suspend () -> ZaakStatusType,
    ): ZaakStatusType = haal(Soort.STATUSTYPE, bron, url, ttl, laad)

    suspend fun resultaattype(
        bron: String,
        url: String,
        ttl: Duration,
        laad: suspend () -> ResultaatType,
    ): ResultaatType = haal(Soort.RESULTAATTYPE, bron, url, ttl, laad)

    /** De statustypen van het zaaktype met [zaaktypeUrl]; een lege lijst wordt niet bewaard. */
    suspend fun statustypen(
        bron: String,
        zaaktypeUrl: String,
        ttl: Duration,
        laad: suspend () -> List<StatusType>,
    ): List<StatusType> = haal(Soort.STATUSTYPEN, bron, zaaktypeUrl, ttl, laad) { it.isNotEmpty() }

    /** Voor de test van ZB-C3: ruimt wat de cache nog moet opruimen. */
    internal fun opruimen() = cache.synchronous().cleanUp()

    internal fun omvang(): Long = cache.synchronous().estimatedSize()

    private suspend fun <T : Any> haal(
        soort: Soort,
        bron: String,
        url: String,
        ttl: Duration,
        laad: suspend () -> T,
        bewaarbaar: (T) -> Boolean = { true },
    ): T {
        val sleutel = Sleutel(TenantContext.current(), bron, soort, url)
        // De gedeelde aanroep loopt los van de aanvraag die hem startte: een geannuleerde aanvraag mag de wachtenden niet laten falen.
        val context = currentCoroutineContext().minusKey(Job)
        val bewaard = cache.get(sleutel) { _, _ -> mono(context) { Bewaard(laad(), ttl) }.toFuture().thenApply { checkNotNull(it) } }.await()

        @Suppress("UNCHECKED_CAST")
        val waarde = bewaard.waarde as T
        if (!bewaarbaar(waarde)) cache.synchronous().invalidate(sleutel)
        return waarde
    }

    private enum class Soort { ZAAKTYPE, STATUSTYPE, RESULTAATTYPE, STATUSTYPEN }

    private data class Sleutel(
        val tenant: Oin,
        val bron: String,
        val soort: Soort,
        val url: String,
    )

    private class Bewaard(
        val waarde: Any,
        val ttl: Duration,
    )

    companion object {
        /** Genoeg voor de catalogi van vele gemeenten; de cache wordt door alle tenants gedeeld (ADR 0021) en evict de minst gebruikte. */
        const val STANDAARD_MAXIMUM = 5_000L
    }
}