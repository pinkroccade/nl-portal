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
package nl.nlportal.zgw.taak.autoconfigure

import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.core.security.config.HttpSecurityConfigurer
import nl.nlportal.core.tenancy.TenantContext
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.documentenapi.service.VirusScanService
import nl.nlportal.documentenapi.service.VirusscanVerplichting
import nl.nlportal.form.service.ObjectsApiFormDefinitionService
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.taak.TAAK_MODULE
import nl.nlportal.zgw.taak.graphql.TaakFormQuery
import nl.nlportal.zgw.taak.graphql.TaakMutationV2
import nl.nlportal.zgw.taak.graphql.TaakQueryV2
import nl.nlportal.zgw.taak.security.config.TaakDocumentResourceHttpSecurityConfigurer
import nl.nlportal.zgw.taak.service.TaakService
import nl.nlportal.zgw.taak.tenant.TaakConfiguratie
import nl.nlportal.zgw.taak.tenant.TaakTenantConfiguratie
import nl.nlportal.zgw.taak.web.rest.TaakDocumentResource
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean

@AutoConfiguration
class TaakAutoConfiguration {
    /** Laat de gate, de frontend-modulelijst en de modulematrix de permission-flag van de module kennen. */
    @Bean
    fun taakModuleFlag(): ModuleFlag = TAAK_MODULE

    /** Aan zonder tenant met `modules.taak` (en de koppeling `objectenapi`) weigert het opstarten. */
    @Bean
    fun taakConfiguratieControle(
        directory: TenantDirectory,
        virusScanService: ObjectProvider<VirusScanService>,
        gate: ObjectProvider<ModuleGate>,
    ) = TaakConfiguratieControle(directory, { virusScanService.getIfAvailable() != null }) { taakFlagAan(gate, it) }

    /**
     * De virusscan is verplicht zodra een tenant met `modules.taak` productie of acceptatie is en de flag van de taakmodule voor die tenant aanstaat (#866); de readiness-probe
     * neemt ClamAV dan mee (#887).
     */
    @Bean
    fun taakVirusscanVerplichting(
        directory: TenantDirectory,
        gate: ObjectProvider<ModuleGate>,
    ) = VirusscanVerplichting {
        directory.tenants.any { it.module(TaakConfiguratie::class) != null && it.omgevingstype.vereistVirusscan() && taakFlagAan(gate, it) }
    }

    @Bean
    @ConditionalOnMissingBean(TaakService::class)
    fun taskService(
        objectsApiClient: ObjectsApiClient,
        tenantDirectory: TenantDirectory,
        machtigingsbereik: Machtigingsbereik,
    ): TaakService = TaakService(objectsApiClient, tenantDirectory, machtigingsbereik)

    @Bean
    @ConditionalOnMissingBean(TaakQueryV2::class)
    fun taskQueryV2(taskService: TaakService): TaakQueryV2 = TaakQueryV2(taskService)

    @Bean
    @ConditionalOnMissingBean(TaakMutationV2::class)
    fun taskMutationV2(taskService: TaakService): TaakMutationV2 = TaakMutationV2(taskService)

    @Bean
    @ConditionalOnMissingBean(TaakFormQuery::class)
    fun taakFormQuery(
        taskService: TaakService,
        objectsApiFormDefinitionService: ObjectsApiFormDefinitionService,
        tenantDirectory: TenantDirectory,
    ): TaakFormQuery = TaakFormQuery(taskService, objectsApiFormDefinitionService, tenantDirectory)

    @Bean
    @ConditionalOnMissingBean(TaakDocumentResource::class)
    fun taakDocumentUploadResource(
        taakService: TaakService,
        documentenApiService: DocumentenApiService,
        virusScanService: VirusScanService?,
        directory: TenantDirectory,
    ): TaakDocumentResource =
        TaakDocumentResource(taakService, documentenApiService, virusScanService) {
            (directory.forOin(TenantContext.current()) ?: throw TenantContextMissingException()).omgevingstype.vereistVirusscan()
        }

    @Bean
    @ConditionalOnMissingBean(TaakDocumentResourceHttpSecurityConfigurer::class)
    fun taakDocumentResourceHttpSecurityConfigurer(): HttpSecurityConfigurer = TaakDocumentResourceHttpSecurityConfigurer()
}

/** Zonder gate (een eigen opbouw zonder core) is de flag onbekend en telt de module als aan: liever een scan te veel dan te weinig. */
private fun taakFlagAan(
    gate: ObjectProvider<ModuleGate>,
    tenant: TenantDefinition,
) = gate.getIfAvailable()?.beoordeel(TAAK_MODULE, tenant.oin)?.flag ?: true