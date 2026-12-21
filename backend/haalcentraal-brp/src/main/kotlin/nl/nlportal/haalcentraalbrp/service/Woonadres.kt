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

import java.time.LocalDate
import java.time.Year
import java.time.YearMonth

/**
 * Het binnenlandse woonadres van een burger zoals de BRP het kent (ticket #930): een verblijfplaats van het type `Adres` met
 * functie `W`, met postcode en huisnummer. De BRP-module rondt niets af en beslist niets over afval; een aanvang adreshouding die
 * de BRP alleen bij benadering kent, blijft bij benadering ([AanvangAdreshouding]).
 *
 * De [toString] noemt geen enkel veld: een adres hoort bij een persoon en is een persoonsgegeven.
 */
data class Woonadres(
    /** De officiële straatnaam, of de korte straatnaam als de BRP geen officiële geeft. */
    val straat: String?,
    val huisnummer: Int,
    val huisletter: String?,
    val huisnummertoevoeging: String?,
    val postcode: String,
    val woonplaats: String?,
    /** De identificatie van het Verblijfsobject (16 cijfers), als de BRP die geeft. */
    val verblijfsobjectIdentificatie: String?,
    val aanvangAdreshouding: AanvangAdreshouding,
    /** De code (CBS, vier cijfers) van de gemeente van inschrijving; `null` als de BRP die niet geeft. Een module vergelijkt haar met de gemeentecode van de tenant. */
    val gemeenteVanInschrijving: String? = null,
) {
    override fun toString() = "Woonadres(***)"
}

/**
 * De datum aanvang adreshouding (de Inschrijfdatum op het adres) in de vorm waarin de BRP haar kent: een volledige datum, een
 * jaar en maand, alleen een jaar, of onbekend. Elke vorm noemt de waarde niet in zijn [toString]: een Inschrijfdatum is een
 * persoonsgegeven.
 */
sealed interface AanvangAdreshouding {
    data class Datum(
        val datum: LocalDate,
    ) : AanvangAdreshouding {
        override fun toString() = "Datum(***)"
    }

    data class JaarMaand(
        val jaarMaand: YearMonth,
    ) : AanvangAdreshouding {
        override fun toString() = "JaarMaand(***)"
    }

    data class Jaar(
        val jaar: Year,
    ) : AanvangAdreshouding {
        override fun toString() = "Jaar(***)"
    }

    data object Onbekend : AanvangAdreshouding
}