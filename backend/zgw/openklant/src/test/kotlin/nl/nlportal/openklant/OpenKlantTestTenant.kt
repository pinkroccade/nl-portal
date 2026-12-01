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
package nl.nlportal.openklant

import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.tenancy.GeheimenBron
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.TenantKoppeling
import nl.nlportal.core.tenancy.TenantKoppelingAuth
import nl.nlportal.core.tenancy.TenantKoppelingAuthType
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.core.testing.VasteTenantWebFilter
import nl.nlportal.openklant.client.OpenKlant2KlantinteractiesClient
import nl.nlportal.openklant.service.OpenKlant2Service
import nl.nlportal.openklant.tenant.OpenKlantConfiguratie
import org.springframework.context.annotation.Bean

/** Het token van de testtenant zoals OpenKlant het kent: `Authorization: Token <token>`, dus de waarde van het geheim bevat `Token `. */
const val OPENKLANT_TEST_TOKEN = "Token SuperSecretToken1234"

/** De koppeling `openklant` naar [url], met de API-sleutel in de `Authorization`-header uit het geheim `<oin>.openklant-token`. */
fun openKlantKoppeling(
    url: String,
    oin: Oin = BOSRAND,
): TenantKoppeling =
    TestTenants.koppeling(
        url.trimEnd('/'),
        TenantKoppelingAuth(type = TenantKoppelingAuthType.API_KEY, headerNaam = "Authorization", waarde = TestTenants.geheim("openklant-token", oin)),
        oin = oin,
    )

/** Een tenant met de koppeling `openklant` naar [url] en `modules.openklant`. */
fun openKlantTestTenant(
    url: String,
    configuratie: OpenKlantConfiguratie = OpenKlantConfiguratie(),
    oin: Oin = BOSRAND,
): TenantDefinition =
    TestTenants.tenant(
        oin,
        koppelingen = mapOf(OpenKlant2KlantinteractiesClient.MODULE to openKlantKoppeling(url, oin)),
        modules = mapOf("openklant" to configuratie),
    )

/** De geheimen van [tenants]: het token van OpenKlant onder `<oin>.openklant-token`. */
fun openKlantGeheimen(
    vararg tenants: TenantDefinition,
    token: String = OPENKLANT_TEST_TOKEN,
): GeheimenBron = TestTenants.geheimen(*tenants.map { TestTenants.geheim("openklant-token", it.oin) to token }.toTypedArray())

/** Een `OpenKlant2Service` voor [tenants], gebouwd zoals de runtime het bouwt: register en tenantdirectory uit dezelfde tenants. */
fun openKlantService(vararg tenants: TenantDefinition): OpenKlant2Service {
    val register: KoppelingRegister = TestTenants.register(*tenants, geheimen = openKlantGeheimen(*tenants))
    return OpenKlant2Service(OpenKlant2KlantinteractiesClient(register), TestTenants.directory(*tenants))
}

/** Een test die draait als tenant [oin], zoals de tenantresolutie dat voor een request doet. */
fun runAlsTenant(
    oin: Oin = BOSRAND,
    blok: suspend () -> Unit,
): TestResult = runTest { TestTenants.alsTenant(oin) { blok() } }

/** Een IT zonder tenantresolutie: de tenant wijst naar de OpenKlant-server van de testomgeving ([url]), elk request draait als deze tenant. */
open class OpenKlantTestTenantConfiguratie {
    private val url = "http://localhost:9007/klantinteracties/api/v1"

    private val tenant =
        openKlantTestTenant(
            url,
            OpenKlantConfiguratie(
                klantContactCodeRegister = OpenKlantConfiguratie.KlantContactCodeRegister(zaak = "open-zaak", product = "open-product"),
            ),
        )

    @Bean
    open fun tenantDirectory(): TenantDirectory = TestTenants.directory(tenant)

    @Bean
    open fun vasteTenantWebFilter() = VasteTenantWebFilter()

    @Bean
    open fun geheimenBron(): GeheimenBron = openKlantGeheimen(tenant, token = "Token ac045222c9e7cde8120b48735560f9b920bb58cd")
}