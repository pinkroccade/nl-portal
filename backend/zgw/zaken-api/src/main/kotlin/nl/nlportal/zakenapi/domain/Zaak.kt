/*
 * Copyright 2015-2023 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.zakenapi.domain

import com.fasterxml.jackson.annotation.JsonIgnore
import java.time.LocalDate
import java.util.UUID

data class Zaak(
    val uuid: UUID,
    val url: String,
    val identificatie: String,
    val omschrijving: String,
    val zaaktype: String,
    val startdatum: LocalDate,
    val einddatum: LocalDate?,
    val status: String?,
    val resultaat: String? = null,
    /** Het RSIN van de organisatie die de zaak vastlegde; de bron kan het weglaten. */
    val bronorganisatie: String? = null,
    /**
     * De sleutel van de bron waaruit de zaak komt, door de bron zelf gezet na het lezen (ZB-Z3). Een antwoord van de bron kan dit veld
     * nooit zetten, ook niet met een veld van dezelfde naam.
     */
    @field:JsonIgnore override val bron: BronSleutel? = null,
) : BronGebonden<Zaak> {
    override fun metBron(bron: BronSleutel): Zaak = copy(bron = bron)

    /** De verwijzing naar deze zaak; een zaak die niet door een bron is gelezen heeft er geen en dat is een fout. */
    @get:JsonIgnore
    val referentie: ZaakReferentie
        get() = ZaakReferentie(vereisteBron, uuid)

    override fun toString(): String = "Zaak(uuid=$uuid, bron=$bron)"
}