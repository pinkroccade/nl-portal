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
package nl.nlportal.zakenapi.autoconfigure

import nl.nlportal.catalogiapi.client.CatalogiApiClient
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.core.koppeling.KoppelingAutoConfiguration
import nl.nlportal.core.tenancy.GeheimenBron
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.documentenapi.client.DocumentenApiClient
import nl.nlportal.machtigingsbereik.BereikConfiguratie
import nl.nlportal.machtigingsbereik.MachtigingsbereikConfiguratie
import nl.nlportal.machtigingsbereik.MachtigingsbereikTenantConfiguratie
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import nl.nlportal.zakenapi.client.ZakenTenantConfiguratie
import nl.nlportal.zakenapi.service.ZaakBronnen
import nl.nlportal.zgw.objectenapi.service.ObjectenApiService
import nl.nlportal.core.koppeling.ZgwJwtGenerator
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.assertj.AssertableApplicationContext
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource
import org.springframework.web.reactive.function.client.WebClient

/** De opstartregels van de zaakbronnen: een bereik per bron voor een onbekende bron weigert het opstarten (ZB-M2). */
class ZakenApiAutoConfigurationTest {
    private val bosrand = TestTenants.BOSRAND
    private val koppeling = TestTenants.zgwKoppeling("http://localhost:8001", "nl-portal", "zaken-secret")

    private fun runner(
        directory: TenantDirectory = TestTenants.directory(TestTenants.tenant(koppelingen = mapOf("zakenapi" to koppeling), modules = mapOf(ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron()))),
        omgevingsvariabelen: Map<String, Any> = emptyMap(),
    ) = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(KoppelingAutoConfiguration::class.java, ZakenApiAutoConfiguration::class.java))
        .withBean(WebClient.Builder::class.java, { WebClient.builder() })
        .withBean(ZgwJwtGenerator::class.java, { ZgwJwtGenerator() })
        .withBean(TenantDirectory::class.java, { directory })
        .withBean(GeheimenBron::class.java, { TestTenants.ALLE_GEHEIMEN })
        .withBean(CatalogiApiClient::class.java, { mock() })
        .withBean(DocumentenApiService::class.java, { mock() })
        .withBean(DocumentenApiClient::class.java, { mock() })
        .withBean(ObjectenApiService::class.java, { mock() })
        .withBean(Machtigingsbereik::class.java, { Machtigingsbereik { Bereik.Onbeperkt } })
        .withInitializer { it.environment.propertySources.addFirst(SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, omgevingsvariabelen)) }

    private fun melding(context: AssertableApplicationContext) = generateSequence(context.startupFailure) { it.cause }.map { it.message }.joinToString()

    @Test
    fun `de module start zonder oude properties`() {
        runner().run { context -> assertThat(context).hasNotFailed() }
    }

    @Test
    fun `de zaakbronnen zijn beschikbaar als bean`() {
        runner().run { context -> assertThat(context).hasSingleBean(ZaakBronnen::class.java) }
    }

    @Test
    fun `een bereik per bron voor een bron die de tenant niet kent weigert het opstarten met de OIN en zonder de sleutel (ZB-M2)`() {
        val machtigingen =
            MachtigingsbereikConfiguratie(
                bereiken = listOf(BereikConfiguratie("5d0e0a4e-3f4e-4b5b-9d1e-3b7a3f1d8a11", "bereik", zaaktypenPerBron = mapOf("geheime-bron" to listOf("7f202c60-5b60-4d7d-9f30-5d9c5b3fac33")))),
            )
        val directory =
            TestTenants.directory(
                TestTenants.tenant(
                    koppelingen = mapOf("zakenapi" to koppeling),
                    modules = mapOf(ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron(), MachtigingsbereikTenantConfiguratie.NAAM to machtigingen),
                ),
            )

        runner(directory).run { context ->
            assertThat(context).hasFailed()
            assertThat(melding(context)).contains(bosrand.value, "zaaktypenPerBron").doesNotContain("geheime-bron")
        }
    }

    @Test
    fun `een bereik per bron voor een bron van de tenant start`() {
        val machtigingen =
            MachtigingsbereikConfiguratie(
                bereiken = listOf(BereikConfiguratie("5d0e0a4e-3f4e-4b5b-9d1e-3b7a3f1d8a11", "bereik", zaaktypenPerBron = mapOf("vergunningen" to listOf("7f202c60-5b60-4d7d-9f30-5d9c5b3fac33")))),
            )
        val bronnen = ZakenTestConfiguratie.metBronnen(ZakenTestConfiguratie.bron(), ZakenTestConfiguratie.bron(sleutel = "vergunningen"))
        val directory =
            TestTenants.directory(
                TestTenants.tenant(
                    koppelingen = mapOf("zakenapi" to koppeling),
                    modules = mapOf(ZakenTenantConfiguratie.NAAM to bronnen, MachtigingsbereikTenantConfiguratie.NAAM to machtigingen),
                ),
            )

        runner(directory).run { context -> assertThat(context).hasNotFailed() }
    }

    @Test
    fun `een bereik per bron voor de hoofdbron weigert het opstarten want voor de hoofdbron geldt zaaktypen`() {
        val machtigingen =
            MachtigingsbereikConfiguratie(
                bereiken = listOf(BereikConfiguratie("5d0e0a4e-3f4e-4b5b-9d1e-3b7a3f1d8a11", "bereik", zaaktypenPerBron = mapOf(ZakenTestConfiguratie.HOOFDBRON to listOf("7f202c60-5b60-4d7d-9f30-5d9c5b3fac33")))),
            )
        val directory =
            TestTenants.directory(
                TestTenants.tenant(
                    koppelingen = mapOf("zakenapi" to koppeling),
                    modules = mapOf(ZakenTenantConfiguratie.NAAM to ZakenTestConfiguratie.enkeleBron(), MachtigingsbereikTenantConfiguratie.NAAM to machtigingen),
                ),
            )

        runner(directory).run { context -> assertThat(context).hasFailed() }
    }
}