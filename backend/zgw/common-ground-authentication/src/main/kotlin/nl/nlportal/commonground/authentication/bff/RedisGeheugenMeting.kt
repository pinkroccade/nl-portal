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

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.binder.MeterBinder
import java.time.Duration
import java.util.Properties

/** Het geheugengebruik van Redis volgens `INFO memory`: wat er gebruikt wordt en wat `maxmemory` toestaat (0 is onbegrensd). */
data class RedisGeheugen(
    val gebruikt: Long,
    val maximum: Long,
) {
    /** Het gebruikte deel van `maxmemory`, 0 tot 1; NaN zonder `maxmemory`, want dan is er geen grens om tegen af te zetten. */
    val verhouding: Double get() = if (maximum > 0) gebruikt.toDouble() / maximum else Double.NaN

    companion object {
        fun van(info: Properties): RedisGeheugen? {
            val gebruikt = info.getProperty("used_memory")?.trim()?.toLongOrNull() ?: return null
            val maximum = info.getProperty("maxmemory")?.trim()?.toLongOrNull() ?: return null
            return RedisGeheugen(gebruikt, maximum)
        }
    }
}

/**
 * Het alarm op het Redis-geheugen (#551): met `maxmemory-policy noeviction` ruimt Redis niets op als hij vol zit, dan falen schrijfacties en
 * kunnen burgers niet meer inloggen. Deze binder zet het gebruik als gauges in de Micrometer-registry, zodat het platform kan alarmeren
 * (aanbevolen: waarschuwing boven 0,70, alarm boven 0,85 van [VERHOUDING]):
 *
 *  - `nlportal.redis.geheugen.verhouding`: gebruikt gedeeld door `maxmemory` (0 tot 1; NaN zonder `maxmemory` of als Redis niet antwoordt);
 *  - `nlportal.redis.geheugen.gebruikt` en `nlportal.redis.geheugen.maximum`, in bytes.
 *
 * De waarde komt uit `INFO memory` (de ACL staat `+info` toe) en wordt [verversing] lang bewaard, zodat het scrapen Redis niet belast; een
 * mislukte meting is NaN en een melding in de log, nooit een fout bij het scrapen.
 */
class RedisGeheugenMeting(
    private val lees: () -> Properties?,
    private val verversing: Duration = Duration.ofSeconds(15),
    private val nanoTijd: () -> Long = System::nanoTime,
) : MeterBinder {
    private var laatste: RedisGeheugen? = null
    private var gelezenOp: Long? = null

    override fun bindTo(registry: MeterRegistry) {
        Gauge.builder(VERHOUDING, this) { it.meting()?.verhouding ?: Double.NaN }.description("Gebruikt geheugen van Redis als deel van maxmemory (0 tot 1)").register(registry)
        Gauge.builder(GEBRUIKT, this) { it.meting()?.gebruikt?.toDouble() ?: Double.NaN }.baseUnit("bytes").register(registry)
        Gauge.builder(MAXIMUM, this) { it.meting()?.maximum?.toDouble() ?: Double.NaN }.baseUnit("bytes").register(registry)
    }

    @Synchronized
    internal fun meting(): RedisGeheugen? {
        val nu = nanoTijd()
        val vorige = gelezenOp
        if (vorige == null || nu - vorige >= verversing.toNanos()) {
            laatste =
                try {
                    lees()?.let { RedisGeheugen.van(it) }
                } catch (e: Exception) {
                    logger.warn { "Het Redis-geheugengebruik is niet te lezen (${e.javaClass.simpleName})" }
                    null
                }
            gelezenOp = nu
        }
        return laatste
    }

    companion object {
        private val logger = KotlinLogging.logger {}

        const val VERHOUDING = "nlportal.redis.geheugen.verhouding"
        const val GEBRUIKT = "nlportal.redis.geheugen.gebruikt"
        const val MAXIMUM = "nlportal.redis.geheugen.maximum"
    }
}