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
package nl.nlportal.afval.tenant

import nl.nlportal.core.tenancy.TenantFileLoader
import nl.nlportal.core.tenancy.TenantFileResult
import nl.nlportal.core.tenancy.TenantFileViolation.Code
import nl.nlportal.core.tenancy.TenantModules
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** De fail-closed regel van #1042 met de echte module: gevonden via de ServiceLoader, zoals de runtime en de validator-CLI dat doen. */
internal class AfvalGemeentecodeTenantTest {
    @TempDir
    lateinit var dir: Path

    private val bosrand = "00000099000000000001"

    private fun laad(extra: String): TenantFileResult {
        Files.writeString(
            dir.resolve("$bosrand.yaml"),
            """
            oin: "$bosrand"
            naam: Gemeente
            omgevingstype: test
            inlogmiddelen: [gebruikersnaam]
            domeinen: [bosrand.example]
            thema:
              titel: De Bosrand
            authenticatie:
              issuer: https://login.example/realms/$bosrand
              sleutelBestand: /run/secrets/$bosrand/k.jwk
            """.trimIndent() + "\n" + extra,
        )
        return TenantFileLoader(modules = TenantModules.ontdek()).load(dir)
    }

    private val koppeling = "koppelingen:\n  afval:\n    url: https://diftar.example.nl/v1\n    auth:\n      type: geen\n"

    @Test
    fun `een tenant met de koppeling afval zonder gemeentecode wordt geweigerd`() {
        val result = laad(koppeling)

        assertThat(result.violations.map { it.code }).containsExactly(Code.GEMEENTECODE_ONTBREEKT)
        assertThat(result.violations.single().bericht).contains("afval")
    }

    @Test
    fun `een tenant met alleen het blok modules afval zonder gemeentecode wordt geweigerd`() {
        val result = laad("modules:\n  afval:\n    contactUrl: https://www.example.nl/contact\n")

        assertThat(result.violations.map { it.code }).containsExactly(Code.GEMEENTECODE_ONTBREEKT)
    }

    @Test
    fun `een tenant met de koppeling afval en een gemeentecode wordt geladen`() {
        val result = laad("gemeentecode: \"0518\"\n$koppeling")

        assertThat(result.violations).isEmpty()
        assertThat(result.tenants.single().gemeentecode).isEqualTo("0518")
    }
}