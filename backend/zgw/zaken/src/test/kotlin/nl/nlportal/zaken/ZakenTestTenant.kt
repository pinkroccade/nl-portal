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
package nl.nlportal.zaken

import nl.nlportal.core.tenancy.GeheimenBron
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
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean

/** De uitgesloten zaaktypen die voorheen in de testconfiguratie (`zaak-types-ids-excluded`) stonden. */
val UITGESLOTEN_ZAAKTYPEN = listOf("c2d3e114-bbe4-478d-80de-e8a8c8f8a948", "4d69cf3c-68b3-43f5-881e-d4984b7649cb")

/** Het bereik-UUID waarmee een bedrijf in de tests alles mag zien (`alleMachtigingenUuid` van de testtenant). */
const val ALLE_MACHTIGINGEN = "5a5a5a5a-0000-4000-8000-000000000001"

/** Het bereik van de testtenant: wat de oude `machtigingsbereiken.json` en `nl-portal.machtigingsbereik.configurations` in de testconfiguratie bevatten. */
val ZAKEN_TEST_MACHTIGINGSBEREIK =
    MachtigingsbereikConfiguratie(
        alleMachtigingenUuid = ALLE_MACHTIGINGEN,
        bereiken =
            listOf(
                BereikConfiguratie(
                    uuid = "dd95bdee-c493-4757-bae3-fe0a5b5063f8",
                    naam = "Uitvoeren WMO-dienstverlening",
                    zaaktypen = listOf("dd95bdee-c493-4757-bae3-fe0a5b5063f8", "496f51fd-ccdb-406e-805a-e7602ae78a2b"),
                    taaktypen = listOf("RMWA"),
                ),
                BereikConfiguratie(
                    uuid = "0781d1a1-0644-44fd-802e-96f6b588b472",
                    naam = "test",
                    zaaktypen = listOf("c8783fd1-0a49-41e1-a8e7-9a3d3e39951f", "e599a114-c3fc-4f70-b36e-02ffff1bab4a"),
                    taaktypen = listOf("test"),
                ),
            ),
    )

/** Tenant Bosrand met koppelingen en modulegegevens voor Zaken API, Catalogi API, Besluiten API en Documenten API, alle naar [url]; elk request draait als deze tenant. */
fun zakenApiTestTenant(url: String) =
    TestTenants.tenant(
        koppelingen =
            mapOf(
                "zakenapi" to TestTenants.zgwKoppeling(url.trimEnd('/'), "valtimo_client", "zaken-secret"),
                "catalogiapi" to TestTenants.zgwKoppeling(url.trimEnd('/'), "valtimo_client", "catalogi-secret"),
                "besluitenapi" to TestTenants.zgwKoppeling(url.trimEnd('/'), "valtimo_client", "besluiten-secret"),
                "objectenapi" to TestTenants.koppeling(url.trimEnd('/')),
                "documenten-api" to
                    TestTenants.koppeling(
                        url.trimEnd('/'),
                        auth = TenantKoppelingAuth(TenantKoppelingAuthType.ZGW_JWT, clientId = "test-client", secret = TestTenants.geheim("documenten-secret")),
                    ),
            ),
        modules =
            mapOf(
                ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron(uitgeslotenZaaktypen = UITGESLOTEN_ZAAKTYPEN),
                MachtigingsbereikTenantConfiguratie.NAAM to ZAKEN_TEST_MACHTIGINGSBEREIK,
                "documenten-api" to
                    DocumentenApiConfiguratie(
                        standaardDocumentApi = "documenten-api",
                        documentApis = mapOf("documenten-api" to DocumentApiConfiguratie(rsin = "051845623", documentTypeUrl = "http://localhost/catalogi/api/v1/informatieobjecttypen/1")),
                    ),
            ),
    )

/** Een IT zonder tenantresolutie: [url] is pas bij runtime bekend, dus de tenant wordt hier in een bean gebouwd. */
open class ZakenTestTenantConfiguratie(
    private val url: () -> String,
    private val tenant: (String) -> nl.nlportal.core.tenancy.TenantDefinition = ::zakenApiTestTenant,
) {
    @Bean
    open fun tenantDirectory(): TenantDirectory = TenantDirectory(listOf(tenant(url())))

    @Bean
    open fun vasteTenantWebFilter() = VasteTenantWebFilter()

    @Bean
    open fun geheimenBron(): GeheimenBron = TestTenants.ALLE_GEHEIMEN
}