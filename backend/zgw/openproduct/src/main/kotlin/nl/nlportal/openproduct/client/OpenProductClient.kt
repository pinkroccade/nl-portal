/*
 * Copyright 2015-2025 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.openproduct.client

import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.util.uitBron
import nl.nlportal.openproduct.client.path.OpenProductPath
import nl.nlportal.openproduct.tenant.OpenProductTenantConfiguratie
import kotlin.reflect.full.primaryConstructor

/**
 * De Producten API van OpenProduct van de huidige tenant. De bron (URL en authenticatie) komt per aanroep uit het [KoppelingRegister] en
 * volgt de tenant uit de context; een aanroep gaat dus nooit naar de bron van een andere tenant. Er wordt niets per tenant bewaard.
 */
class OpenProductClient(
    private val register: KoppelingRegister,
) {
    inline fun <reified P : OpenProductPath> path(): P = P::class.primaryConstructor.uitBron("${P::class.simpleName} heeft geen primaire constructor").call(this)

    // De client wordt per aanroep opgehaald en nooit bewaard: hij hoort bij één tenant.
    internal suspend fun koppeling(): KoppelingClient = register.current(MODULE)

    companion object {
        /** Modulenaam en naam van de koppeling in het tenantbestand. */
        const val MODULE = OpenProductTenantConfiguratie.KOPPELING
    }
}