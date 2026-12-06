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

import nl.nlportal.core.frontend.domain.ModuleStatus
import nl.nlportal.core.tenancy.Oin

/**
 * De gezondheid van een module die aan staat voor de tenant [Oin]: de naad voor een toekomstige gezondheidscontrole (#663).
 * Zolang die er niet is, is elke module die aan staat `up` ([ALTIJD_UP]); een module die uit staat is altijd `unknown`.
 */
fun interface ModuleGezondheid {
    fun status(
        module: String,
        oin: Oin,
    ): ModuleStatus

    companion object {
        val ALTIJD_UP = ModuleGezondheid { _, _ -> ModuleStatus.UP }
    }
}
