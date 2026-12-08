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

import dev.openfeature.sdk.EvaluationContext
import nl.nlportal.afval.AFVAL_MODULE
import nl.nlportal.afval.client.DiftarClient
import nl.nlportal.afval.graphql.AfvalQuery
import nl.nlportal.afval.service.AfvalService
import nl.nlportal.core.featureflag.FeatureContextFactory
import nl.nlportal.core.featureflag.FeatureFlag
import nl.nlportal.core.featureflag.FeatureFlagProperties
import nl.nlportal.core.featureflag.FeatureGate
import nl.nlportal.core.koppeling.KoppelingRegister
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.tenancy.VervallenProperties
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.haalcentraalbrp.BRP_MODULE
import nl.nlportal.haalcentraalbrp.service.HaalCentraalBrpService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource

internal class AfvalAutoConfigurationTest {
    private val contextRunner =
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AfvalAutoConfiguration::class.java))
            .withUserConfiguration(Afhankelijkheden::class.java)

    @Test
    fun `de context start met alleen de module-flag van afval`() {
        contextRunner
            .run { context ->
                assertThat(context).hasNotFailed()
                assertThat(context).hasSingleBean(ModuleFlag::class.java)
                assertThat(context.getBean(ModuleFlag::class.java)).isSameAs(AFVAL_MODULE)
                assertThat(AFVAL_MODULE.flag.key).isEqualTo("permission.afval.enabled")
                assertThat(AFVAL_MODULE.koppelingen).containsExactly("afval")
                assertThat(AFVAL_MODULE.requires).containsExactly(BRP_MODULE)
                assertThat(AFVAL_MODULE.moduleConfiguratie).isNull()
            }
    }

    @Test
    fun `de context heeft precies één AfvalService, één DiftarClient en één AfvalQuery`() {
        contextRunner
            .run { context ->
                assertThat(context).hasNotFailed()
                assertThat(context).hasSingleBean(AfvalService::class.java)
                assertThat(context).hasSingleBean(DiftarClient::class.java)
                assertThat(context).hasSingleBean(AfvalQuery::class.java)
            }
    }

    @Test
    fun `een eigen AfvalQuery gaat voor`() {
        val eigenQuery = AfvalQuery(eigenBrpService())
        contextRunner
            .withBean(AfvalQuery::class.java, { eigenQuery })
            .run { context ->
                assertThat(context).hasSingleBean(AfvalQuery::class.java)
                assertThat(context.getBean(AfvalQuery::class.java)).isSameAs(eigenQuery)
                assertThat(context).hasSingleBean(AfvalService::class.java)
            }
    }

    @Test
    fun `een eigen AfvalService gaat voor`() {
        val eigenService = eigenBrpService()
        contextRunner
            .withBean(AfvalService::class.java, { eigenService })
            .run { context ->
                assertThat(context).hasSingleBean(AfvalService::class.java)
                assertThat(context.getBean(AfvalService::class.java)).isSameAs(eigenService)
                assertThat(context).hasSingleBean(DiftarClient::class.java)
            }
    }

    @Test
    fun `een eigen DiftarClient gaat voor`() {
        val eigenClient = DiftarClient(TestTenants.register())
        contextRunner
            .withBean(DiftarClient::class.java, { eigenClient })
            .run { context ->
                assertThat(context).hasSingleBean(DiftarClient::class.java)
                assertThat(context.getBean(DiftarClient::class.java)).isSameAs(eigenClient)
                assertThat(context).hasSingleBean(AfvalService::class.java)
            }
    }

    @Test
    fun `de oude instellingen zijn vervallen, in yml-schrijfwijze en als omgevingsvariabele, en weigeren het opstarten`() {
        contextRunner
            .run { context ->
                val vervallen = context.getBean(VervallenProperties::class.java)
                assertThat(vervallen).isEqualTo(VervallenProperties("afval", "nl-portal.config.afval", "koppelingen.afval"))
                listOf(
                    mapOf("nl-portal.config.afval.url" to "http://oud"),
                    mapOf("nl-portal.config.afval.properties.api-key" to "x"),
                    mapOf("NL_PORTAL_CONFIG_AFVAL_URL" to "x"),
                ).forEach { oud ->
                    val omgeving = StandardEnvironment().apply { propertySources.addFirst(bron(oud)) }
                    val fout = assertThrows<IllegalStateException>(oud.keys.first()) { vervallen.controleer(omgeving) }
                    assertThat(fout.message).contains("koppelingen.afval").doesNotContain("modules.afval", "http://oud")
                }
            }
    }

    // Een omgevingsvariabele (hoofdletters met underscores) wordt als systeemomgeving gelezen, zoals de runtime dat doet.
    private fun bron(waarden: Map<String, String>) = if (waarden.keys.all { it == it.uppercase() }) SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, waarden.toMutableMap<String, Any>()) else MapPropertySource("oud", waarden)

    private fun eigenBrpService(): AfvalService = AfvalService(HaalCentraalBrpService(TestTenants.register(), TestTenants.directory()), DiftarClient(TestTenants.register()), Uit(), FeatureContextFactory(FeatureFlagProperties.Context()))

    /** De feature-gate van de test: elke toggle staat uit. */
    private class Uit : FeatureGate {
        override fun isEnabled(
            flag: FeatureFlag,
            context: EvaluationContext,
        ): Boolean = false
    }

    /** De beans waar de afvalmodule op rekent: het koppelingregister, de BRP-service en de feature-gate; de context leest geen tenantgegevens. */
    @Configuration
    internal class Afhankelijkheden {
        @Bean
        fun koppelingRegister(): KoppelingRegister = TestTenants.register()

        @Bean
        fun haalCentraalBrpService(koppelingRegister: KoppelingRegister): HaalCentraalBrpService = HaalCentraalBrpService(koppelingRegister, TestTenants.directory())

        @Bean
        fun featureGate(): FeatureGate = Uit()

        @Bean
        fun featureContextFactory(): FeatureContextFactory = FeatureContextFactory(FeatureFlagProperties.Context())
    }
}