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
package nl.nlportal.zgw.taak.autoconfigure

import nl.nlportal.core.modulegate.ModuleBeoordeling
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.zgw.taak.TAAK_MODULE
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import nl.nlportal.machtigingsbereik.Bereik
import nl.nlportal.machtigingsbereik.Machtigingsbereik
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.Omgevingstype
import nl.nlportal.documentenapi.service.VirusScanService
import nl.nlportal.documentenapi.service.VirusscanVerplichting
import nl.nlportal.core.tenancy.TenantDirectory
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.documentenapi.service.DocumentenApiService
import nl.nlportal.form.autoconfigure.FormAutoConfiguration
import nl.nlportal.form.service.ObjectsApiFormDefinitionService
import nl.nlportal.zgw.objectenapi.client.ObjectsApiClient
import nl.nlportal.zgw.taak.service.TaakService
import nl.nlportal.zgw.taak.tenant.TaakConfiguratie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.mock
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment
import org.springframework.core.env.SystemEnvironmentPropertySource

internal class TaakAutoConfigurationTest {
    private val objectenKoppeling = mapOf("objectenapi" to TestTenants.koppeling("http://objecten.example"))
    private val taakModule = mapOf("taak" to TaakConfiguratie("http://objecten.example/api/v2/objecttypes/1", "http://objecten.example/api/v2/objecttypes/2"))

    private fun runner(directory: TenantDirectory) =
        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TaakAutoConfiguration::class.java))
            .withBean(TenantDirectory::class.java, { directory })
            .withBean(ObjectsApiClient::class.java, { mock<ObjectsApiClient>() })
            .withBean(DocumentenApiService::class.java, { mock<DocumentenApiService>() })
            .withBean(Machtigingsbereik::class.java, { Machtigingsbereik { Bereik.Onbeperkt } })
            .withBean(ObjectsApiFormDefinitionService::class.java, { mock<ObjectsApiFormDefinitionService>() })

    private val volledig = runner(TestTenants.directory(TestTenants.tenant(koppelingen = objectenKoppeling, modules = taakModule)))

    @Test
    fun `de taakservice is beschikbaar als een tenant modules taak en de koppeling heeft`() {
        volledig.run { context -> assertThat(context).hasSingleBean(TaakService::class.java) }
    }

    @Test
    fun `een tenant met modules taak maar zonder koppeling objectenapi weigert het opstarten met het OIN, zonder waarde`() {
        val oin = Oin("00000099000000000002")
        runner(TestTenants.directory(TestTenants.tenant(oin = oin, modules = taakModule))).run { context ->
            assertThat(context).hasFailed()
            assertThat(melding(context.startupFailure)).contains("00000099000000000002", "koppelingen.objectenapi").doesNotContain("objecttypes")
        }
    }

    private fun metOmgeving(type: Omgevingstype) = TestTenants.tenant(koppelingen = objectenKoppeling, modules = taakModule).copy(omgevingstype = type)

    @Test
    fun `productie of acceptatie met modules taak weigert het opstarten zonder virusscanner, zonder het OIN te verliezen`() {
        for (type in listOf(Omgevingstype.PRODUCTIE, Omgevingstype.ACCEPTATIE)) {
            runner(TestTenants.directory(metOmgeving(type))).run { context ->
                assertThat(context).describedAs(type.waarde).hasFailed()
                assertThat(melding(context.startupFailure)).contains("virusscan", TestTenants.BOSRAND.value, "nl-portal.config.virusscan.clamav.enabled")
            }
        }
    }

    @Test
    fun `productie met modules taak en een virusscanner start`() {
        runner(TestTenants.directory(metOmgeving(Omgevingstype.PRODUCTIE)))
            .withBean(VirusScanService::class.java, { mock<VirusScanService>() })
            .run { context -> assertThat(context).hasNotFailed() }
    }

    @Test
    fun `productie zonder modules taak start zonder virusscanner, en test met modules taak ook`() {
        val zonderTaak = TestTenants.tenant().copy(omgevingstype = Omgevingstype.PRODUCTIE)
        runner(TestTenants.directory(zonderTaak)).run { context -> assertThat(context).hasNotFailed() }
        runner(TestTenants.directory(metOmgeving(Omgevingstype.TEST))).run { context -> assertThat(context).hasNotFailed() }
    }

    @Test
    fun `de virusscan is verplicht voor productie en acceptatie met modules taak, en nergens anders`() {
        for (type in Omgevingstype.entries) {
            runner(TestTenants.directory(metOmgeving(type)))
                .withBean(VirusScanService::class.java, { mock<VirusScanService>() })
                .run { context ->
                    val verwacht = type == Omgevingstype.PRODUCTIE || type == Omgevingstype.ACCEPTATIE
                    assertThat(context.getBean(VirusscanVerplichting::class.java).verplicht()).describedAs(type.waarde).isEqualTo(verwacht)
                }
        }
        val zonderTaak = TestTenants.tenant().copy(omgevingstype = Omgevingstype.PRODUCTIE)
        runner(TestTenants.directory(zonderTaak)).run { context ->
            assertThat(context.getBean(VirusscanVerplichting::class.java).verplicht()).isFalse()
        }
    }

    private fun metGate(flagAan: Boolean) =
        mock<ModuleGate> {
            on { beoordeel(any(), any()) } doAnswer { ModuleBeoordeling(TAAK_MODULE.module, Oin(it.getArgument<String>(1)), geconfigureerd = true, flag = flagAan) }
        }

    @Test
    fun `acceptatie met modules taak maar de taakflag uit start zonder virusscanner en maakt de scan niet verplicht`() {
        runner(TestTenants.directory(metOmgeving(Omgevingstype.ACCEPTATIE)))
            .withBean(ModuleGate::class.java, { metGate(flagAan = false) })
            .run { context ->
                assertThat(context).hasNotFailed()
                assertThat(context.getBean(VirusscanVerplichting::class.java).verplicht()).isFalse()
            }
    }

    @Test
    fun `acceptatie met modules taak en de taakflag aan weigert het opstarten zonder virusscanner`() {
        runner(TestTenants.directory(metOmgeving(Omgevingstype.ACCEPTATIE)))
            .withBean(ModuleGate::class.java, { metGate(flagAan = true) })
            .run { context -> assertThat(context).hasFailed() }
    }

    private fun melding(fout: Throwable?) = generateSequence(fout) { it.cause }.map { it.message }.joinToString()

    // Een omgevingsvariabele (hoofdletters met underscores) wordt als systeemomgeving gelezen, zoals de runtime dat doet.
    private fun bron(waarden: Map<String, String>) =
        if (waarden.keys.all { it == it.uppercase() }) {
            SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, waarden.toMutableMap<String, Any>())
        } else {
            MapPropertySource("oud", waarden)
        }
}