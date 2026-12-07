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
package nl.nlportal.afval.service

import nl.nlportal.afval.client.Lediging
import nl.nlportal.afval.client.Storting

/**
 * Het Afvalverbruik van het eigen woonadres in één belastingjaar (ticket #930): de ledigingen en stortingen tussen `vanaf`
 * en `totEnMet` van dat jaar. Met [inschrijfdatumOnvolledig] weet de weergave dat `vanaf` een afronding is van een
 * inschrijfdatum die de BRP alleen bij benadering kent (een jaar en maand, of alleen een jaar).
 *
 * De [toString] noemt het adres niet: een adres hoort bij een persoon en is een persoonsgegeven.
 */
data class AfvalVerbruik(
    val adres: AfvalAdres,
    val belastingjaar: Int,
    val ledigingen: List<Lediging>,
    val stortingen: List<Storting>,
    val inschrijfdatumOnvolledig: Boolean,
) {
    override fun toString() =
        "AfvalVerbruik(belastingjaar=$belastingjaar, ledigingen=${ledigingen.size}, stortingen=${stortingen.size}, " +
            "inschrijfdatumOnvolledig=$inschrijfdatumOnvolledig)"
}

/**
 * Het woonadres waarover de AfvalService Afvalverbruik gaf, alleen ter informatie voor de weergave. Het komt uit de BRP en is
 * nooit een invoer van de bevraging: de service bepaalt het adres zelf.
 *
 * De [toString] noemt geen enkel veld: een adres hoort bij een persoon en is een persoonsgegeven.
 */
data class AfvalAdres(
    val straat: String?,
    val huisnummer: Int,
    val huisletter: String?,
    val huisnummertoevoeging: String?,
    val postcode: String,
    val woonplaats: String?,
) {
    override fun toString() = "AfvalAdres(***)"
}