/*
 * Copyright 2015-2026 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.besluiten.autoconfigure

import nl.nlportal.besluiten.BESLUITEN_MODULE
import nl.nlportal.besluiten.client.BesluitenApiClient
import nl.nlportal.besluiten.graphql.BesluitenQuery
import nl.nlportal.besluiten.service.BesluitenService
import nl.nlportal.catalogiapi.service.CatalogiApiService
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.koppeling.KoppelingAutoConfiguration
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.tenancy.VervallenProperties
import nl.nlportal.documentenapi.service.DocumentenApiService
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean

@AutoConfiguration(after = [KoppelingAutoConfiguration::class])
@ConditionalOnProperty(prefix = "nl-portal.config", name = ["besluitenapi.enabled", "documentenapis.enabled", "zakenapi.enabled"], havingValue = "true")
class BesluitenAutoConfiguration {
    /** Laat de gate, de frontend-modulelijst en de modulematrix de permission-flag van de module kennen. */
    @Bean
    fun besluitenModuleFlag(): ModuleFlag = BESLUITEN_MODULE

    @Bean
    @ConditionalOnMissingBean(BesluitenApiClient::class)
    fun besluitenApiClient(koppelingRegister: KoppelingRegister): BesluitenApiClient = BesluitenApiClient(koppelingRegister)

    /** Aan zonder een tenant met `koppelingen.besluitenapi` weigert het opstarten. */
    @Bean
    fun besluitenApiKoppelingControle(directory: TenantDirectory) = BesluitenApiKoppelingControle(directory)

    /** De oude `...properties.*` (url, clientId, secret) zijn vervallen: staan ze nog gezet, dan weigert core het opstarten. */
    @Bean
    fun besluitenApiVervallenProperties() = VervallenProperties(BesluitenApiClient.MODULE, "nl-portal.config.besluitenapi.properties", vervanging = "koppelingen.${BesluitenApiClient.MODULE}")

    @Bean
    @ConditionalOnMissingBean(BesluitenService::class)
    fun besluitenService(
        besluitenApiClient: BesluitenApiClient,
        documentenApiService: DocumentenApiService,
    ): BesluitenService =
        BesluitenService(
            besluitenApiClient = besluitenApiClient,
            documentenApiService = documentenApiService,
        )

    @Bean
    @ConditionalOnMissingBean(BesluitenQuery::class)
    fun besluitenQuery(
        besluitenService: BesluitenService,
        catalogiApiService: CatalogiApiService,
    ): BesluitenQuery =
        BesluitenQuery(
            besluitenService = besluitenService,
            catalogiApiService = catalogiApiService,
        )
}