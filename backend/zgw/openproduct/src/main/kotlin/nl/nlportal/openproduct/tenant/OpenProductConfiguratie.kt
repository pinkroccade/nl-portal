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
package nl.nlportal.openproduct.tenant

import nl.nlportal.core.koppeling.RedirectHosts
import nl.nlportal.core.tenancy.ModuleContext
import nl.nlportal.core.tenancy.ModuleOvertreding
import nl.nlportal.core.tenancy.NietErfbaar
import nl.nlportal.core.tenancy.TenantModuleConfiguratie

/**
 * De OpenProduct-instellingen van een tenant, in het tenantbestand onder `modules.openproduct`. De verbinding met de Producten API,
 * de Producttypen API en (optioneel) de DMN-engine zijn koppelingen onder `koppelingen`; hier staat alleen hoe OpenProduct voor deze
 * gemeente is ingericht.
 */
data class OpenProductConfiguratie(
    /**
     * De hosts waarnaar een formulier-URL van een productactie mag wijzen (de Open Formulieren van deze gemeente): hostnamen in kleine letters met
     * optioneel een poort, zonder schema, pad of jokerteken, minstens een. Een URL buiten de lijst bereikt de frontend niet (ASVS 3.7.2).
     */
    @NietErfbaar val formulierHosts: List<String>,
    /** Het objecttype (Objecten API) waarin de prefill van een productactie als object wordt vastgelegd; zonder objecttype is prefill niet mogelijk. */
    val prefillObjectTypeUrl: String? = null,
)

/** Draagt [OpenProductConfiguratie] bij aan het tenantbestand (T5-haakpunt). */
class OpenProductTenantConfiguratie : TenantModuleConfiguratie<OpenProductConfiguratie> {
    override val naam = NAAM
    override val klasse = OpenProductConfiguratie::class

    /** `modules.openproduct` zonder de koppelingen voor producten en producttypen weigert het laden van het tenantbestand. */
    override fun valideer(
        configuratie: OpenProductConfiguratie,
        context: ModuleContext,
    ): List<ModuleOvertreding> =
        listOf(KOPPELING, KOPPELING_PRODUCTTYPEN)
            .filter { it !in context.koppelingen }
            .map { ModuleOvertreding("prefillObjectTypeUrl", "vereist de koppeling '$it' onder koppelingen") } +
            RedirectHosts.valideer("formulierHosts", configuratie.formulierHosts)

    companion object {
        /** De koppeling met de Producten API. */
        const val KOPPELING = "openproduct"

        /** De koppeling met de Producttypen API (een eigen basis-URL, hetzelfde OpenProduct). */
        const val KOPPELING_PRODUCTTYPEN = "openproduct-producttypen"

        /** De optionele koppeling met de DMN-engine (Camunda/Operaton) waarlangs de beslissingen van productacties lopen. */
        const val KOPPELING_DMN = "openproduct-dmn"

        /** De sleutel onder `modules`. */
        const val NAAM = "openproduct"
    }
}