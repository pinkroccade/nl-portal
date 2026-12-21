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
package nl.nlportal.haalcentraalbrp.service

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.LocalDate

/**
 * Het antwoord van `/personen` voor de bevraging van het [Woonadres]: alleen de velden die het Woonadres nodig heeft. Dit model
 * staat los van [nl.nlportal.haalcentraalbrp.domain.brp.BrpPersoon], dat publiek is in het GraphQL-schema van Mijn gegevens.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
internal data class WoonadresAntwoord(
    val personen: List<WoonadresPersoon> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class WoonadresPersoon(
    val verblijfplaats: WoonadresVerblijfplaats? = null,
    val gemeenteVanInschrijving: WoonadresGemeente? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class WoonadresGemeente(
    val code: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class WoonadresVerblijfplaats(
    val type: String? = null,
    val functieAdres: WoonadresFunctieAdres? = null,
    val adresseerbaarObjectIdentificatie: String? = null,
    val datumVan: WoonadresDatum? = null,
    val verblijfadres: WoonadresAdres? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class WoonadresFunctieAdres(
    val code: String? = null,
)

/**
 * Een BRP-datum in elk van haar vormen (`Datum`, `JaarMaandDatum`, `JaarDatum`, `DatumOnbekend`); `type` zegt welke velden er
 * waarde hebben.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
internal data class WoonadresDatum(
    val type: String? = null,
    val datum: LocalDate? = null,
    val jaar: Int? = null,
    val maand: Int? = null,
    val onbekend: Boolean? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class WoonadresAdres(
    val officieleStraatnaam: String? = null,
    val korteStraatnaam: String? = null,
    val huisnummer: Int? = null,
    val huisletter: String? = null,
    val huisnummertoevoeging: String? = null,
    val postcode: String? = null,
    val woonplaats: String? = null,
)