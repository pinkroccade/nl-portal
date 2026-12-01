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
package nl.nlportal.openklant.autoconfigure

import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.VervallenProperties
import nl.nlportal.openklant.OPENKLANT_MODULE
import nl.nlportal.openklant.graphql.DigitaleAdresMutation
import nl.nlportal.openklant.graphql.DigitaleAdresQuery
import nl.nlportal.openklant.graphql.KlantContactQuery
import nl.nlportal.openklant.service.OpenKlant2Service
import nl.nlportal.openklant.tenant.OpenKlantTenantConfiguratie
import nl.nlportal.verificatie.service.VerificatieService
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean

@ConditionalOnProperty(prefix = "nl-portal.config", name = ["openklant2.enabled"], havingValue = "true")
class OpenKlantGraphqlAutoConfiguration {
    /** Laat de gate, de frontend-modulelijst en de modulematrix de permission-flag van de module kennen. */
    @Bean
    fun openklantModuleFlag(): ModuleFlag = OPENKLANT_MODULE

    /** Aan zonder tenant met `modules.openklant` (en de koppeling `openklant`) weigert het opstarten. */
    @Bean
    fun openKlantKoppelingControle(directory: TenantDirectory) = OpenKlantKoppelingControle(directory)

    /** De oude `...properties.*` (twee API-URL's, token, referentie en codeRegister) zijn vervallen: staan ze nog gezet, dan weigert core het opstarten. */
    @Bean
    fun openKlantVervallenProperties() =
        VervallenProperties(
            OpenKlantTenantConfiguratie.NAAM,
            "nl-portal.config.openklant2.properties",
            vervanging = "koppelingen.${OpenKlantTenantConfiguratie.KOPPELING} en modules.${OpenKlantTenantConfiguratie.NAAM}",
        )

    @Bean
    @ConditionalOnMissingBean(DigitaleAdresQuery::class)
    fun digitaleAdresQuery(
        openKlant2Service: OpenKlant2Service,
        verificatieService: VerificatieService?,
    ) = DigitaleAdresQuery(
        openklant2Service = openKlant2Service,
        verificatieService = verificatieService,
    )

    @Bean
    @ConditionalOnMissingBean(DigitaleAdresMutation::class)
    fun digitaleAdresMutation(
        openKlant2Service: OpenKlant2Service,
        verificatieService: VerificatieService?,
    ) = DigitaleAdresMutation(
        openklant2Service = openKlant2Service,
        verificatieService = verificatieService,
    )

    @Bean
    @ConditionalOnMissingBean(KlantContactQuery::class)
    fun klantContactQuery(openKlant2Service: OpenKlant2Service) = KlantContactQuery(openKlant2Service)
}