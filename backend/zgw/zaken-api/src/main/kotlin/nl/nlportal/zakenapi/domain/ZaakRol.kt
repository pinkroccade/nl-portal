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

import java.util.UUID

/**
 * Een rol van een zaak. De identificatievelden dienen alleen het rol-nafilter van een leesbron (ZB-Z4, [nl.nlportal.zakenapi.service.RolControle]);
 * ze ontbreken in een antwoord dat ze niet noemt, en een rol zonder ze geeft dan nooit toegang.
 *
 * @property omschrijvingGeneriek de generieke rol-omschrijving, bijvoorbeeld `initiator`.
 * @property betrokkeneIdentificatie de identificatie van de betrokkene zoals de bron haar teruggeeft; de sleutels verschillen per
 * betrokkenetype en per bron (plat of onder een type-sleutel), de [nl.nlportal.zakenapi.service.RolControle] zoekt op beide plaatsen.
 */
data class ZaakRol(
    val uuid: UUID,
    val zaak: String,
    val omschrijvingGeneriek: String? = null,
    val betrokkeneIdentificatie: Map<String, Any?>? = null,
)