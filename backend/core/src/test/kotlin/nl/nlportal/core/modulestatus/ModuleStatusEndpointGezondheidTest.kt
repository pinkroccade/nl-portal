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
package nl.nlportal.core.modulestatus

import dev.openfeature.sdk.OpenFeatureAPI
import dev.openfeature.sdk.providers.memory.Flag
import dev.openfeature.sdk.providers.memory.InMemoryProvider
import nl.nlportal.core.featureflag.FeatureContextFactory
import nl.nlportal.core.featureflag.FeatureFlagProperties
import nl.nlportal.core.featureflag.OpenFeatureFeatureGate
import nl.nlportal.core.modulegate.ModuleFlag
import nl.nlportal.core.modulegate.ModuleGate
import nl.nlportal.core.testing.TestTenants
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** De modulematrix met gezondheid per tenant en module (#667): geconfigureerd, flag, bruikbaar, gezondheid en laatste fout. */
class ModuleStatusEndpointGezondheidTest {
    private val bosrand = TestTenants.BOSRAND
    private val wijdeVeld = TestTenants.WIJDE_VELD
    private val registry = ModuleStatusRegistry()
    private val zaken = ModuleFlag("zaken", koppelingen = setOf("zaken"), bronnen = setOf("zakenapi"))

    /** Flag aan voor [aan]; `wijdeVeld` heeft geen koppeling `zaken` als [wijdeVeldGeconfigureerd] uit staat. */
    private fun endpoint(
        aan: Set<String>,
        wijdeVeldGeconfigureerd: Boolean = true,
    ): ModuleStatusEndpoint {
        val api = OpenFeatureAPI.getInstance()
        api.setProviderAndWait(
            InMemoryProvider(
                mapOf(
                    "permission.zaken.enabled" to
                        Flag
                            .builder<Boolean>()
                            .variant("on", true)
                            .variant("off", false)
                            .defaultVariant("off")
                            .contextEvaluator { _, context -> context.getValue("tenant")?.asString() in aan }
                            .build(),
                ),
            ),
        )

        fun tenant(oin: nl.nlportal.core.tenancy.Oin) = TestTenants.tenant(oin, koppelingen = mapOf("zaken" to TestTenants.koppeling("http://bron.example/zaken", oin = oin)))
        val gate =
            ModuleGate(
                OpenFeatureFeatureGate(api.client),
                FeatureContextFactory(FeatureFlagProperties.Context()),
                listOf(zaken),
                TestTenants.directory(tenant(bosrand), if (wijdeVeldGeconfigureerd) tenant(wijdeVeld) else TestTenants.tenant(wijdeVeld)),
            )
        return ModuleStatusEndpoint(registry, gate)
    }

    private fun rij(
        endpoint: ModuleStatusEndpoint,
        oin: nl.nlportal.core.tenancy.Oin,
    ) = endpoint
        .modules()
        .single { it.module == "zaken" }
        .tenants
        .single { it.tenant == oin.value }

    @Test
    fun `een module zonder verkeer is up zodra de controle de bron bereikbaar vond`() {
        val endpoint = endpoint(setOf(bosrand.value, wijdeVeld.value))
        assertThat(endpoint.modules().single { it.module == "zaken" }.status).isEqualTo(ModuleState.UNKNOWN)

        registry.recordControle(bosrand, "zaken", null)

        assertThat(endpoint.modules().single { it.module == "zaken" }.status).isEqualTo(ModuleState.UP)
        assertThat(rij(endpoint, bosrand).gezondheid).isEqualTo(ModuleState.UP)
        assertThat(rij(endpoint, wijdeVeld).gezondheid).isEqualTo(ModuleState.UNKNOWN)
    }

    @Test
    fun `de gezondheid en de laatste fout staan per tenant in de matrix`() {
        val endpoint = endpoint(setOf(bosrand.value, wijdeVeld.value))
        repeat(3) { registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE) }
        registry.recordControle(wijdeVeld, "zaken", null)

        assertThat(rij(endpoint, bosrand).gezondheid).isEqualTo(ModuleState.DEGRADED)
        assertThat(rij(endpoint, bosrand).laatsteFout?.oorzaak).isEqualTo(Oorzaak.UNREACHABLE)
        assertThat(rij(endpoint, wijdeVeld).gezondheid).isEqualTo(ModuleState.UP)
        assertThat(rij(endpoint, wijdeVeld).laatsteFout).isNull()
        assertThat(endpoint.modules().single { it.module == "zaken" }.status).isEqualTo(ModuleState.UP)
    }

    @Test
    fun `als elke gemeten tenant verstoord is, is de module degraded`() {
        val endpoint = endpoint(setOf(bosrand.value, wijdeVeld.value))
        repeat(3) { registry.recordControle(bosrand, "zaken", Oorzaak.UNREACHABLE) }
        repeat(3) { registry.recordControle(wijdeVeld, "zaken", Oorzaak.TOEGANG_GEWEIGERD) }

        assertThat(endpoint.modules().single { it.module == "zaken" }.status).isEqualTo(ModuleState.DEGRADED)
    }

    @Test
    fun `een tenant zonder flag of zonder configuratie toont dat als gezondheid`() {
        val uit = endpoint(setOf(bosrand.value))
        assertThat(rij(uit, wijdeVeld).gezondheid).isEqualTo(ModuleState.DISABLED)
        assertThat(rij(uit, wijdeVeld).laatsteFout).isNull()

        val zonderConfiguratie = endpoint(setOf(bosrand.value, wijdeVeld.value), wijdeVeldGeconfigureerd = false)
        assertThat(rij(zonderConfiguratie, wijdeVeld).gezondheid).isEqualTo(ModuleState.NOT_CONFIGURED)
    }
}