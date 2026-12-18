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
package nl.nlportal.zakenapi.service

import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.configuratie.DocumentApiConfiguratie
import nl.nlportal.documentenapi.configuratie.DocumentenApiConfiguratie
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import okhttp3.mockwebserver.MockWebServer
import org.mockito.kotlin.mock

/**
 * Een tenant met een hoofdbron (`zaken`) en een leesbron (`lees`) waarvan elke ZGW-component een eigen koppeling heeft met een eigen
 * `client_id` en een eigen `MockWebServer`, en met echte `DocumentenApiClient` en `DocumentenApiService`. Zo is aan elke aanvraag te zien
 * bij welke component ze aankomt en met wiens token. Voor de tests van ZB-Z7, ZB-D4 en ZB-O2.
 */
internal class ZaakBronnenOpstelling : AutoCloseable {
    val hoofd = MockWebServer().apply { start() }
    val lees = MockWebServer().apply { start() }
    val catalogiHoofd = MockWebServer().apply { start() }
    val catalogiLees = MockWebServer().apply { start() }
    val documentenHoofd = MockWebServer().apply { start() }
    val documentenLees = MockWebServer().apply { start() }

    /** De servers met de `client_id` van hun koppeling. */
    val clientIds: Map<MockWebServer, String> =
        mapOf(
            hoofd to "client-zaken-hoofd",
            lees to "client-zaken-lees",
            catalogiHoofd to "client-catalogi-hoofd",
            catalogiLees to "client-catalogi-lees",
            documentenHoofd to "client-documenten-hoofd",
            documentenLees to "client-documenten-lees",
        )

    fun basis(server: MockWebServer) = server.url("/").toString().trimEnd('/')

    fun bronnen(bereik: Bereik = Bereik.Onbeperkt): ZaakBronnen {
        fun koppeling(
            server: MockWebServer,
            geheim: String,
        ) = TestTenants.zgwKoppeling(basis(server), clientIds.getValue(server), geheim, oin = BOSRAND)
        val tenant =
            TestTenants.tenant(
                BOSRAND,
                koppelingen =
                    mapOf(
                        "zakenapi" to koppeling(hoofd, "zaken-secret"),
                        "catalogiapi" to koppeling(catalogiHoofd, "catalogi-secret"),
                        "documenten-hoofd" to koppeling(documentenHoofd, "documenten-secret"),
                        "zakenapi-lees" to koppeling(lees, "zaken-secret"),
                        "catalogiapi-lees" to koppeling(catalogiLees, "catalogi-secret"),
                        "documenten-lees" to koppeling(documentenLees, "documenten-secret"),
                    ),
                modules =
                    mapOf(
                        ZakenTenantConfiguratie.NAAM to
                            ZakenTestConfiguratie.metBronnen(
                                ZakenTestConfiguratie.bron(documenten = "documenten-hoofd"),
                                ZakenTestConfiguratie.bron(sleutel = "lees", zaken = "zakenapi-lees", catalogi = "catalogiapi-lees", documenten = "documenten-lees", label = "Vergunningsysteem"),
                                hoofdbron = ZakenTestConfiguratie.HOOFDBRON,
                            ),
                        "documenten-api" to
                            DocumentenApiConfiguratie(
                                standaardDocumentApi = "documenten-hoofd",
                                documentApis =
                                    mapOf(
                                        "documenten-hoofd" to DocumentApiConfiguratie(rsin = "051845623", documentTypeUrl = "http://localhost/catalogi/api/v1/informatieobjecttypen/1"),
                                        "documenten-lees" to DocumentApiConfiguratie(rsin = "051845623", documentTypeUrl = "http://localhost/catalogi/api/v1/informatieobjecttypen/1"),
                                    ),
                            ),
                    ),
            )
        val register = TestTenants.register(tenant)
        val directory = TestTenants.directory(tenant)
        val documentenClient = DocumentenApiClient(register)
        return ZaakBronnen(
            directory,
            register,
            CatalogiApiClient(register),
            DocumentenApiService(documentenClient, directory),
            documentenClient,
            mock<ObjectenApiService>(),
            Machtigingsbereik { bereik },
            CatalogusCache(),
        )
    }

    fun alleServers() = clientIds.keys.toList()

    override fun close() {
        alleServers().forEach { val _ = runCatching { it.shutdown() } }
    }
}