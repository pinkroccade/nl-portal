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
package nl.nlportal.app.tenancy

import nl.nlportal.core.tenancy.Betrouwbaarheidsniveau
import nl.nlportal.core.tenancy.Inlogmiddel
import nl.nlportal.core.tenancy.TenantFileLoader
import nl.nlportal.core.tenancy.TenantModules
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Seam: de validator, met de moduleconfiguraties van alle modules op het klassenpad van de app, over de tenantbestanden die de repo
 * meelevert (de CI-stap "validator over de demo-tenantbestanden"). Staat hier en niet in core: core kent de modules niet.
 */
class DemoTenantbestandenAppTest {
    private val modules = TenantModules.ontdek()

    @Test
    fun `de demo-tenantbestanden van docker-compose voldoen aan de validator`() {
        val result = TenantFileLoader(modules = modules).load(Path.of("../../docker-compose/imports/tenants"))

        assertThat(result.violations).isEmpty()
        assertThat(result.tenants).hasSize(2)
    }

    @Test
    fun `de demo-tenant laat gebruikersnaam en de digid-simulator toe, met minimumniveau basis`() {
        val demo = TenantFileLoader().load(Path.of("../../docker-compose/imports/tenants")).tenants.single { it.oin.value == "00000099000000000001" }

        assertThat(demo.inlogmiddelen).containsExactlyInAnyOrder(Inlogmiddel.GEBRUIKERSNAAM, Inlogmiddel.DIGID)
        assertThat(demo.minimumNiveau)
            .describedAs("het gebruikersnaam-inlogmiddel zet acr=Basis; een hoger minimum weigert dan die demo-login")
            .isEqualTo(Betrouwbaarheidsniveau.BASIS)
    }

    @Test
    fun `de tenantbestanden van de app-tests voldoen aan de validator`() {
        val result = TenantFileLoader(modules = modules).load(Path.of("src/test/resources/tenants"))

        assertThat(result.violations).isEmpty()
    }
}