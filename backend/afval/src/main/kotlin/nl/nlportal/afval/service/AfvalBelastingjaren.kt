/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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

/**
 * De belastingjaren waarover de ingelogde burger Afvalverbruik kan vragen (ticket #930): van [eerste] tot en met [laatste],
 * met `eerste` = max(huidig jaar − 2, jaar van de inschrijfdatum) en `laatste` = het huidige jaar.
 */
data class AfvalBelastingjaren(
    val eerste: Int,
    val laatste: Int,
)