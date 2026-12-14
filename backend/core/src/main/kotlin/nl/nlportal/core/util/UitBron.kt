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
package nl.nlportal.core.util

/**
 * Een waarde die een bron hoort te leveren. Ontbreekt ze, dan is het antwoord onbruikbaar: de melding noemt wat er ontbreekt en
 * nooit de waarde zelf. Bewust geen inline-functie, zodat de controle op één plek staat en getest is.
 */
fun <T : Any> T?.uitBron(omschrijving: String): T = this ?: throw IllegalStateException(omschrijving)
