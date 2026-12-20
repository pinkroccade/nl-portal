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
package nl.nlportal.core.koppeling

import io.micrometer.core.instrument.binder.MeterBinder
import nl.nlportal.core.modulestatus.GezondheidscontroleProperties
import nl.nlportal.core.modulestatus.ModuleStatusRegistry
import nl.nlportal.core.tenancy.GeheimenBron
import nl.nlportal.core.tenancy.OmgevingGeheimenBron
import nl.nlportal.core.tenancy.TenancyAutoConfiguration
import nl.nlportal.core.tenancy.TenantDirectory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.core.env.Environment
import org.springframework.context.annotation.Bean
import org.springframework.web.reactive.function.client.WebClient

/**
 * Registreert de koppelingen en het register waarmee modules er een [KoppelingClient] van krijgen. Het register bestaat
 * zodra de tenancy aanstaat; de koppelingen per tenant komen uit het tenantbestand.
 */
@AutoConfiguration(after = [TenancyAutoConfiguration::class])
@EnableConfigurationProperties(KoppelingResilienceInstellingen::class, GezondheidscontroleProperties::class)
class KoppelingAutoConfiguration {
    /** Publiceert de breaker- en limietmetrics van het register met de tags `oin` en `koppeling`; de export zelf volgt in #670. */
    @Bean
    fun tenantClientObservationConvention() = TenantClientRequestObservationConvention()

    @Bean
    @ConditionalOnBean(KoppelingRegister::class)
    fun koppelingMetrics(register: KoppelingRegister) = MeterBinder { register.bindMetrics(it) }

    @Bean
    @ConditionalOnBean(TenantDirectory::class)
    fun koppelingRegister(
        webClientBuilder: WebClient.Builder,
        zgwJwtGenerator: ZgwJwtGenerator,
        directory: TenantDirectory,
        resilience: KoppelingResilienceInstellingen,
        geheimenBron: ObjectProvider<GeheimenBron>,
        environment: Environment,
        moduleStatus: ObjectProvider<ModuleStatusRegistry>,
        gezondheidscontrole: GezondheidscontroleProperties,
    ): KoppelingRegister =
        KoppelingRegister.bouwUitTenants(
            directory.tenants,
            geheimenBron.getIfAvailable { OmgevingGeheimenBron(environment) },
            webClientBuilder = webClientBuilder,
            resilience = resilience,
            zgwJwtGenerator = zgwJwtGenerator,
            status = moduleStatus.getIfAvailable { ModuleStatusRegistry(drempel = gezondheidscontrole.drempel) },
        )

    /** De actieve gezondheidscontrole (#667); uit te zetten met `nl-portal.gezondheidscontrole.enabled=false`. */
    @Bean
    @ConditionalOnBean(KoppelingRegister::class)
    @ConditionalOnProperty(prefix = "nl-portal.gezondheidscontrole", name = ["enabled"], havingValue = "true", matchIfMissing = true)
    fun gezondheidscontroleLus(
        register: KoppelingRegister,
        instellingen: GezondheidscontroleProperties,
    ) = GezondheidscontroleLus(register, instellingen)
}