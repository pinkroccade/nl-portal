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
import nl.nlportal.core.koppeling.BegrensdeLijst
import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.get

/**
 * De client op de Diftar Ledigingen API (`GET /ledigingen` en `GET /stortingen`), via de koppeling `afval` van de huidige tenant.
 * De tenant volgt uit de context van het request; zonder tenant of zonder die koppeling faalt een aanroep gesloten.
 *
 * De client leest de pagina's met de pager van core ([KoppelingClient.pagesTotGrensOfNull]): die volgt de `next`-links van de bron (alleen onder de
 * basis-URL van de koppeling) tot [MAX_PAGINAS] pagina's. Alleen een 404 op de eerste pagina betekent dat de bron het adres niet kent
 * ([DiftarUitkomst.AdresOnbekend]); een bron met meer pagina's is [DiftarUitkomst.Afgekapt] en de service kiest wat dat betekent. Elke
 * andere fout gaat als [nl.nlportal.core.koppeling.KoppelingException] door en wordt nooit een lege lijst.
 */
class DiftarClient(
    private val register: KoppelingRegister,
) {
    suspend fun ledigingen(
        adres: DiftarAdres,
        periode: DiftarPeriode,
    ): DiftarUitkomst<Lediging> = haal(LEDIGINGEN, adres, periode) { client, pad, query -> client.get<LedigingenAntwoord>(pad, query) }

    suspend fun stortingen(
        adres: DiftarAdres,
        periode: DiftarPeriode,
    ): DiftarUitkomst<Storting> = haal(STORTINGEN, adres, periode) { client, pad, query -> client.get<StortingenAntwoord>(pad, query) }

    /** De eerste pagina gaat naar [pad] met de query; een vervolgpagina volgt de `next`-link letterlijk, zonder eigen query. */
    private suspend fun <T : Any, P : DiftarPagina<T>> haal(
        pad: String,
        adres: DiftarAdres,
        periode: DiftarPeriode,
        pagina: suspend (client: KoppelingClient, pad: String, query: Map<String, List<String>>) -> P,
    ): DiftarUitkomst<T> {
        // De callback bewaart de client niet (ArchUnit: geen KoppelingClient in een veld, ook niet als lambda-capture): hij vraagt hem per pagina op.
        val lijst =
            register.current(AfvalKoppeling.NAAM).pagesTotGrensOfNull(MAX_PAGINAS) { _, volgende ->
                val client = register.current(AfvalKoppeling.NAAM)
                if (volgende == null) pagina(client, pad, adres.query(periode)) else pagina(client, volgende, emptyMap())
            }
        return when (lijst) {
            null -> DiftarUitkomst.AdresOnbekend
            is BegrensdeLijst.Volledig -> DiftarUitkomst.Gevonden(lijst.items)
            is BegrensdeLijst.Afgekapt -> DiftarUitkomst.Afgekapt
        }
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
        /** Het maximum aantal pagina's per aanroep; heeft de bron er meer, dan is de uitkomst [DiftarUitkomst.Afgekapt]. */
        const val MAX_PAGINAS = 10

        private const val LEDIGINGEN = "ledigingen"
        private const val STORTINGEN = "stortingen"

        /** De paginagrootte is het maximum van de bron (1..200), zodat een jaar in weinig aanroepen past. */
        private const val PAGE_SIZE = 200
    }
}