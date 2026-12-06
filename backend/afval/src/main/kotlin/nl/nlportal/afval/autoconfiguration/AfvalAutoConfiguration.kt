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
import nl.nlportal.core.koppeling.KoppelingAutoConfiguration
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.tenancy.VervallenProperties
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.context.annotation.Bean

/**
 * De afvalmodule. Per tenant en per request beslist de centrale gate op de permission-flag `permission.afval.enabled` en de
 * koppeling `afval` in het tenantbestand (url en sleutel). De module heeft nog geen bevraging: die volgt in eigen tickets
 * van epic #616.
 */
@AutoConfiguration(after = [KoppelingAutoConfiguration::class])
class AfvalAutoConfiguration {
    /** Laat de gate, de frontend-modulelijst en de modulematrix de permission-flag van de module kennen. */
    @Bean
    fun afvalModuleFlag(): ModuleFlag = AFVAL_MODULE

    /** De oude instellingen onder `nl-portal.config.afval` zijn vervallen: staan ze nog gezet, dan weigert core het opstarten. */
    @Bean
    fun afvalVervallenProperties() = VervallenProperties("afval", "nl-portal.config.afval", vervanging = "koppelingen.${AfvalKoppeling.NAAM}")
}