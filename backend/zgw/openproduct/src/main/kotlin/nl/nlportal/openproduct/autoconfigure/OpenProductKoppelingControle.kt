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
package nl.nlportal.openproduct.autoconfigure

import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.openproduct.tenant.OpenProductConfiguratie
import nl.nlportal.openproduct.tenant.OpenProductTenantConfiguratie
import org.springframework.beans.factory.InitializingBean

/**
 * Weigert het opstarten als de OpenProduct-module aan staat en geen enkele tenant `modules.openproduct` heeft, of als een tenant
 * `modules.openproduct` heeft zonder de koppelingen voor de Producten en Producttypen API: elke aanroep zou dan pas bij het eerste verzoek
 * falen. De melding noemt het OIN en de sleutels in het tenantbestand, nooit een waarde.
 */
class OpenProductKoppelingControle(
    private val directory: TenantDirectory,
) : InitializingBean {
    override fun afterPropertiesSet() {
        val metOpenProduct = directory.tenants.filter { it.module(OpenProductConfiguratie::class) != null }
        check(metOpenProduct.isNotEmpty()) {
            "De OpenProduct-module staat aan (nl-portal.config.openproduct.enabled), maar geen enkele tenant heeft modules.${OpenProductTenantConfiguratie.NAAM} " +
                "in het tenantbestand. Voeg die toe of zet de module uit."
        }
        metOpenProduct.forEach { tenant ->
            listOf(OpenProductTenantConfiguratie.KOPPELING, OpenProductTenantConfiguratie.KOPPELING_PRODUCTTYPEN)
                .firstOrNull { it !in tenant.koppelingen }
                ?.let {
                    error(
                        "Tenant ${tenant.oin.value} heeft modules.${OpenProductTenantConfiguratie.NAAM}, maar niet de koppeling koppelingen.$it. " +
                            "Voeg die toe aan het tenantbestand.",
                    )
                }
        }
    }
}