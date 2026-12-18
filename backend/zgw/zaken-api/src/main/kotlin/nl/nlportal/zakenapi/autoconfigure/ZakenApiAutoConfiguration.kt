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
package nl.nlportal.zakenapi.autoconfigure

import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.machtigingsbereik.MachtigingsbereikConfiguratie
import nl.nlportal.zakenapi.client.controleerZaaktypenPerBron
import nl.nlportal.zakenapi.service.CatalogusCache
import nl.nlportal.zakenapi.service.ZaakBronnen
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import org.springframework.beans.factory.InitializingBean
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean

@AutoConfiguration
class ZakenApiAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(ZaakBronnen::class)
    fun zaakBronnen(
        tenantDirectory: TenantDirectory,
        koppelingRegister: KoppelingRegister,
        catalogiApiClient: CatalogiApiClient,
        documentenApiService: DocumentenApiService,
        documentenApiClient: DocumentenApiClient,
        objectenApiService: ObjectenApiService,
        machtigingsbereik: Machtigingsbereik,
    ): ZaakBronnen =
        ZaakBronnen(
            directory = tenantDirectory,
            register = koppelingRegister,
            catalogi = catalogiApiClient,
            documentenApiService = documentenApiService,
            documentenApiClient = documentenApiClient,
            objectenApiService = objectenApiService,
            machtigingsbereik = machtigingsbereik,
            // Eén cache voor alle bronnen en tenants; haar sleutel scheidt ze (ZB-C1).
            cache = CatalogusCache(),
        )

    /** Een bereik met `zaaktypenPerBron` voor een sleutel die geen bron van de tenant is weigert het opstarten, in plaats van stil leeg te blijven (ZB-M2). */
    @Bean
    fun zaaktypenPerBronControle(tenantDirectory: TenantDirectory) = InitializingBean { controleerZaaktypenPerBron(tenantDirectory) }
}