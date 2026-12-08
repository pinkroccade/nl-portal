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
package nl.nlportal.afval.autoconfiguration

import nl.nlportal.afval.AFVAL_MODULE
import nl.nlportal.afval.AfvalKoppeling
import nl.nlportal.afval.client.DiftarClient
import nl.nlportal.afval.graphql.AfvalQuery
import nl.nlportal.afval.service.AfvalService
import nl.nlportal.core.featureflag.FeatureContextFactory
import nl.nlportal.core.featureflag.FeatureFlagAutoConfiguration
import nl.nlportal.core.featureflag.FeatureGate
import nl.nlportal.core.koppeling.KoppelingAutoConfiguration
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.tenancy.VervallenProperties
import nl.nlportal.haalcentraalbrp.autoconfiguration.HaalCentraalBrpAutoConfiguration
import nl.nlportal.haalcentraalbrp.service.HaalCentraalBrpService
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean

/**
 * De afvalmodule. Per tenant en per request beslist de centrale gate op de permission-flag `permission.afval.enabled` en de
 * koppeling `afval` in het tenantbestand (url en sleutel). De [AfvalService] bevraagt Diftar alleen voor het eigen woonadres
 * van de ingelogde burger (ticket #930); het woonadres komt uit de BRP-module en de koppeling alleen uit het koppelingregister.
 */
@AutoConfiguration(after = [KoppelingAutoConfiguration::class, HaalCentraalBrpAutoConfiguration::class, FeatureFlagAutoConfiguration::class])
class AfvalAutoConfiguration {
    /** Laat de gate, de frontend-modulelijst en de modulematrix de permission-flag van de module kennen. */
    @Bean
    fun afvalModuleFlag(): ModuleFlag = AFVAL_MODULE

    /** De client op de Diftar Ledigingen API, via de koppeling `afval` van de tenant van het request. */
    @Bean
    @ConditionalOnMissingBean(DiftarClient::class)
    fun diftarClient(koppelingRegister: KoppelingRegister): DiftarClient = DiftarClient(koppelingRegister)

    /** De service die het Afvalverbruik van het eigen woonadres geeft; een eigen bean gaat voor. */
    @Bean
    @ConditionalOnMissingBean(AfvalService::class)
    fun afvalService(
        haalCentraalBrpService: HaalCentraalBrpService,
        diftarClient: DiftarClient,
        featureGate: FeatureGate,
        featureContextFactory: FeatureContextFactory,
    ): AfvalService = AfvalService(haalCentraalBrpService, diftarClient, featureGate, featureContextFactory)

    /** De GraphQL-oppervlakte van afval (`afvalVerbruik`, `afvalBelastingjaren`); een eigen bean gaat voor. */
    @Bean
    @ConditionalOnMissingBean(AfvalQuery::class)
    fun afvalQuery(afvalService: AfvalService): AfvalQuery = AfvalQuery(afvalService)

    /** De oude instellingen onder `nl-portal.config.afval` zijn vervallen: staan ze nog gezet, dan weigert core het opstarten. */
    @Bean
    fun afvalVervallenProperties() = VervallenProperties("afval", "nl-portal.config.afval", vervanging = "koppelingen.${AfvalKoppeling.NAAM}")
}