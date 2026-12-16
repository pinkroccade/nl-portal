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
import java.util.concurrent.ConcurrentHashMap

/**
 * Vergelijkt de `API-version`-header van een antwoord met de versies die de portal voor dit [component] ondersteunt (de matrix van de
 * aanroeper, bijvoorbeeld de ZGW-ondersteuningsmatrix). Een afwijking is een signaal, geen fout: het antwoord wordt gewoon gelezen en de
 * tolerante lezer vangt een verschil in velden op. De log noemt de koppeling, het component en de versienummers; nooit de body van het antwoord,
 * een identiteit of een header die geen versienummer is.
 *
 * @property component de naam van het component voor de log, bijvoorbeeld `ZRC`.
 * @property ondersteund de ondersteunde versies als `major.minor`, bijvoorbeeld `1.5`; een patchversie in de header telt niet mee.
 */
class ApiVersieControle(
    val component: String,
    val ondersteund: Set<String>,
) {
    /** Logt hoogstens één keer per koppeling en versie; een ontbrekende header is geen afwijking. */
    internal fun controleer(
        koppeling: String,
        header: String?,
    ) {
        if (header == null) return
        val ontvangen = VERSIE.matchEntire(header.trim())?.let { "${it.groupValues[1]}.${it.groupValues[2]}" }
        if (ontvangen != null && ontvangen in ondersteund) return
        val getoond = if (ontvangen == null) ONLEESBAAR else header.trim()
        if (!eerstGemeld("$koppeling|$component|$getoond")) return
        logger.warn { "Koppeling '$koppeling': API-version $getoond van $component wijkt af van de ondersteunde versies (${ondersteund.sorted().joinToString()})" }
    }

    /** Begrensd: een bron die steeds een andere waarde stuurt vult het geheugen niet; na de grens volgt één melding en daarna niets meer. */
    private fun eerstGemeld(sleutel: String): Boolean {
        if (gemeld.size >= MAX_GEMELD) {
            if (grensGemeld.compareAndSet(false, true)) logger.warn { "API-version-afwijkingen: meer dan $MAX_GEMELD verschillende meldingen, verdere afwijkingen worden niet meer gelogd" }
            return false
        }
        return gemeld.add(sleutel)
    }

    companion object {
        private val logger = KotlinLogging.logger {}
        private val VERSIE = Regex("^([0-9]{1,4})\\.([0-9]{1,4})(?:\\.[0-9]{1,4})?$")
        private const val ONLEESBAAR = "onleesbaar"
        private const val MAX_GEMELD = 500
        private val gemeld: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val grensGemeld =
            java.util.concurrent.atomic
                .AtomicBoolean(false)
    }
}