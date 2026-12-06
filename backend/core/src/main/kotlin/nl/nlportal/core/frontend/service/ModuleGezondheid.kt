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
import nl.nlportal.core.modulestatus.ModuleState
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.tenancy.Oin

/**
 * De gezondheid van een module die aan staat voor de tenant [Oin]: de naad voor een toekomstige gezondheidscontrole (#663).
 * Standaard komt hij uit het register van de laatste echte requests ([uitRegister]); een module die uit staat is altijd `unknown`.
 */
fun interface ModuleGezondheid {
    fun status(
        module: String,
        oin: Oin,
    ): ModuleGezondheidStatus

    companion object {
        val ALTIJD_UP = ModuleGezondheid { _, _ -> ModuleGezondheidStatus.UP }

        /** De gezondheid uit de passieve stand per tenant en module (`ModuleStatusRegistry`): verstoord (`DEGRADED`) is `degraded`, al het andere `up`. */
        fun uitRegister(registry: () -> ModuleStatusRegistry) =
            ModuleGezondheid { module, oin ->
                val verstoord =
                    registry()
                        .snapshot()
                        .firstOrNull { it.module == module }
                        ?.oins
                        ?.firstOrNull { it.oin == oin.value }
                        ?.status == ModuleState.DEGRADED
                if (verstoord) ModuleGezondheidStatus.DEGRADED else ModuleGezondheidStatus.UP
            }
    }
}