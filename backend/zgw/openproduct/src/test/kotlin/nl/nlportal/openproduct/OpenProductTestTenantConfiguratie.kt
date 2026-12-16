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

import nl.nlportal.core.tenancy.GeheimenBron
import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.TenantKoppelingAuth
import nl.nlportal.core.tenancy.TenantKoppelingAuthType
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.VasteTenantWebFilter
import nl.nlportal.documentenapi.configuratie.DocumentApiConfiguratie
import nl.nlportal.documentenapi.configuratie.DocumentenApiConfiguratie
import nl.nlportal.machtigingsbereik.BereikConfiguratie
import nl.nlportal.machtigingsbereik.MachtigingsbereikConfiguratie
import nl.nlportal.machtigingsbereik.MachtigingsbereikTenantConfiguratie
import nl.nlportal.openproduct.tenant.OpenProductConfiguratie
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.zgw.taak.tenant.TaakConfiguratie
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** Het bereik-UUID waarmee een bedrijf in de tests alles mag zien (`alleMachtigingenUuid` van de testtenant). */
const val ALLE_MACHTIGINGEN = "5a5a5a5a-0000-4000-8000-000000000001"

/**
 * Alle ITs van deze module draaien zonder tenantresolutie als tenant Bosrand; de Zaken API van die tenant wijst naar de nepserver op poort 9000
 * (de ITs die de Zaken API aanroepen starten hun nepserver daar). Wordt door de componentscan van `TestApplication` opgepikt.
 */
@Configuration
open class OpenProductTestTenantConfiguratie {
    private val url = "http://localhost:9000"

    @Bean
    open fun tenantDirectory(): TenantDirectory =
        TenantDirectory(
            listOf(
                TestTenants
                    .tenant(
                        koppelingen =
                            mapOf(
                                "zakenapi" to TestTenants.zgwKoppeling(url, "valtimo_client", "zaken-secret"),
                                "catalogiapi" to TestTenants.zgwKoppeling(url, "valtimo_client", "catalogi-secret"),
                                "objectenapi" to TestTenants.koppeling(url),
                                *openProductKoppelingen(url).toList().toTypedArray(),
                                "openproduct-dmn" to TestTenants.zgwKoppeling("$url/engine-rest", "dmn-client", "openproduct-dmn-secret"),
                                "documenten-api" to
                                    TestTenants.koppeling(
                                        url,
                                        auth = TenantKoppelingAuth(TenantKoppelingAuthType.ZGW_JWT, clientId = "test-client", secret = TestTenants.geheim("documenten-secret")),
                                    ),
                            ),
                        modules =
                            mapOf(
                                ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron(),
                                MachtigingsbereikTenantConfiguratie.NAAM to
                                    MachtigingsbereikConfiguratie(
                                        alleMachtigingenUuid = ALLE_MACHTIGINGEN,
                                        bereiken =
                                            listOf(
                                                BereikConfiguratie(
                                                    "0781d1a1-0644-44fd-802e-96f6b588b472",
                                                    "test",
                                                    zaaktypen = listOf("7d9cd6c2-8147-46f2-9ae9-c67e8213c300"),
                                                    producttypen = listOf("dee273e9-2aa8-40ae-84b7-cb7da3c075ba"),
                                                ),
                                            ),
                                    ),
                                "openproduct" to OpenProductConfiguratie(formulierHosts = listOf("localhost:9000"), prefillObjectTypeUrl = "http://localhost:8010/api/v1/objecttypes/3e852115-277a-4570-873a-9a64be3aeb34"),
                                "taak" to TaakConfiguratie("http://localhost:8010/api/v1/objecttypes/3e852115-277a-4570-873a-9a64be3aeb35", "http://localhost:8010/api/v1/objecttypes/form-definition-type"),
                                "documenten-api" to
                                    DocumentenApiConfiguratie(
                                        standaardDocumentApi = "documenten-api",
                                        documentApis = mapOf("documenten-api" to DocumentApiConfiguratie(rsin = "051845623", documentTypeUrl = "http://localhost/catalogi/api/v1/informatieobjecttypen/1")),
                                    ),
                            ),
                    ).copy(omgevingstype = Omgevingstype.ONTWIKKELING),
            ),
        )

    @Bean
    open fun vasteTenantWebFilter() = VasteTenantWebFilter()

    @Bean
    open fun geheimenBron(): GeheimenBron = TestTenants.ALLE_GEHEIMEN
}