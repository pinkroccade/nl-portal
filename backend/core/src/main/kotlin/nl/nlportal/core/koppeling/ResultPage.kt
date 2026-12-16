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

/** De gedeelde paginavorm van de ZGW-bronnen. `next` en `previous` zijn URL's die de bron teruggeeft: volg ze alleen via [KoppelingClient]. */
data class ResultPage<T>(
    val count: Int,
    val next: String? = null,
    val previous: String? = null,
    val results: List<T> = emptyList(),
)

/**
 * Het resultaat van [KoppelingClient.getPagesTotGrens]: de items die binnen de paginagrens vielen. [afgekapt] betekent dat de bron meer
 * items heeft dan hier staan; de aanroeper moet dat tonen of loggen en mag de lijst niet als volledig behandelen.
 */
data class BegrensdeLijst<T>(
    val items: List<T>,
    val afgekapt: Boolean,
)