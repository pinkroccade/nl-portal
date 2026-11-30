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
package nl.nlportal.core.testing

import nl.nlportal.core.tenancy.GeheimenBron
import nl.nlportal.core.tenancy.TenantDirectory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * De gedeelde testtenant voor module-ITs zonder eigen koppelingen: één tenant Bosrand zonder koppelingen of modules, waarvoor elk request
 * als die tenant draait. Importeer hem met `@Import` (de beans komen zo uit de testhulp, niet uit een eigen definitie per module).
 */
@Configuration
open class EenTenantTestConfiguratie {
    @Bean
    open fun tenantDirectory(): TenantDirectory = TestTenants.directory(TestTenants.tenant())

    @Bean
    open fun vasteTenantWebFilter() = VasteTenantWebFilter()

    @Bean
    open fun geheimenBron(): GeheimenBron = TestTenants.ALLE_GEHEIMEN
}