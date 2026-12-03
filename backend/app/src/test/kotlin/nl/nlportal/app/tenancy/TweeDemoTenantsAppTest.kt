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
package nl.nlportal.app.tenancy

import dev.openfeature.sdk.EvaluationContext
import dev.openfeature.sdk.FeatureProvider
import dev.openfeature.sdk.ImmutableContext
import dev.openfeature.sdk.MutableContext
import dev.openfeature.sdk.Value
import dev.openfeature.sdk.exceptions.GeneralError
import nl.nlportal.berichten.BERICHTEN_MODULE
import nl.nlportal.besluiten.BESLUITEN_MODULE
import nl.nlportal.core.featureflag.FeatureContextFactory
import nl.nlportal.core.featureflag.FeatureFlagAutoConfiguration
import nl.nlportal.core.featureflag.FeatureFlagProperties
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.tenancy.Oin
import nl.nlportal.core.tenancy.TenantDefinition
import nl.nlportal.core.tenancy.TenantFileLoader
import nl.nlportal.core.tenancy.TenantModules
import nl.nlportal.documentenapi.DOCUMENTENAPIS_MODULE
import nl.nlportal.haalcentraalbrp.BRP_MODULE
import nl.nlportal.kvk.KVK_MODULE
import nl.nlportal.openklant.OPENKLANT_MODULE
import nl.nlportal.openproduct.OPENPRODUCT_MODULE
import nl.nlportal.payment.direct.PAYMENT_DIRECT_MODULE
import nl.nlportal.zaken.ZAKEN_MODULE
import nl.nlportal.zgw.taak.TAAK_MODULE
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import java.nio.file.Path

/**
 * Seam: de twee demo-tenants van docker-compose (De Bosrand en Het Wijde Veld, #522) zoals de runtime ze laadt: de validator staat ze
 * samen toe, en domeinen, realms, sleutels, koppelingen en modules (flagd, per tenant) zijn gescheiden. De flagd-bestanden worden
 * evalueerd met de echte flagd-provider op de evaluatiecontext van de tenant, dus ook de targetingregels zijn getoetst.
 */
class TweeDemoTenantsAppTest {
    private val resultaat = TenantFileLoader(modules = TenantModules.ontdek()).load(Path.of("../../docker-compose/imports/tenants"))
    private val bosrand = tenant(BOSRAND)
    private val wijdeVeld = tenant(WIJDE_VELD)

    private fun tenant(oin: String): TenantDefinition = resultaat.tenants.single { it.oin == Oin(oin) }

    @Test
    fun `de validator staat de twee demo-tenants samen toe`() {
        assertThat(resultaat.violations).isEmpty()
        assertThat(resultaat.tenants.map { it.oin.value }).containsExactlyInAnyOrder(BOSRAND, WIJDE_VELD)
    }

    @Test
    fun `Het Wijde Veld heeft zijn eigen domein, realm en sleutel`() {
        assertThat(wijdeVeld.domeinen).containsExactly("hetwijdeveld.localhost")
        assertThat(bosrand.domeinen).doesNotContain("hetwijdeveld.localhost")
        assertThat(wijdeVeld.domeinen).doesNotContainAnyElementsOf(bosrand.domeinen)
        assertThat(wijdeVeld.authenticatie.issuer).isNotEqualTo(bosrand.authenticatie.issuer).endsWith("/realms/$WIJDE_VELD")
        assertThat(wijdeVeld.authenticatie.sleutelBestand).startsWith("$WIJDE_VELD/").isNotEqualTo(bosrand.authenticatie.sleutelBestand)
    }

    @Test
    fun `de koppelingen van de tenants wijzen naar eigen bronnen en eigen geheimen`() {
        val urlsBosrand =
            bosrand.koppelingen.values
                .map { it.url }
                .toSet()
        assertThat(wijdeVeld.koppelingen).isNotEmpty()
        assertThat(wijdeVeld.koppelingen.values.map { it.url }).doesNotContainAnyElementsOf(urlsBosrand)

        val geheimen = wijdeVeld.koppelingen.values.flatMap { listOfNotNull(it.auth.secret, it.auth.waarde, it.auth.token) }
        assertThat(geheimen.map { it.naam }).allMatch { it.startsWith("$WIJDE_VELD.") }
    }

