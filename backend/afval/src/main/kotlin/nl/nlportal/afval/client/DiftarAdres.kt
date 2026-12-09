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

/**
 * Het adres waarvan Diftar ledigingen of stortingen geeft: of de adresvelden ([Adresvelden]), of de identificatie van het
 * verblijfsobject ([Verblijfsobject]), nooit beide. Een adres hoort bij een persoon: de [toString] van een adresvorm noemt daarom
 * geen postcode, huisnummer, huisletter, toevoeging of identificatie, en een weigering bij constructie noemt de waarde evenmin.
 */
sealed interface DiftarAdres

/**
 * Een adres met postcode, huisnummer en optioneel huisletter en huisnummertoevoeging. De postcode wordt bij constructie
 * genormaliseerd (hoofdletters, alle witruimte eruit); een huisnummer kleiner dan 1 wordt geweigerd. Ook `copy` is privé, zodat
 * er geen ongenormaliseerde postcode langs de constructor komt.
 */
@ConsistentCopyVisibility
data class Adresvelden private constructor(
    val postcode: String,
    val huisnummer: Int,
    val huisletter: String? = null,
    val huisnummertoevoeging: String? = null,
) : DiftarAdres {
    init {
        require(huisnummer >= 1) { "Het huisnummer is kleiner dan 1" }
    }

    /** Noemt geen adresonderdeel: dit zijn persoonsgegevens en die horen niet in een log of foutmelding. */
    override fun toString() = "Adresvelden(***)"

    companion object {
        /** Bouwt het adres met een genormaliseerde postcode (` 1234ab ` wordt `1234AB`). */
        operator fun invoke(
            postcode: String,
            huisnummer: Int,
            huisletter: String? = null,
            huisnummertoevoeging: String? = null,
        ): Adresvelden = Adresvelden(postcode.filterNot(Char::isWhitespace).uppercase(), huisnummer, huisletter, huisnummertoevoeging)
    }
}

/** Een adres aangeduid met de identificatie van het verblijfsobject (16 cijfers), zonder adresvelden. */
data class Verblijfsobject(
    val identificatie: String,
) : DiftarAdres {
    /** Noemt de identificatie niet: daarmee is het adres van een persoon te vinden. */
    override fun toString() = "Verblijfsobject(***)"
}