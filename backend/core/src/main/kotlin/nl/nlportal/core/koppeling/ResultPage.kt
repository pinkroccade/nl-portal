/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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

/** Eén pagina van een bron, ongeacht hoe de volgende pagina volgt: [next] is een URL van de bron, of `null` bij de laatste pagina. */
interface Pagina<T> {
    val items: List<T>
    val next: String?
}

/** De gedeelde paginavorm van de ZGW-bronnen. `next` en `previous` zijn URL's die de bron teruggeeft: volg ze alleen via [KoppelingClient]. */
data class ResultPage<T>(
    val count: Int,
    override val next: String? = null,
    val previous: String? = null,
    val results: List<T> = emptyList(),
) : Pagina<T> {
    override val items: List<T> get() = results
}

/**
 * De uitkomst van een gepagineerde leesactie tot een grens (zie [KoppelingClient.pagesTotGrens]): óf alle items ([Volledig]), óf de items
 * binnen de grens terwijl de bron er meer heeft ([Afgekapt]). Een aanroeper beslist per soort; een afgekapte lijst is nooit een
 * volledige lijst, en [KoppelingClient.volledigOfFout] maakt er een fout van.
 */
sealed interface BegrensdeLijst<T> {
    val items: List<T>

    /** De bron eindigde binnen de grens: [items] is alles wat de bron heeft. */
    data class Volledig<T>(
        override val items: List<T>,
    ) : BegrensdeLijst<T>

    /** De bron heeft meer dan [items]: het lezen stopte na [limiet] pagina's. */
    data class Afgekapt<T>(
        override val items: List<T>,
        val limiet: Int,
    ) : BegrensdeLijst<T>
}