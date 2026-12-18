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
package nl.nlportal.bff

/**
 * Normaliseert het nummer van de burger uit het claimcontract (ADR 0035): de claim `nin` samen met `nin_type`. Eén generieke functie
 * voor elk inlogmiddel; de BFF kent het formaat uit de Logius-standaard (`<sectorcode>:<nummer>`), niet het begrip "DigiD".
 *
 *  1. `nin_type` moet een bekend type zijn (nu `BSN`, zoals Signicat het levert); anders [Uitkomst.OnbekendType];
 *  2. is `nin` van de vorm `<sectorcode>:<nummer>`, dan wordt de sectorcode gestript, mits hij precies bij het type past
 *     (`s00000000` hoort bij `BSN`); een andere, lege of dubbele sectorcode is [Uitkomst.Ongeldig]. Een schoon `nin` (zonder sectorcode, zoals
 *     een OIDC-bron het levert) blijft zoals het is;
 *  3. daarna de controle van het type: bij `BSN` negen cijfers met geldige elfproef.
 *
 * De uitkomst bevat nooit de invoer behalve in het geslaagde geval: de waarde komt niet in een reden, event of logregel.
 */
internal object NinNormalisatie {
    /** De uitkomst van de normalisatie. */
    sealed interface Uitkomst {
        /** Een geldig BSN, zonder sectorcode. */
        data class Bsn(
            val nummer: String,
        ) : Uitkomst

        /** `nin_type` ontbreekt, is geen tekst of is geen bekend type. */
        data object OnbekendType : Uitkomst

        /** `nin` ontbreekt, is geen tekst, heeft een sectorcode die niet bij het type past, of faalt de controle van het type. */
        data object Ongeldig : Uitkomst
    }

    /** De waarde van `nin_type` voor een BSN (de schrijfwijze van het contract, hoofdlettergevoelig). */
    const val TYPE_BSN = "BSN"

    /** DigiD-sectorcode van een BSN; andere sectorcodes horen bij andere nummers (pseudoniem, onderwijsnummer). */
    const val SECTORCODE_BSN = "s00000000"

    private const val SCHEIDING = ':'

    /** Per bekend `nin_type` de sectorcode die erbij past. */
    private val SECTORCODES = mapOf(TYPE_BSN to SECTORCODE_BSN)

    fun normaliseer(
        nin: Any?,
        ninType: Any?,
    ): Uitkomst {
        val type = ninType as? String
        val sectorcode = SECTORCODES[type] ?: return Uitkomst.OnbekendType
        val waarde = nin as? String ?: return Uitkomst.Ongeldig
        val nummer =
            if (SCHEIDING in waarde) {
                if (waarde.substringBefore(SCHEIDING) != sectorcode) return Uitkomst.Ongeldig
                waarde.substringAfter(SCHEIDING)
            } else {
                waarde
            }
        return if (geldigBsn(nummer)) Uitkomst.Bsn(nummer) else Uitkomst.Ongeldig
    }

    /** Negen cijfers met de elfproef: 9x1 + 8x2 + ... + 2x8 - 1x9 is deelbaar door 11 (en niet nul). */
    fun geldigBsn(nummer: String): Boolean {
        if (nummer.length != 9 || !nummer.all { it in '0'..'9' }) return false
        val som = (0 until 9).sumOf { i -> (nummer[i] - '0') * (if (i == 8) -1 else 9 - i) }
        return som % 11 == 0 && nummer != "000000000"
    }
}