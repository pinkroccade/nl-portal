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
package nl.nlportal.core.tenancy

import nl.nlportal.core.tenancy.TenantFileViolation.Code
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.reflect.KClass

data class GemeenteProefConfiguratie(
    val optie: String? = null,
)

/** Een module die een gemeentecode vraagt zodra de tenant haar koppeling `gemeenteproef` heeft of haar configuratieblok. */
class GemeenteProefModule : TenantModuleConfiguratie<GemeenteProefConfiguratie> {
    override val naam = "gemeenteproef"
    override val klasse: KClass<GemeenteProefConfiguratie> = GemeenteProefConfiguratie::class

    override fun vereistGemeentecode(
        koppelingen: Set<String>,
        configuratie: GemeenteProefConfiguratie?,
    ) = configuratie != null || "gemeenteproef" in koppelingen
}

/** De gemeentecode op tenantniveau (#1042): optioneel, vier cijfers, per tenant, en verplicht voor een module die erom vraagt. */
class TenantGemeentecodeTest {
    @TempDir
    lateinit var dir: Path

    private val bosrand = "00000099000000000001"
    private val modules = TenantModules.van(listOf(GemeenteProefModule()))

    private fun schrijf(
        naam: String,
        inhoud: String,
    ) = Files.writeString(dir.resolve(naam), inhoud.trimIndent())

    private fun tenant(extra: String = "") = "oin: \"$bosrand\"\nnaam: Gemeente\ndomeinen: [bosrand.example]\nthema:\n  titel: De Bosrand\nauthenticatie:\n  issuer: https://login.example/realms/$bosrand\n  sleutelBestand: /run/secrets/$bosrand/k.jwk\n$extra\n"

    private val basis = "omgevingstype: test\ninlogmiddelen: [gebruikersnaam]\n"
    private val koppeling = "koppelingen:\n  gemeenteproef:\n    url: https://proef.example.nl\n    auth:\n      type: geen\n"

    private fun laad() = TenantFileLoader(modules = modules).load(dir)

    @Test
    fun `een tenant zonder gemeentecode heeft er geen`() {
        schrijf("base.yaml", basis)
        schrijf("$bosrand.yaml", tenant())

        val result = laad()

        assertThat(result.violations).isEmpty()
        assertThat(result.tenants.single().gemeentecode).isNull()
    }

    @Test
    fun `een gemeentecode van vier cijfers, met voorloopnul, komt in de tenant`() {
        schrijf("base.yaml", basis)
        schrijf("$bosrand.yaml", tenant("gemeentecode: \"0518\""))

        val result = laad()

        assertThat(result.violations).isEmpty()
        assertThat(result.tenants.single().gemeentecode).isEqualTo("0518")
    }

    @Test
    fun `een gemeentecode die geen vier cijfers is, is een ongeldige waarde`() {
        listOf("518", "05180", "05a8", " 0518", "").forEach { waarde ->
            schrijf("base.yaml", basis)
            schrijf("$bosrand.yaml", tenant("gemeentecode: \"$waarde\""))

            val result = laad()

            assertThat(result.violations.map { it.code }).describedAs("waarde '$waarde'").containsExactly(Code.ONGELDIGE_WAARDE)
            assertThat(result.violations.single().pad).isEqualTo("gemeentecode")
        }
    }

    @Test
    fun `elke gemeentecode die geen tekst is, wordt geweigerd met een melding over aanhalingstekens`() {
        // 0517 leest YAML als octaal getal, 518 als getal; ook een boolean, lijst of map is geen tekst.
        listOf("0517", "518", "true", "[0518]", "{ code: \"0518\" }").forEach { waarde ->
            schrijf("base.yaml", basis)
            schrijf("$bosrand.yaml", tenant("gemeentecode: $waarde"))

            val result = laad()

            assertThat(result.violations.map { it.code }).describedAs("waarde $waarde").containsExactly(Code.ONGELDIGE_WAARDE)
            assertThat(result.violations.single().pad).isEqualTo("gemeentecode")
            assertThat(result.violations.single().bericht).contains("aanhalingstekens")
        }
    }

    @Test
    fun `een gemeentecode komt nooit uit de gedeelde basis`() {
        schrijf("base.yaml", "$basis\ngemeentecode: \"0518\"\n")
        schrijf("$bosrand.yaml", tenant())

        val result = laad()

        assertThat(result.violations.filter { it.code == Code.NIET_ERFBARE_WAARDE_IN_BASIS }.map { it.pad }).containsExactly("gemeentecode")
    }

    @Test
    fun `een module die een gemeentecode vraagt zonder dat de tenant er een heeft, via de koppeling, weigert de tenant`() {
        schrijf("base.yaml", basis)
        schrijf("$bosrand.yaml", tenant(koppeling))

        val result = laad()

        assertThat(result.violations.map { it.code }).containsExactly(Code.GEMEENTECODE_ONTBREEKT)
        assertThat(result.violations.single().pad).isEqualTo("gemeentecode")
        assertThat(result.violations.single().bericht).contains("gemeenteproef")
    }

    @Test
    fun `een module die een gemeentecode vraagt zonder dat de tenant er een heeft, via het configuratieblok, weigert de tenant`() {
        schrijf("base.yaml", basis)
        schrijf("$bosrand.yaml", tenant("modules:\n  gemeenteproef:\n    optie: x"))

        assertThat(laad().violations.map { it.code }).containsExactly(Code.GEMEENTECODE_ONTBREEKT)
    }

    @Test
    fun `een module die een gemeentecode vraagt is tevreden met een gemeentecode`() {
        schrijf("base.yaml", basis)
        schrijf("$bosrand.yaml", tenant("gemeentecode: \"0518\"\n$koppeling"))

        val result = laad()

        assertThat(result.violations).isEmpty()
        assertThat(result.tenants.single().gemeentecode).isEqualTo("0518")
    }

    @Test
    fun `een module die er niet om vraagt, vraagt er nooit om`() {
        val proef = ProefModule()

        assertThat(proef.vereistGemeentecode(setOf("proef"), ProefConfiguratie(brpVelden = emptyList()))).isFalse
        assertThat(proef.vereistGemeentecode(emptySet(), null)).isFalse
    }

    @Test
    fun `een tenant die de module niet gebruikt heeft geen gemeentecode nodig`() {
        schrijf("base.yaml", basis)
        schrijf("$bosrand.yaml", tenant())

        assertThat(laad().violations).isEmpty()
    }
}