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

/**
 * Wat Diftar gaf voor een adres: de items ([Gevonden], ook bij een lege lijst) of het adres is niet bekend bij de bron
 * ([AdresOnbekend]). Een bronfout is geen uitkomst maar een [nl.nlportal.core.koppeling.KoppelingException].
 */
sealed interface DiftarUitkomst<out T> {
    data class Gevonden<T>(
        val items: List<T>,
    ) : DiftarUitkomst<T>

    /** De bron kent het adres of het verblijfsobject niet (een 404 op de eerste pagina). */
    data object AdresOnbekend : DiftarUitkomst<Nothing>
}