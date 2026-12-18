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
package nl.nlportal.machtigingsbereik

import java.util.UUID

/**
 * Wat een gebruiker mag zien: de zaak-, taak- en producttypen. Een `null` bij [zaaktypen], [taaktypen] of [producttypen] betekent
 * onbeperkt; een lege verzameling betekent niets. Toetsen en filteren doe je met de `staatToe*`- en `filter*`-methoden; de
 * verzamelingen zijn er voor wie het bereik als zoekfilter naar een bron moet sturen.
 */
sealed interface Bereik {
    val zaaktypen: Set<UUID>?
    val taaktypen: Set<String>?
    val producttypen: Set<UUID>?

    fun staatToeZaaktype(zaaktype: UUID) = zaaktypen?.contains(zaaktype) ?: true

    fun staatToeTaaktype(taaktype: String) = taaktypen?.contains(taaktype) ?: true

    fun staatToeProducttype(producttype: UUID) = producttypen?.contains(producttype) ?: true

    /** Waar als minstens een van de [gevraagde] zaaktypen is toegestaan; onbeperkt staat altijd toe, ook zonder gevraagde typen. */
    fun staatEenVanDeZaaktypenToe(gevraagde: Collection<UUID>) = zaaktypen == null || gevraagde.any(::staatToeZaaktype)

    /** Waar als minstens een van de [gevraagde] producttypen is toegestaan; onbeperkt staat altijd toe. */
    fun staatEenVanDeProducttypenToe(gevraagde: Collection<UUID>) = producttypen == null || gevraagde.any(::staatToeProducttype)

    /** De [gevraagde] zaaktypen die het bereik toestaat, in de gevraagde volgorde. */
    fun filterZaaktypen(gevraagde: Collection<UUID>): List<UUID> = gevraagde.filter(::staatToeZaaktype)

    fun filterTaaktypen(gevraagde: Collection<String>): List<String> = gevraagde.filter(::staatToeTaaktype)

    fun filterProducttypen(gevraagde: Collection<UUID>): List<UUID> = gevraagde.filter(::staatToeProducttype)

    /**
     * Het bereik zoals het voor één zaakbron geldt. Voor de hoofdbron gelden [zaaktypen]; voor een leesbron alleen de zaaktypen die
     * voor die bron zijn genoemd in `zaaktypenPerBron`, en bij een bron zonder regel niets: een leesbron valt nooit terug op
     * [zaaktypen] (ZB-M1). Een UUID die voor de ene bron is toegestaan, zegt niets over dezelfde UUID in een andere bron.
     */
    fun voorBron(
        sleutel: String,
        hoofdbron: Boolean,
    ): Bereik

    /** Geen beperking: een burger die voor zichzelf handelt, of een bedrijf met het bereik dat alles toestaat. */
    data object Onbeperkt : Bereik {
        override val zaaktypen: Set<UUID>? = null
        override val taaktypen: Set<String>? = null
        override val producttypen: Set<UUID>? = null

        override fun voorBron(
            sleutel: String,
            hoofdbron: Boolean,
        ): Bereik = this
    }

    /**
     * Alleen de genoemde typen; zonder typen staat het niets toe (zie [GEEN]). [zaaktypenPerBron] geeft per sleutel van een leesbron
     * de toegestane zaaktypen; [zaaktypen] geldt alleen voor de hoofdbron.
     */
    data class Beperkt(
        override val zaaktypen: Set<UUID> = emptySet(),
        override val taaktypen: Set<String> = emptySet(),
        override val producttypen: Set<UUID> = emptySet(),
        val zaaktypenPerBron: Map<String, Set<UUID>> = emptyMap(),
    ) : Bereik {
        override fun voorBron(
            sleutel: String,
            hoofdbron: Boolean,
        ): Bereik = if (hoofdbron) this else copy(zaaktypen = zaaktypenPerBron[sleutel].orEmpty())
    }

    companion object {
        /** Niets toegestaan: het bereik van een bedrijf zonder (geconfigureerd) machtigingsbereik. */
        val GEEN: Bereik = Beperkt()
    }
}