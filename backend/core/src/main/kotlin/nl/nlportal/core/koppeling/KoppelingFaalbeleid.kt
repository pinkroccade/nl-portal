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