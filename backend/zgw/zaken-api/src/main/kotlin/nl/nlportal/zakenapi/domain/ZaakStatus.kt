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
import java.util.UUID

data class ZaakStatus(
    val url: String,
    val uuid: UUID,
    val datumStatusGezet: String,
    val zaak: String,
    val statustype: String,
    /** De sleutel van de bron waaruit de status komt, door de bron zelf gezet (ZB-Z3); een antwoord kan het niet zetten. */
    @field:JsonIgnore override val bron: BronSleutel? = null,
) : BronGebonden<ZaakStatus> {
    override fun metBron(bron: BronSleutel): ZaakStatus = copy(bron = bron)
}