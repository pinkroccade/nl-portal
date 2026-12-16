/*
 * Copyright 2015-2024 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.openklant.client

import nl.nlportal.core.koppeling.KoppelingClient
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.util.uitBron
import nl.nlportal.openklant.client.path.KlantInteractiesPath
import nl.nlportal.openklant.tenant.OpenKlantTenantConfiguratie
import kotlin.reflect.full.primaryConstructor

/**
 * De Klantinteracties API van de huidige tenant. De bron (URL en authenticatie) komt per aanroep uit het [KoppelingRegister] en volgt
 * de tenant uit de context; een aanroep gaat dus nooit naar de bron van een andere tenant. Er wordt niets per tenant bewaard.
 */
class OpenKlant2KlantinteractiesClient(
    private val register: KoppelingRegister,
) {
    inline fun <reified P : KlantInteractiesPath> path(): P = P::class.primaryConstructor.uitBron("${P::class.simpleName} heeft geen primaire constructor").call(this)

    // De client wordt per aanroep opgehaald en nooit bewaard: hij hoort bij één tenant.
    internal suspend fun koppeling(): KoppelingClient = register.current(MODULE)

    companion object {
        /** Modulenaam en naam van de koppeling in het tenantbestand. */
        const val MODULE = OpenKlantTenantConfiguratie.KOPPELING

        /** Wat OpenKlant vraagt voor de coördinaten van geometrie; stond voorheen als standaardheader op de client. */
        val CRS_HEADERS = mapOf("Accept-Crs" to "EPSG:4326", "Content-Crs" to "EPSG:4326")
    }
}