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
package nl.nlportal.openklant.autoconfigure

import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.openklant.tenant.OpenKlantConfiguratie
import nl.nlportal.openklant.tenant.OpenKlantTenantConfiguratie
import org.springframework.beans.factory.InitializingBean

/**
 * Weigert het opstarten als de OpenKlant-module aan staat en geen enkele tenant `modules.openklant` heeft, of als een tenant
 * `modules.openklant` heeft zonder de koppeling `openklant` waarlangs de klantinteracties lopen: elke aanroep zou dan pas bij het
 * eerste verzoek falen. De melding noemt het OIN en de sleutels in het tenantbestand, nooit een waarde.
 */
class OpenKlantKoppelingControle(
    private val directory: TenantDirectory,
) : InitializingBean {
    override fun afterPropertiesSet() {
        val metOpenKlant = directory.tenants.filter { it.module(OpenKlantConfiguratie::class) != null }
        check(metOpenKlant.isNotEmpty()) {
            "De OpenKlant-module staat aan (nl-portal.config.openklant2.enabled), maar geen enkele tenant heeft modules.${OpenKlantTenantConfiguratie.NAAM} " +
                "in het tenantbestand. Voeg die toe of zet de module uit."
        }
        metOpenKlant.firstOrNull { OpenKlantTenantConfiguratie.KOPPELING !in it.koppelingen }?.let {
            error(
                "Tenant ${it.oin.value} heeft modules.${OpenKlantTenantConfiguratie.NAAM}, maar niet de koppeling koppelingen.${OpenKlantTenantConfiguratie.KOPPELING} " +
                    "waarlangs de klantinteracties lopen. Voeg die toe aan het tenantbestand.",
            )
        }
    }
}