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
package nl.nlportal.openproduct.autoconfigure

import nl.nlportal.commonground.authentication.AuthenticationMachtigingsDienstService
import nl.nlportal.core.security.config.HttpSecurityConfigurer
import nl.nlportal.core.ssl.ClientSslContextResolver
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.openproduct.client.OpenProductClient
import nl.nlportal.openproduct.client.OpenProductDmnClient
import nl.nlportal.openproduct.client.OpenProductTypeClient
import nl.nlportal.openproduct.service.OpenProductDmnService
import nl.nlportal.openproduct.service.OpenProductPrefillService
import nl.nlportal.openproduct.service.OpenProductService
import nl.nlportal.zakenapi.client.ZakenApiClient
import nl.nlportal.zakenapi.service.ZakenApiService
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.taak.service.TaakService
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.tenancy.NietGemigreerdeModule
import nl.nlportal.openproduct.OPENPRODUCT_MODULE
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.web.reactive.function.client.WebClient

@AutoConfiguration
@EnableConfigurationProperties(
    OpenProductModuleConfiguration::class,
)
@ConditionalOnProperty(prefix = "nl-portal.config", name = ["openproduct.enabled", "objectenapi.enabled", "taak.enabled", "zakenapi.enabled", "documentenapis.enabled"], havingValue = "true")
class OpenProductAutoConfiguration {
    /** Laat de gate, de frontend-modulelijst en de modulematrix de permission-flag van de module kennen. */
    @Bean
    fun openproductModuleFlag(): ModuleFlag = OPENPRODUCT_MODULE

    /** Openproduct leest nog gedeelde instellingen (T17, uitgesteld tot na de livegang): niet aan in een runtime met meer dan één tenant. */
    @Bean
    fun openproductNietGemigreerd() = NietGemigreerdeModule("openproduct")

    @Bean
    @ConditionalOnMissingBean(OpenProductClient::class)
    fun openProductClient(openProductModuleConfiguration: OpenProductModuleConfiguration): OpenProductClient =
        OpenProductClient(
            openProductConfigurationProperties = openProductModuleConfiguration.properties,
        )

    @Bean
    @ConditionalOnMissingBean(OpenProductTypeClient::class)
    fun openProductTypeClient(openProductModuleConfiguration: OpenProductModuleConfiguration): OpenProductTypeClient =
        OpenProductTypeClient(
            openProductConfigurationProperties = openProductModuleConfiguration.properties,
        )

    @Bean
    @ConditionalOnMissingBean(OpenProductService::class)
    fun openProductService(
        openProductClient: OpenProductClient,
        openProductTypeClient: OpenProductTypeClient,
        zakenApiService: ZakenApiService,
        taakService: TaakService,
        authenticationMachtigingsDienstService: AuthenticationMachtigingsDienstService,
        documentenApiService: DocumentenApiService,
    ): OpenProductService =
        OpenProductService(
            openProductClient = openProductClient,
            openProductTypeClient = openProductTypeClient,
            zakenApiService = zakenApiService,
            taakService = taakService,
            authenticationMachtigingsDienstService = authenticationMachtigingsDienstService,
            documentenApiService = documentenApiService,
        )

    @Bean("openProductDmnClient")
    fun openProductDmnClient(
        openProductModuleConfiguration: OpenProductModuleConfiguration,
        @Autowired(required = false) clientSslContextResolver: ClientSslContextResolver? = null,
        webClientBuilder: WebClient.Builder,
    ): OpenProductDmnClient =
        OpenProductDmnClient(
            openProductModuleConfiguration.properties.dmn,
            clientSslContextResolver,
            webClientBuilder,
        )

    @Bean
    fun openProductDmnService(
        openProductDmnClient: OpenProductDmnClient,
        openProductService: OpenProductService,
    ): OpenProductDmnService =
        OpenProductDmnService(
            openProductDmnClient = openProductDmnClient,
            openProductService = openProductService,
        )

    @Bean
    fun openProductPrefillService(
        openProductService: OpenProductService,
        objectsApiClient: ObjectsApiClient,
        openProductModuleConfiguration: OpenProductModuleConfiguration,
    ): OpenProductPrefillService =
        OpenProductPrefillService(
            openProductService = openProductService,
            objectsApiClient = objectsApiClient,
            openProductPrefillConfigurationProperties = openProductModuleConfiguration.properties.prefill,
        )
}