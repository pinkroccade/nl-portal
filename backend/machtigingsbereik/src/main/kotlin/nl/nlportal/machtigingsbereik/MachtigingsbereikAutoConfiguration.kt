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
package nl.nlportal.machtigingsbereik

import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.VervallenProperties
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.context.annotation.Bean

/**
 * Registreert [Machtigingsbereik], dat het bereik per tenant uit `modules.machtigingsbereik` leest. Het inloggen zelf staat in de
 * BFF (`bff-authentication`).
 */
@AutoConfiguration
class MachtigingsbereikAutoConfiguration {
    /** De oude `nl-portal.machtigingsbereik.*` (ook `resource-url`) zijn vervallen: staan ze nog gezet, dan weigert core het opstarten. */
    @Bean
    fun machtigingsbereikVervallenProperties() =
        VervallenProperties(
            MachtigingsbereikTenantConfiguratie.NAAM,
            "nl-portal.machtigingsbereik",
            vervanging = "modules.${MachtigingsbereikTenantConfiguratie.NAAM}",
        )

    @Bean
    fun machtigingsbereik(tenantDirectory: TenantDirectory): Machtigingsbereik = TenantMachtigingsbereik(tenantDirectory)

    @Bean
    fun machtigingsbereikService(machtigingsbereik: Machtigingsbereik): MachtigingsbereikService = MachtigingsbereikService(machtigingsbereik)
}