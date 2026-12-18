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
package nl.nlportal.core.frontend

import nl.nlportal.core.tenancy.TenantAsset
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.testing.TenantAssetsConfiguratie
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient
import org.springframework.context.annotation.Import
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.reactive.server.WebTestClient
import java.nio.file.Files
import java.nio.file.Path

/**
 * Seam: `GET /api/public/tenant-assets/{naam}` met twee tenants op hun eigen host en een gemounte assetmap. Een tenant krijgt alleen het
 * bestand dat zijn thema noemt; een bestand van de andere tenant, een ongenoemd bestand in dezelfde map, padtraversal en een onveilige SVG zijn een 404 zonder uitleg.
 */
@SpringBootTest(properties = ["nl-portal.test.eigen-tenants=true"])
@AutoConfigureWebTestClient(timeout = "36000")
@Import(TenantAssetsConfiguratie::class)
class TenantAssetResourceTest(
    @Autowired private val client: WebTestClient,
) {
    private fun haal(
        host: String,
        naam: String,
    ) = client
        .get()
        .uri("/api/public/tenant-assets/$naam")
        .header("Host", host)
        .exchange()

    @Test
    fun `een tenant krijgt zijn logo met content-type, nosniff en een sandbox-CSP`() {
        haal(BOSRAND, "logo.svg")
            .expectStatus()
            .isOk
            .expectHeader()
            .contentType("image/svg+xml")
            .expectHeader()
            .valueEquals("X-Content-Type-Options", "nosniff")
            .expectHeader()
            .valueEquals("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; sandbox")
            .expectHeader()
            .exists("ETag")
            .expectBody(String::class.java)
            .isEqualTo(SVG)
    }

    @Test
    fun `de favicon van de tenant wordt ook geserveerd, en een ongewijzigd antwoord geeft 304`() {
        val etag =
            haal(BOSRAND, "fav.png")
                .expectStatus()
                .isOk
                .expectHeader()
                .contentType("image/png")
                .returnResult(ByteArray::class.java)
                .responseHeaders
                .eTag!!

        client
            .get()
            .uri("/api/public/tenant-assets/fav.png")
            .header("Host", BOSRAND)
            .header("If-None-Match", etag)
            .exchange()
            .expectStatus()
            .isNotModified
            .expectHeader()
            .valueEquals("X-Content-Type-Options", "nosniff")
            .expectHeader()
            .exists("Content-Security-Policy")
    }

    @Test
    fun `een bestand dat het thema niet noemt is een 404, ook als het in de map staat`() {
        haal(BOSRAND, "ander.png").expectStatus().isNotFound
        haal(BOSRAND, "script.svg").expectStatus().isNotFound
    }

    @Test
    fun `een tenant krijgt nooit het bestand van een andere tenant`() {
        haal(WIJDE_VELD, "logo.svg").expectStatus().isNotFound
        haal(WIJDE_VELD, "fav.png").expectStatus().isNotFound
        haal(BOSRAND, "script.svg").expectStatus().isNotFound
    }

    @Test
    fun `een door het thema genoemde SVG met script wordt niet geserveerd`() {
        haal(WIJDE_VELD, "script.svg").expectStatus().isNotFound
    }

    @Test
    fun `een door het thema genoemd bestand boven de maximale grootte wordt niet geserveerd`() {
        haal(WIJDE_VELD, "groot.png").expectStatus().isNotFound
    }

    @Test
    fun `een door het thema genoemd bestand waarvan de inhoud niet bij het type past wordt niet geserveerd`() {
        haal(DERDE, "nep.png").expectStatus().isNotFound
    }

    @Test
    fun `padtraversal en gecodeerde padscheiders zijn een 404`() {
        listOf("..%2f..%2f00000099000000000002%2flogo.svg", "%2e%2e%2flogo.svg", "..", "logo.svg%00.png", "..%5clogo.svg").forEach {
            haal(BOSRAND, it).expectStatus().value { status ->
                org.assertj.core.api.Assertions
                    .assertThat(status)
                    .describedAs(it)
                    .isIn(400, 404)
            }
        }
    }

    @Test
    fun `een onbekende host geeft geen asset`() {
        haal("onbekend.example", "logo.svg").expectStatus().is4xxClientError
    }

    companion object {
        private const val BOSRAND = TenantAssetsConfiguratie.BOSRAND_HOST
        private const val WIJDE_VELD = TenantAssetsConfiguratie.WIJDE_VELD_HOST
        private const val DERDE = TenantAssetsConfiguratie.DERDE_HOST
        private const val SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect width=\"1\" height=\"1\"/></svg>"
        private val map: Path = Files.createTempDirectory("tenant-assets")

        init {
            val bosrand = map.resolve(TestTenants.BOSRAND.value).also { Files.createDirectories(it) }
            Files.writeString(bosrand.resolve("logo.svg"), SVG)
            Files.write(bosrand.resolve("fav.png"), byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0))
            Files.write(bosrand.resolve("ander.png"), byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0))
            Files.writeString(bosrand.resolve("script.svg"), "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>1</script></svg>")
            val wijdeVeld = map.resolve(TestTenants.WIJDE_VELD.value).also { Files.createDirectories(it) }
            Files.writeString(wijdeVeld.resolve("logo.svg"), SVG)
            Files.writeString(wijdeVeld.resolve("script.svg"), "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>1</script></svg>")
            Files.write(wijdeVeld.resolve("groot.png"), byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(TenantAsset.MAX_BYTES))
            val derde = map.resolve(TenantAssetsConfiguratie.DERDE.value).also { Files.createDirectories(it) }
            Files.writeString(derde.resolve("nep.png"), "<html>geen png</html>")
        }

        @JvmStatic
        @DynamicPropertySource
        fun eigenschappen(registry: DynamicPropertyRegistry) {
            registry.add(TenantAsset.ASSETMAP) { map.toString() }
        }
    }
}