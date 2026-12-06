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

import nl.nlportal.afval.AfvalKoppeling
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.koppeling.get
import nl.nlportal.core.koppeling.nietGevondenAlsNull

/**
 * De client op de Diftar Ledigingen API (`GET /ledigingen` en `GET /stortingen`), via de koppeling `afval` van de huidige tenant.
 * De tenant volgt uit de context van het request; zonder tenant of zonder die koppeling faalt een aanroep gesloten.
 *
 * De client volgt de `next`-links van de bron tot [MAX_PAGINAS] pagina's. Alleen een 404 op de eerste pagina betekent dat de bron het
 * adres niet kent ([DiftarUitkomst.AdresOnbekend]); elke andere fout gaat als [nl.nlportal.core.koppeling.KoppelingException] door
 * en wordt nooit een lege lijst.
 */
class DiftarClient(
    private val register: KoppelingRegister,
) {
    suspend fun ledigingen(
        adres: DiftarAdres,
        periode: DiftarPeriode,
    ): DiftarUitkomst<Lediging> = haal(LEDIGINGEN, adres, periode) { pad, query -> register.current(AfvalKoppeling.NAAM).get<LedigingenAntwoord>(pad, query) }

    suspend fun stortingen(
        adres: DiftarAdres,
        periode: DiftarPeriode,
    ): DiftarUitkomst<Storting> = haal(STORTINGEN, adres, periode) { pad, query -> register.current(AfvalKoppeling.NAAM).get<StortingenAntwoord>(pad, query) }

    /** De eerste pagina gaat naar [pad] met de query; een vervolgpagina volgt de `next`-link letterlijk, zonder eigen query. */
    private suspend fun <T : Any, P : DiftarPagina<T>> haal(
        pad: String,
        adres: DiftarAdres,
        periode: DiftarPeriode,
        pagina: suspend (pad: String, query: Map<String, List<String>>) -> P,
    ): DiftarUitkomst<T> {
        val items = mutableListOf<T>()
        var volgende: String? = pad
        var paginas = 0
        while (volgende != null) {
            // Er is nog een next-link na de laatste toegestane pagina: die wordt niet meer opgehaald.
            if (paginas == MAX_PAGINAS) throw DiftarPaginaLimietException()
            paginas++
            val antwoord =
                if (paginas == 1) {
                    nietGevondenAlsNull { pagina(pad, adres.query(periode)) } ?: return DiftarUitkomst.AdresOnbekend
                } else {
                    pagina(volgende, emptyMap())
                }
            items += antwoord.items
            volgende = antwoord.next
        }
        return DiftarUitkomst.Gevonden(items)
    }

    /** De query van de eerste aanroep: de adresvelden van de vorm van het adres, de periode en de paginagrootte; nog geen `page`. */
    private fun DiftarAdres.query(periode: DiftarPeriode): Map<String, List<String>> {
        val adresquery =
            when (this) {
                is Adresvelden -> {
                    buildMap {
                        put("postcode", listOf(postcode))
                        put("huisnummer", listOf(huisnummer.toString()))
                        if (!huisletter.isNullOrBlank()) put("huisletter", listOf(huisletter))
                        if (!huisnummertoevoeging.isNullOrBlank()) put("huisnummertoevoeging", listOf(huisnummertoevoeging))
                    }
                }

                is Verblijfsobject -> {
                    mapOf("verblijfsobjectIdentificatie" to listOf(identificatie))
                }
            }
        return adresquery +
            mapOf(
                "vanaf" to listOf(periode.vanaf.toString()),
                "totEnMet" to listOf(periode.totEnMet.toString()),
                "pageSize" to listOf(PAGE_SIZE.toString()),
            )
    }

    companion object {
        /** Het maximum aantal pagina's per aanroep; vraagt de bron er meer, dan volgt een [DiftarPaginaLimietException]. */
        const val MAX_PAGINAS = 10

        private const val LEDIGINGEN = "ledigingen"
        private const val STORTINGEN = "stortingen"

        /** De paginagrootte is het maximum van de bron (1..200), zodat een jaar in weinig aanroepen past. */
        private const val PAGE_SIZE = 200
    }
}