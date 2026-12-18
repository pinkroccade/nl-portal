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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.time.Duration

private val log = KotlinLogging.logger {}

/**
 * Het faalbeleid voor één bron (ADR 0003): alleen een 404 van de bron is een legitiem "niet gevonden" en geeft `null`;
 * elke andere fout (4xx, 5xx, netwerk, onbruikbaar antwoord, annulering) gaat door naar de foutafhandelaar.
 */
suspend fun <T> nietGevondenAlsNull(aanroep: suspend () -> T): T? =
    try {
        aanroep()
    } catch (e: KoppelingException) {
        if (e.status == 404) null else throw e
    }

/** De uitkomst van [lijstZonderMislukteBronnen]: de gelukte items en hoeveel er zijn overgeslagen. */
data class LijstUitkomst<T>(
    val items: List<T>,
    val overgeslagen: Int,
) {
    /** Er ontbreken items doordat een bron faalde; toon dat aan de gebruiker in plaats van een volledige lijst te suggereren. */
    val isOnvolledig: Boolean get() = overgeslagen > 0
}

/**
 * De benoemde uitzondering op het faalbeleid, voor een lijst van items die elk uit een eigen bron komen (bijvoorbeeld de zaken
 * en taken bij één product): een mislukte bron (`KoppelingException`) slaat alleen dat item over, zodat 9 van de 10 items
 * zichtbaar blijven. Het overslaan is gemarkeerd in [LijstUitkomst]. [CancellationException] en elke andere fout gaan door.
 * De log noemt koppeling, soort en correlatieId, nooit de inhoud van de fout.
 */
suspend fun <I, O> lijstZonderMislukteBronnen(
    items: List<I>,
    aanroep: suspend (I) -> O,
): LijstUitkomst<O> {
    val gelukt = mutableListOf<O>()
    var overgeslagen = 0
    items.forEach { item ->
        try {
            gelukt += aanroep(item)
        } catch (e: CancellationException) {
            throw e
        } catch (e: KoppelingException) {
            overgeslagen++
            log.warn { "Item overgeslagen: koppeling '${e.koppeling}' (${e.soort}), referentie ${e.correlatieId}" }
        }
    }
    return LijstUitkomst(gelukt, overgeslagen)
}

/** De uitkomst van [bronUitkomst]: de waarde van de bron, of de fout waarmee de bron faalde. */
sealed interface BronUitkomst<out T> {
    class Gelukt<out T>(
        val waarde: T,
    ) : BronUitkomst<T>

    /** De bron faalde met [fout]; de [fout] is voor de log en voor het doorgeven van de fout, nooit voor de gebruiker (zie [KoppelingException]). */
    class Mislukt(
        val fout: KoppelingException,
    ) : BronUitkomst<Nothing>
}

/**
 * De tweede benoemde uitzondering op het faalbeleid, voor een scherm dat meerdere bronnen naast elkaar toont (de samengestelde
 * zakenlijst, #1099): een bron die faalt is data in plaats van een fout, zodat de andere bronnen zichtbaar blijven. De aanroeper
 * toont de ontbrekende bron aan de gebruiker en geeft de [KoppelingException] door als alle bronnen falen; een stille lege lijst
 * zou volledigheid suggereren (P-17).
 *
 * Elke [KoppelingException] is een [BronUitkomst.Mislukt]. Duurt [aanroep] langer dan [deadline], dan wordt hij geannuleerd (zijn plek
 * in de bulkhead komt vrij) en is de uitkomst een gesynthetiseerde fout van soort [KoppelingFoutsoort.TIMEOUT]. [CancellationException]
 * van buiten (de aanvraag is afgebroken) en elke andere fout (configuratie, tenant) gaan door.
 */
suspend fun <T> bronUitkomst(
    koppeling: String,
    deadline: Duration,
    aanroep: suspend () -> T,
): BronUitkomst<T> =
    try {
        BronUitkomst.Gelukt(withTimeout(deadline.toMillis()) { aanroep() })
    } catch (e: KoppelingException) {
        BronUitkomst.Mislukt(e)
    } catch (e: TimeoutCancellationException) {
        // Een deadline van buiten (de aanvraag zelf is afgebroken) is geen trage bron: die annulering gaat door.
        currentCoroutineContext().ensureActive()
        BronUitkomst.Mislukt(KoppelingException.gesynthetiseerd(koppeling, KoppelingFoutsoort.TIMEOUT, cause = e))
    }