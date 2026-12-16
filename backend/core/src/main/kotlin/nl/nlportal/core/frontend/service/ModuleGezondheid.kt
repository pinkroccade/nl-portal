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
package nl.nlportal.core.frontend.service

import nl.nlportal.core.frontend.domain.ModuleGezondheidStatus
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.modulestatus.Oorzaak
import nl.nlportal.core.tenancy.Oin

/**
 * De gezondheid van een module die aan staat voor de tenant [Oin]: de naad voor een toekomstige gezondheidscontrole (#663).
 * Standaard komt hij uit het register van de laatste echte requests, via de bronnen van de module ([uitRegister]); een module die uit staat is altijd `unknown`.
 */
fun interface ModuleGezondheid {
    fun status(
        module: String,
        oin: Oin,
    ): ModuleGezondheidStatus

    companion object {
        val ALTIJD_UP = ModuleGezondheid { _, _ -> ModuleGezondheidStatus.UP }

        /**
         * De gezondheid uit de passieve stand per tenant en bron (`ModuleStatusRegistry`). Het register legt de stand vast onder de bron
         * (de eerste parameter van `register.current`, bijvoorbeeld `zakenapi`), de frontend vraagt op de modulenaam van de gate
         * (`zaken`). De koppeling ertussen is [ModuleFlag.bronnen] van de module in [modules]: de gezondheid is het slechtste van alle
         * API's van al die bronnen, dus één falende API (openproduct heeft er drie) telt.
         *
         * Alleen een API die bij de laatste aanroep onbereikbaar was of de toegang weigerde (`UNREACHABLE`, `TOEGANG_GEWEIGERD`) maakt de
         * module `degraded`. Een bron zonder aanroep (geen stand) is geen storing, en `NOT_CONFIGURED` leest als `up`: de gate zet zo'n
         * module al op uit (`unknown`) en de frontend toont geen storing voor een koppeling die de gemeente niet heeft. Een module zonder
         * bekende bronnen is `up`.
         */
        fun uitRegister(
            modules: () -> List<ModuleFlag>,
            registry: () -> ModuleStatusRegistry,
        ) = ModuleGezondheid { module, oin ->
            val bronnen =
                modules()
                    .filter { it.module == module }
                    .flatMap { it.bronnen }
                    .toSet()
            val verstoord =
                bronnen.isNotEmpty() &&
                    registry()
                        .snapshot()
                        .filter { it.module in bronnen }
                        .flatMap { it.oins }
                        .filter { it.oin == oin.value }
                        .flatMap { it.apis }
                        .any { !it.bereikbaar && it.laatsteFout?.oorzaak != Oorzaak.NOT_CONFIGURED }
            if (verstoord) ModuleGezondheidStatus.DEGRADED else ModuleGezondheidStatus.UP
        }
    }
}