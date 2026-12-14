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
package nl.nlportal.afval.client

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import nl.nlportal.core.koppeling.Pagina

/** De antwoordvorm van een pagina uit Diftar: de HAL-links, de items en de `next`-link zolang er een volgende pagina is. */
internal interface DiftarPagina<T> : Pagina<T> {
    val links: DiftarLinks

    /** De absolute URL van de volgende pagina, of `null` op de laatste pagina. */
    @get:JsonIgnore
    override val next: String?
        get() = links.next?.href
}

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class LedigingenAntwoord(
    @JsonProperty("_links")
    override val links: DiftarLinks,
    @JsonProperty("ledigingen")
    override val items: List<Lediging>,
) : DiftarPagina<Lediging>

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class StortingenAntwoord(
    @JsonProperty("_links")
    override val links: DiftarLinks,
    @JsonProperty("stortingen")
    override val items: List<Storting>,
) : DiftarPagina<Storting>

/** De `next`-link van Diftar; de andere links (`self`, ...) heeft de client niet nodig. */
@JsonIgnoreProperties(ignoreUnknown = true)
internal data class DiftarLinks(
    val next: DiftarLink?,
)

internal data class DiftarLink(
    val href: String,
)