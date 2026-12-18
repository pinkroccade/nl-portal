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
package nl.nlportal.core.frontend.domain

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonValue
import nl.nlportal.core.frontend.configuration.FrontendConfigurationProperties.FrontendProperties

data class FrontendData(
    var theme: FrontendTheme = FrontendTheme(),
    var properties: FrontendProperties = FrontendProperties(),
    var toggles: FrontendToggles = FrontendToggles(),
    var modules: Map<String, FrontendModuleProperties>? = emptyMap(),
)

/**
 * Het thema van de tenant zoals de frontend het leest (`theme` in `GET /api/public/frontend`); komt uit `Thema` in het tenantbestand.
 * `logo` en `style` zijn het bestaande contract; `title` en `favicon` zijn additief.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
data class FrontendTheme(
    val title: String? = null,
    val logo: String? = null,
    val favicon: String? = null,
    val style: String? = null,
    /** De ingestelde footerlinks per sleutel (alleen de URL); een niet ingestelde link ontbreekt, zonder links ontbreekt het blok. */
    val footer: Map<String, String>? = null,
)

/** De gezondheid van een module zoals de frontend die leest: `up`, `degraded` of `unknown` (uit of niet te beoordelen). */
enum class ModuleGezondheidStatus(
    @get:JsonValue val waarde: String,
) {
    UP("up"),
    DEGRADED("degraded"),
    UNKNOWN("unknown"),
}

/**
 * De status van een module in de modulelijst van de frontend: of de module voor de tenant bruikbaar is (`enabled`, het bestaande
 * contract) en hoe gezond hij is (`status`, additief). Alleen de uitkomst: geen flagdefinitie, context of foutdetails.
 */
class FrontendModuleProperties {
    var enabled: Boolean = false
    var status: ModuleGezondheidStatus = ModuleGezondheidStatus.UNKNOWN
}