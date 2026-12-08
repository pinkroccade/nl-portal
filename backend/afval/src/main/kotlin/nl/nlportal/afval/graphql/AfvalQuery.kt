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
import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import org.springframework.graphql.data.method.annotation.Argument
import org.springframework.graphql.data.method.annotation.QueryMapping
import org.springframework.stereotype.Controller

/**
 * De GraphQL-oppervlakte van afval (ticket #931): [afvalVerbruik] en [afvalBelastingjaren] geven de identiteit (en het
 * belastingjaar) door aan de [AfvalService] en beslissen zelf niets. Het adres is nooit een argument: de service haalt het uit
 * de BRP. Er wordt niet gelogd: adres, BSN en inschrijfdatum zijn persoonsgegevens.
 */
@ModuleEndpoint("afval")
@Controller
class AfvalQuery(
    private val afvalService: AfvalService,
) {
    @QueryMapping
    suspend fun afvalVerbruik(
        @Argument belastingjaar: Int,
        authentication: PortalAuthentication,
    ): AfvalVerbruik = afvalService.afvalVerbruik(authentication, belastingjaar)

    @QueryMapping
    suspend fun afvalBelastingjaren(authentication: PortalAuthentication): AfvalBelastingjaren = afvalService.belastingjaren(authentication)
}