    @Test
    fun `Het Wijde Veld heeft andere modules aan dan De Bosrand, en elke module die aan staat heeft zijn configuratie`() {
        val bosrandAan = aanVoor(bosrand)
        val wijdeVeldAan = aanVoor(wijdeVeld)

        assertThat(wijdeVeldAan).containsExactly("haalcentraal-brp")
        assertThat(bosrandAan).contains("haalcentraal-brp", "zaken", "taak")
        assertThat(bosrandAan).isNotEqualTo(wijdeVeldAan)
        assertThat(MODULES.filter { it.module in wijdeVeldAan }).allMatch { it.isConfiguredFor(wijdeVeld) }
        // Een module die voor Het Wijde Veld uit staat, is voor hem ook zonder flag niet geconfigureerd: de twee instellingen lopen niet uiteen.
        assertThat(MODULES.filter { it.module !in wijdeVeldAan }).noneMatch { it.isConfiguredFor(wijdeVeld) }
    }

    @Test
    fun `een tenant die niet bestaat krijgt in geen enkel flagbestand een module`() {
        val onbekend = ImmutableContext(mapOf(FeatureContextFactory.TENANT to Value("00000099000000000099")))
        VLAGBESTANDEN.forEach { bestand ->
            val aan = MODULES.filter { permissie(bestand, it, onbekend) }
            assertThat(aan).describedAs(bestand).isEmpty()
        }
    }

    private fun aanVoor(tenant: TenantDefinition): List<String> {
        val context = FeatureContextFactory(FeatureFlagProperties.Context()).create(tenant.oin)
        return MODULES.filter { permissie(DEMO_VLAGGEN, it, context) }.map { it.module }
    }

    private fun permissie(
        bestand: String,
        module: ModuleFlag,
        context: EvaluationContext,
    ): Boolean = provider(bestand).getBooleanEvaluation(module.flag.key, false, context).value

    companion object {
        const val BOSRAND = "00000099000000000001"
        const val WIJDE_VELD = "00000099000000000002"
        private const val VLAGMAP = "../../docker-compose/imports/flags/"
        private const val DEMO_VLAGGEN = "nl-portal.demo.flagd.json"
        private val VLAGBESTANDEN = listOf("nl-portal.flagd.json", DEMO_VLAGGEN)
        private val MODULES: List<ModuleFlag> =
            listOf(BRP_MODULE, KVK_MODULE, PAYMENT_DIRECT_MODULE, BERICHTEN_MODULE, BESLUITEN_MODULE, DOCUMENTENAPIS_MODULE, OPENKLANT_MODULE, OPENPRODUCT_MODULE, TAAK_MODULE, ZAKEN_MODULE)
        private val providers = mutableMapOf<String, FeatureProvider>()

        // Een eigen provider per bestand, niet de JVM-brede OpenFeatureAPI: die zou de provider van andere testcontexten vervangen.
        private fun provider(bestand: String): FeatureProvider =
            providers.getOrPut(bestand) {
                FeatureFlagAutoConfiguration()
                    .featureProvider(FeatureFlagProperties().apply { file = Path.of(VLAGMAP + bestand).toString() })
                    .also(::initialiseer)
            }

        // De bestandsprovider heeft een deadline van 1 s voor zijn eerste lezing; bij een koude JVM haalt hij die soms niet.
        private fun initialiseer(provider: FeatureProvider) {
            repeat(4) {
                try {
                    return provider.initialize(MutableContext())
                } catch (_: GeneralError) {
                    // de volgende poging heeft de klassen al geladen; op een volgelopen CI-runner kan de eerste lezing herhaaldelijk de deadline missen
                    Thread.sleep(500)
                }
            }
            provider.initialize(MutableContext())
        }

        @JvmStatic
        @AfterAll
        fun sluit() {
            providers.values.forEach { it.shutdown() }
            providers.clear()
        }
    }
}