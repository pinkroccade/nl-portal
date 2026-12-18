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
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * Seam: `thema.logo` en `thema.favicon` die naar de assetmap verwijzen (`/api/public/tenant-assets/<naam>`) zoals de loader ze bij het opstarten
 * weigert: een ontbrekend, te groot, verkeerd of onveilig bestand weigert het opstarten, met veld en OIN maar zonder pad. Een `data:`-URI blijft zoals hij was.
 */
class TenantAssetLoaderTest {
    @TempDir
    lateinit var dir: Path

    private val oin = "00000099000000000001"
    private val tenants get() = dir.resolve("tenants")
    private val assets get() = dir.resolve("assets")
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0)

    private fun tenantBestand(
        logo: String?,
        favicon: String? = null,
    ) {
        Files.createDirectories(tenants)
        Files.writeString(
            tenants.resolve("$oin.yaml"),
            "oin: \"$oin\"\nnaam: Gemeente\ndomeinen: [h.example]\nomgevingstype: test\ninlogmiddelen: [gebruikersnaam]\nthema:\n  titel: T\n" +
                (logo?.let { "  logo: \"$it\"\n" } ?: "") + (favicon?.let { "  favicon: \"$it\"\n" } ?: "") +
                "authenticatie:\n  issuer: https://login.example/realms/$oin\n  sleutelBestand: /run/secrets/$oin/k.jwk\n",
        )
    }

    private fun asset(
        naam: String,
        inhoud: ByteArray,
    ) {
        Files.createDirectories(assets.resolve(oin))
        Files.write(assets.resolve(oin).resolve(naam), inhoud)
    }

    private fun laad(metAssetmap: Boolean = true) = TenantFileLoader(assetmap = assets.takeIf { metAssetmap }).load(tenants)

    @Test
    fun `een geldig logo en een geldige favicon in de assetmap worden geladen`() {
        asset("logo.png", png)
        asset("fav.png", png)
        tenantBestand("/api/public/tenant-assets/logo.png", "/api/public/tenant-assets/fav.png")

        val resultaat = laad()

        assertThat(resultaat.violations).isEmpty()
        assertThat(
            resultaat.tenants
                .single()
                .thema.logo,
        ).isEqualTo("/api/public/tenant-assets/logo.png")
    }

    @Test
    fun `een data-URI, een andere waarde en geen logo vragen niets van de assetmap`() {
        tenantBestand("data:image/png;base64,AAAA")
        assertThat(laad().violations).isEmpty()
        tenantBestand("logo-bosrand")
        assertThat(laad().violations).isEmpty()
        tenantBestand(null)
        assertThat(laad().violations).isEmpty()
    }

    @Test
    fun `een ontbrekend bestand weigert met veld en OIN maar zonder pad`() {
        tenantBestand("/api/public/tenant-assets/weg.png")

        val violation = laad().violations.single()

        assertThat(violation.code).isEqualTo(Code.ASSET_ONTBREEKT)
        assertThat(violation.pad).isEqualTo("thema.logo")
        assertThat(violation.bericht).contains(oin).doesNotContain("weg.png").doesNotContain(dir.toString())
    }

    @Test
    fun `een te groot, verkeerd of onveilig bestand weigert`() {
        asset("groot.png", png + ByteArray(TenantAsset.MAX_BYTES))
        asset("nep.png", "<html/>".toByteArray())
        asset("script.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>1</script></svg>".toByteArray())

        listOf("groot.png", "nep.png", "script.svg").forEach { naam ->
            tenantBestand(null, "/api/public/tenant-assets/$naam")

            val violation = laad().violations.single()

            assertThat(violation.code).describedAs(naam).isEqualTo(Code.ASSET_ONGELDIG)
            assertThat(violation.pad).isEqualTo("thema.favicon")
        }
    }

    @Test
    fun `een naam met padtraversal of een niet toegestaan type weigert ook zonder assetmap`() {
        listOf("../x.png", "x.gif", "a/b.png", "x").forEach { naam ->
            tenantBestand("/api/public/tenant-assets/$naam")

            assertThat(laad(metAssetmap = false).violations.single().code).describedAs(naam).isEqualTo(Code.ASSET_ONGELDIG)
        }
    }

    @Test
    fun `zonder assetmap bestaat het bestand niet hoeven te bestaan`() {
        tenantBestand("/api/public/tenant-assets/logo.png")

        assertThat(laad(metAssetmap = false).violations).isEmpty()
    }

    @Test
    fun `de start weigert zonder assetmap als een thema naar een asset verwijst, met de OIN`() {
        tenantBestand("/api/public/tenant-assets/logo.png")
        val tenants = laad(metAssetmap = false).tenants

        assertThatThrownBy { controleerAssetmapAanwezig(tenants, null) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining(oin)
            .hasMessageContaining("nl-portal.assetmap")
        controleerAssetmapAanwezig(tenants, assets)
    }

    @Test
    fun `zonder verwijzing naar een asset is een assetmap niet nodig`() {
        tenantBestand("data:image/png;base64,AAAA")

        controleerAssetmapAanwezig(laad(metAssetmap = false).tenants, null)
    }
}