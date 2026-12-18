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
package nl.nlportal.openproduct

import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.core.tenancy.GeheimenBron
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.TenantKoppeling
import nl.nlportal.core.tenancy.TenantKoppelingAuth
import nl.nlportal.core.tenancy.TenantKoppelingAuthType
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.tenant.OpenProductConfiguratie

/** Het token van de testtenant zoals OpenProduct het kent: `Authorization: Token <token>`, dus de waarde van het geheim bevat `Token `. */
const val OPENPRODUCT_TEST_TOKEN = "Token ac045222c9e7cde8120b48735560f9b920bb58cd"

/** De koppeling naar [url] met de API-sleutel in de `Authorization`-header uit het geheim `<oin>.openproduct-token`. */
fun openProductKoppeling(
    url: String,
    oin: Oin = BOSRAND,
): TenantKoppeling =
    TestTenants.koppeling(
        url.trimEnd('/'),
        TenantKoppelingAuth(type = TenantKoppelingAuthType.API_KEY, headerNaam = "Authorization", waarde = TestTenants.geheim("openproduct-token", oin)),
        oin = oin,
    )

/** De koppelingen `openproduct` en `openproduct-producttypen`, beide naar [url] (de testserver kent de paden `/producten` en `/producttypen`). */
fun openProductKoppelingen(
    url: String,
    oin: Oin = BOSRAND,
): Map<String, TenantKoppeling> =
    mapOf(
        OpenProductClient.MODULE to openProductKoppeling(url, oin),
        OpenProductTypeClient.MODULE to openProductKoppeling(url, oin),
    )

/** Een tenant met de koppelingen van OpenProduct naar [url] en `modules.openproduct`. */
fun openProductTestTenant(
    url: String,
    configuratie: OpenProductConfiguratie = OpenProductConfiguratie(formulierHosts = listOf("formulieren.example.nl")),
    oin: Oin = BOSRAND,
): TenantDefinition =
    TestTenants.tenant(
        oin,
        koppelingen = openProductKoppelingen(url, oin),
        modules = mapOf("openproduct" to configuratie, ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron()),
    )

/** De geheimen van [tenants]: het token van OpenProduct onder `<oin>.openproduct-token`. */
fun openProductGeheimen(
    vararg tenants: TenantDefinition,
    token: String = OPENPRODUCT_TEST_TOKEN,
): GeheimenBron = TestTenants.geheimen(*tenants.map { TestTenants.geheim("openproduct-token", it.oin) to token }.toTypedArray())