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
package nl.nlportal.core.tenancy

import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.core.env.Environment

/**
 * Meldt dat de oude opstartschakelaars `nl-portal.config.<module>.enabled` zijn vervallen (#162). Een module staat nu per tenant en per
 * request aan via de permission-flag `permission.<module>.enabled` (de centrale gate); een oude schakelaar die nog gezet is, zou stil
 * niets meer doen, dus het opstarten weigert. De melding noemt de sleutel en de flag, nooit een waarde.
 *
 * De virusscan (`nl-portal.config.virusscan.clamav.enabled`) staat hier niet bij: dat is bedrading die bij het opstarten vastligt.
 */
object VervallenSchakelaars {
    /** Oude sleutel (onder `nl-portal.config`) en de modulenaam van de flag die hem vervangt; `null`: de module heeft geen eigen flag. */
    private val SCHAKELAARS: Map<String, String?> =
        mapOf(
            "objectenapi" to null,
            "catalogiapi" to null,
            "zakenapi" to "zaken",
            "besluitenapi" to "besluiten",
            "documentenapis" to "documentenapis",
            "taak" to "taak",
            "openproduct" to "openproduct",
            "openklant2" to "openklant",
            "verificatie" to null,
            "kvk" to "kvk",
            "haalcentraal-brp" to "haalcentraal-brp",
            "berichten" to "berichten",
        )

    fun controleer(environment: Environment) {
        val binder = Binder.get(environment)
        val gezet =
            SCHAKELAARS.filter { (oud, _) -> binder.bind("nl-portal.config.$oud.enabled", Bindable.of(String::class.java)).isBound }
        check(gezet.isEmpty()) {
            gezet.entries.joinToString(prefix = "De oude module-schakelaars zijn vervallen: ", separator = "; ") {
                val flag = it.value?.let { naam -> "wordt de permission-flag 'permission.$naam.enabled'" } ?: "heeft geen vervanger: de module is bruikbaar zodra de tenant haar koppeling en gegevens in het tenantbestand heeft"
                "'nl-portal.config.${it.key}.enabled' $flag"
            } + ". Verwijder de oude instellingen (ook als omgevingsvariabele)."
        }
    }
}