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
package nl.nlportal.core.frontend.service

import dev.openfeature.sdk.EvaluationContext
import nl.nlportal.core.featureflag.FeatureFlag
import nl.nlportal.core.featureflag.FeatureGate
import nl.nlportal.core.featureflag.ToggleType
import nl.nlportal.core.frontend.configuration.FrontendConfigurationProperties
import nl.nlportal.core.frontend.domain.FrontendModuleProperties
import nl.nlportal.core.frontend.domain.FrontendTheme
import nl.nlportal.core.frontend.domain.FrontendData
import nl.nlportal.core.frontend.domain.FrontendToggles
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.util.Mapper

class FrontendConfigurationService(
    private val frontendConfigurationProperties: FrontendConfigurationProperties,
    private val featureGate: FeatureGate,
    private val moduleGate: ModuleGate,
    tenantDirectory: () -> TenantDirectory,
) {
    /** Pas bij het eerste gebruik opgelost: een context zonder tenancy faalt pas wanneer het thema gevraagd wordt (zoals bij de [ModuleGate]). */
    private val directory: TenantDirectory by lazy(tenantDirectory)

    fun getFrontendData(
        oin: Oin,
        context: EvaluationContext,
    ): FrontendData =
        FrontendData(
            modules = getModules(oin),
            toggles = getToggles(context),
            properties = frontendConfigurationProperties.properties,
            theme = getTheme(oin),
        )

    /** Het thema van de tenant [oin] uit het tenantbestand; een onbekende tenant is een fout, nooit een standaardthema. */
    private fun getTheme(oin: Oin): FrontendTheme {
        val thema = (directory.forOin(oin) ?: throw TenantContextMissingException()).thema
        return FrontendTheme(title = thema.titel, logo = thema.logo, favicon = thema.favicon, style = thema.stijl)
    }

    private fun getToggles(context: EvaluationContext): FrontendToggles {
        fun enabled(flag: FeatureFlag) = featureGate.isEnabled(flag, context)
        return FrontendToggles(
            messageCountEnabled = enabled(MESSAGE_COUNT),
            casesPartialSearchEnabled = enabled(CASES_PARTIAL_SEARCH),
            openProductEnabled = enabled(OPEN_PRODUCT),
            casesResultExplanationEnabled = enabled(CASES_RESULT_EXPLANATION),
            myInhabitantCountEnabled = enabled(MY_INHABITANT_COUNT),
            casesContactMomentsEnabled = enabled(CASES_CONTACT_MOMENTS),
            overviewIntroEnabled = enabled(OVERVIEW_INTRO),
            overviewMaintenanceAlertEnabled = enabled(OVERVIEW_MAINTENANCE_ALERT),
            custom = Mapper.get().writeValueAsString(featureGate.booleanMap(CUSTOM_TOGGLES_KEY, context)),
        )
    }

    /** De modules die voor de tenant [oin] bruikbaar zijn (flag en configuratie), per modulenaam. */
    fun getModules(oin: Oin): Map<String, FrontendModuleProperties> = moduleGate.status(oin).mapValues { (_, enabled) -> FrontendModuleProperties().apply { this.enabled = enabled } }

    private companion object {
        fun frontendFlag(name: String) = FeatureFlag("ops.frontend.$name", ToggleType.OPS)

        val MESSAGE_COUNT = frontendFlag("message-count")
        val CASES_PARTIAL_SEARCH = frontendFlag("cases-partial-search")
        val OPEN_PRODUCT = frontendFlag("open-product")
        val CASES_RESULT_EXPLANATION = frontendFlag("cases-result-explanation")
        val MY_INHABITANT_COUNT = frontendFlag("my-inhabitant-count")
        val CASES_CONTACT_MOMENTS = frontendFlag("cases-contact-moments")
        val OVERVIEW_INTRO = frontendFlag("overview-intro")
        val OVERVIEW_MAINTENANCE_ALERT = frontendFlag("overview-maintenance-alert")
        const val CUSTOM_TOGGLES_KEY = "ops.frontend.custom-toggles"
    }
}