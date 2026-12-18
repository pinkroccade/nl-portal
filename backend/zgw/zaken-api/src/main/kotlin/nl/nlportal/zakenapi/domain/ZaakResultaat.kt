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
import nl.nlportal.catalogiapi.domain.ResultaatType
import nl.nlportal.catalogiapi.service.CatalogiApiService

data class ZaakResultaat(
    val uuid: UUID,
    val url: String,
    val zaak: String,
    val toelichting: String? = null,
    val resultaattype: String,
    /** De sleutel van de bron waaruit het resultaat komt, door de bron zelf gezet (ZB-Z3); een antwoord kan het niet zetten. */
    @field:JsonIgnore override val bron: BronSleutel? = null,
) : BronGebonden<ZaakResultaat> {
    override fun metBron(bron: BronSleutel): ZaakResultaat = copy(bron = bron)

    suspend fun resultaattype(
        catalogiApiService: CatalogiApiService,
    ): ResultaatType =
        catalogiApiService.getResultaatType(
            resultaatTypeUrl = resultaattype,
        )
}