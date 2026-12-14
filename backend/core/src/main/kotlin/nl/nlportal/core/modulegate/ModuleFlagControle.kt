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
package nl.nlportal.core.modulegate

import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.SmartInitializingSingleton

/**
 * Weigert het opstarten bij een [ModuleFlag] zonder [ModuleFlag.bronnen] die niet uitdrukkelijk [ModuleFlag.zonderBronnen] zegt.
 * Zonder bronnen leest een module in de frontend als `up`, ook bij een storing (#1175): een vergeten `bronnen` valt zo bij het opstarten
 * op in plaats van in productie (#1189).
 */
class ModuleFlagControle(
    private val modules: ObjectProvider<ModuleFlag>,
) : SmartInitializingSingleton {
    override fun afterSingletonsInstantiated() = controleer(modules.orderedStream().toList())

    companion object {
        fun controleer(modules: List<ModuleFlag>) {
            val fouten =
                modules.mapNotNull { flag ->
                    when {
                        flag.bronnen.isEmpty() && !flag.zonderBronnen -> {
                            "ModuleFlag '${flag.module}' heeft geen bronnen; zet de modulenamen waaronder zijn koppelingen hun status vastleggen in `bronnen`, " +
                                "of zeg met `zonderBronnen = true` dat de module er geen heeft"
                        }

                        flag.bronnen.isNotEmpty() && flag.zonderBronnen -> {
                            "ModuleFlag '${flag.module}' noemt bronnen en zegt tegelijk `zonderBronnen = true`; kies een van beide"
                        }

                        else -> {
                            null
                        }
                    }
                }
            check(fouten.isEmpty()) { fouten.joinToString("; ") + " (#1189)" }
        }
    }
}