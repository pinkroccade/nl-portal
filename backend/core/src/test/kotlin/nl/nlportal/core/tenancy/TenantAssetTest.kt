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

import nl.nlportal.core.tenancy.TenantAssetFout.Soort
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Files
import java.nio.file.Path

/**
 * Seam: een logobestand uit de assetmap (`nl-portal.assetmap`, per tenant een map met de OIN als naam) zoals de loader en het
 * endpoint het lezen: alleen PNG, JPEG, WebP en SVG, begrensd in grootte, met een inhoud die bij de extensie past, nooit buiten
 * de map van de eigen tenant en een SVG zonder script of externe verwijzing.
 */
class TenantAssetTest {
    @TempDir
    lateinit var dir: Path

    private val oin = "00000099000000000001"
    private val andere = "00000099000000000002"
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0)
    private val webp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1)
    private val svg = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><defs><linearGradient id="g"/></defs><rect width="10" height="10" fill="url(#g)"/></svg>"""

    private fun zet(
        naam: String,
        inhoud: ByteArray,
        van: String = oin,
    ): Path =
        dir
            .resolve(van)
            .resolve(naam)
            .also { Files.createDirectories(it.parent) }
            .also { Files.write(it, inhoud) }

    private fun lees(naam: String) = TenantAsset.lees(naam, oin, dir)

    private fun soort(naam: String) = assertThatThrownBy { lees(naam) }.isInstanceOf(TenantAssetFout::class.java).extracting { (it as TenantAssetFout).soort }

    @Test
    fun `PNG, JPEG, WebP en SVG worden gelezen met hun content-type`() {
        zet("l.png", png)
        zet("l.jpg", jpeg)
        zet("l.jpeg", jpeg)
        zet("l.webp", webp)
        zet("l.svg", svg.toByteArray())

        assertThat(lees("l.png").contentType).isEqualTo("image/png")
        assertThat(lees("l.jpg").contentType).isEqualTo("image/jpeg")
        assertThat(lees("l.jpeg").contentType).isEqualTo("image/jpeg")
        assertThat(lees("l.webp").contentType).isEqualTo("image/webp")
        assertThat(lees("l.svg").contentType).isEqualTo("image/svg+xml")
        assertThat(lees("l.png").bytes).isEqualTo(png)
    }

    @Test
    fun `een bestand op de maximale grootte mag, één byte meer niet`() {
        zet("max.png", png + ByteArray(TenantAsset.MAX_BYTES - png.size))
        zet("groot.png", png + ByteArray(TenantAsset.MAX_BYTES - png.size + 1))

        assertThat(lees("max.png").bytes).hasSize(TenantAsset.MAX_BYTES)
        soort("groot.png").isEqualTo(Soort.TE_GROOT)
    }

    @Test
    fun `een bestand zonder bestaand pad of een map is ontbrekend`() {
        Files.createDirectories(dir.resolve(oin).resolve("map.png"))

        soort("niet-aanwezig.png").isEqualTo(Soort.ONTBREEKT)
        soort("map.png").isEqualTo(Soort.ONTBREEKT)
    }

    @ParameterizedTest
    @ValueSource(strings = ["l.gif", "l.html", "l.exe", "l", "l.png.html", ".png", "l.PNG.txt", "logo.svgz"])
    fun `een niet toegestaan type wordt geweigerd`(naam: String) {
        zet(naam, png)

        soort(naam).isEqualTo(Soort.ONGELDIG)
    }

    @ParameterizedTest
    @ValueSource(strings = ["../l.png", "..", "a/b.png", "a\\b.png", "..\\l.png", "%2e%2e%2fl.png", "l.png\u0000.html", "l .png", "/etc/passwd", "~/l.png", "l.png/"])
    fun `een naam met padtraversal of vreemde tekens wordt geweigerd`(naam: String) {
        zet("l.png", png)
        zet("l.png", png, van = andere)

        soort(naam).isEqualTo(Soort.ONGELDIG)
    }

    @Test
    fun `de inhoud moet bij de extensie passen`() {
        zet("nep.png", "<html>hoi</html>".toByteArray())
        zet("jpeg-als.png", jpeg)
        zet("png-als.jpg", png)
        zet("png-als.svg", png)
        zet("leeg.png", ByteArray(0))
        zet("webp-als.webp", "RIFF\u0000\u0000\u0000\u0000WAVEfmt ".toByteArray(Charsets.ISO_8859_1))

        listOf("nep.png", "jpeg-als.png", "png-als.jpg", "png-als.svg", "leeg.png", "webp-als.webp").forEach { soort(it).describedAs(it).isEqualTo(Soort.ONGELDIG) }
    }

    @Test
    fun `een symlink naar een bestand buiten de map van de eigen tenant wordt geweigerd`() {
        val buiten = zet("geheim.png", png, van = andere)
        val link = dir.resolve(oin).resolve("link.png")
        Files.createDirectories(link.parent)
        try {
            Files.createSymbolicLink(link, buiten)
        } catch (e: Exception) {
            assumeTrue(false, "symlinks niet beschikbaar: ${e.message}")
        }

        soort("link.png").isEqualTo(Soort.ONGELDIG)
    }

    @Test
    fun `een symlink binnen de eigen map wordt toegestaan, zoals de ConfigMap-mount die gebruikt`() {
        val echt = zet("..data/l.png", png)
        val link = dir.resolve(oin).resolve("l.png")
        try {
            Files.createSymbolicLink(link, echt)
        } catch (e: Exception) {
            assumeTrue(false, "symlinks niet beschikbaar: ${e.message}")
        }

        assertThat(lees("l.png").bytes).isEqualTo(png)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><SCRIPT>alert(1)</SCRIPT></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\" onload=\"alert(1)\"/>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect OnClick=\"x()\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><foreignObject><div/></foreignObject></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><a href=\"javascript:alert(1)\"><rect/></a></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\"><image xlink:href=\"https://evil.example/x.png\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><image href=\"//evil.example/x.png\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><image href=\"data:image/png;base64,AAAA\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><use href=\"andere.svg#a\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect style=\"fill:url(https://evil.example/f)\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect fill=\"url( 'https://evil.example/f' )\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect style=\"fill:URL(https://evil.example/f)\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect style=\"fill:Url(//evil.example/f)\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>@import url(https://evil.example/s.css);</style></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>@import 'https://evil.example/s.css';</style></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>rect{fill:\\75rl(https://evil.example/f)}</style></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><iframe src=\"https://evil.example\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><embed src=\"x\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><object data=\"x\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><set attributeName=\"href\" to=\"javascript:alert(1)\"/></svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><animate attributeName=\"xlink:href\" values=\"javascript:alert(1)\"/></svg>",
            "<!DOCTYPE svg [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><svg xmlns=\"http://www.w3.org/2000/svg\">&x;</svg>",
            "<!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" \"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\"><svg xmlns=\"http://www.w3.org/2000/svg\"/>",
            "<?xml-stylesheet href=\"https://evil.example/s.css\"?><svg xmlns=\"http://www.w3.org/2000/svg\"/>",
            "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body>hoi</body></html>",
            "<svg><rect/>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><svg:script xmlns:svg=\"http://www.w3.org/2000/svg\">1</svg:script></svg>",
            "<x:svg xmlns:x=\"http://www.w3.org/2000/svg\"><x:script>1</x:script></x:svg>",
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><x xmlns=\"http://www.w3.org/1999/xhtml\"><script>1</script></x></svg>",
            "plain tekst",
        ],
    )
    fun `een SVG met script, externe verwijzing of ongeldige opbouw wordt geweigerd`(inhoud: String) {
        zet("s.svg", inhoud.toByteArray())

        soort("s.svg").isEqualTo(Soort.ONGELDIG)
    }

    @Test
    fun `een SVG met alleen verwijzingen naar zichzelf, een stijlblok en een XML-declaratie wordt gelezen`() {
        val inhoud =
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">" +
                "<style>.a{fill:url(#g)} .b{fill:red}</style><defs><linearGradient id=\"g\"/><path id=\"p\" d=\"M0 0\"/></defs>" +
                "<use xlink:href=\"#p\"/><use href=\"#p\"/><text class=\"a\">Gemeente \u00e9</text></svg>"
        zet("ok.svg", inhoud.toByteArray())

        assertThat(lees("ok.svg").contentType).isEqualTo("image/svg+xml")
    }

    @Test
    fun `de fout noemt nooit het pad`() {
        zet("nep.png", "x".toByteArray())

        assertThatThrownBy { lees("nep.png") }.hasMessageNotContaining(dir.toString()).hasMessageNotContaining("nep.png")
    }

    @Test
    fun `naamUit herkent alleen een verwijzing onder het vaste pad`() {
        assertThat(TenantAsset.naamUit("/api/public/tenant-assets/logo.svg")).isEqualTo("logo.svg")
        assertThat(TenantAsset.naamUit("data:image/png;base64,AAAA")).isNull()
        assertThat(TenantAsset.naamUit("logo-bosrand")).isNull()
        assertThat(TenantAsset.naamUit("https://x.example/logo.png")).isNull()
        assertThat(TenantAsset.naamUit(null)).isNull()
    }
}