/*
 * Copyright 2015-2023 Den Haag, Ritense, the Netherlands.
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

import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.koppeling.post
import nl.nlportal.openproduct.client.domain.OpenProductDmnRequest
import nl.nlportal.openproduct.client.domain.OpenProductDmnRequestMapping
import nl.nlportal.openproduct.client.domain.OpenProductDmnResponse
import nl.nlportal.openproduct.tenant.OpenProductTenantConfiguratie

/**
 * De DMN-engine van de huidige tenant, via de optionele koppeling `openproduct-dmn` (authenticatie `zgw-jwt` of een `api-key` met de
 * Basic-autorisatie). De URL van een actie moet onder de basis-URL van die koppeling vallen (host-binding); een andere URL wordt
 * geweigerd en nooit aangeroepen. Zonder de koppeling faalt een beslissing met een duidelijke fout.
 */
class OpenProductDmnClient(
    private val register: KoppelingRegister,
) {
    suspend fun getDecision(
        url: String,
        dmnRequest: OpenProductDmnRequest,
    ): List<Map<String, OpenProductDmnResponse>> =
        register
            .current(OpenProductTenantConfiguratie.NAAM, MODULE)
            .post<OpenProductDmnRequestMapping, List<Map<String, OpenProductDmnResponse>>>("${url.trimEnd('/')}/evaluate", dmnRequest.mapping)

    companion object {
        /** Naam van de koppeling in het tenantbestand. */
        const val MODULE = OpenProductTenantConfiguratie.KOPPELING_DMN
    }
}