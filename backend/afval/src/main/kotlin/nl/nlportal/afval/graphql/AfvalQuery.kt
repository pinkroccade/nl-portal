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
package nl.nlportal.afval.graphql

import nl.nlportal.afval.service.AfvalBelastingjaren
import nl.nlportal.afval.service.AfvalService
import nl.nlportal.afval.service.AfvalVerbruik
import nl.nlportal.afval.tenant.AfvalConfiguratie
import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.graphql.data.method.annotation.Argument
import org.springframework.graphql.data.method.annotation.QueryMapping
import org.springframework.stereotype.Controller

/**
 * De GraphQL-oppervlakte van afval (ticket #931): [afvalVerbruik] en [afvalBelastingjaren] geven de identiteit (en het
 * belastingjaar) door aan de [AfvalService] en beslissen zelf niets. Het adres is nooit een argument: de service haalt het uit
 * de BRP. Er wordt niet gelogd: adres, BSN en inschrijfdatum zijn persoonsgegevens.
 * [afvalContactUrl] (ticket #1003) leest alleen het tenantbestand van de tenant van het request en roept geen bron aan.
 */
@ModuleEndpoint("afval")
@Controller
class AfvalQuery(
    private val afvalService: AfvalService,
    private val tenantDirectory: () -> TenantDirectory,
) {
    /** Voor Spring (component scan en de autoconfiguratie): de tenantdirectory pas bij de eerste vraag om de contactlink. */
    @Autowired
    constructor(afvalService: AfvalService, tenantDirectory: ObjectProvider<TenantDirectory>) : this(afvalService, { tenantDirectory.getObject() })

    @QueryMapping
    suspend fun afvalVerbruik(
        @Argument belastingjaar: Int,
        authentication: PortalAuthentication,
    ): AfvalVerbruik = afvalService.afvalVerbruik(authentication, belastingjaar)

    @QueryMapping
    suspend fun afvalBelastingjaren(authentication: PortalAuthentication): AfvalBelastingjaren = afvalService.belastingjaren(authentication)

    /**
     * De contactpagina van de gemeente (`modules.afval.contactUrl`); `null` voor een tenant zonder die sleutel. Alleen voor een
     * ingelogde gebruiker, zoals elke query; de identiteit zelf bepaalt de waarde niet.
     */
    @QueryMapping
    suspend fun afvalContactUrl(
        // Bewust ongebruikt: Spring GraphQL lost het argument op uit de beveiligingscontext en weigert een request zonder ingelogde
        // gebruiker; zonder deze parameter zou de query ook anoniem antwoorden.
        @Suppress("UNUSED_PARAMETER") authentication: PortalAuthentication,
    ): String? = tenantDirectory().forOin(TenantContext.current())?.module<AfvalConfiguratie>()?.contactUrl
}