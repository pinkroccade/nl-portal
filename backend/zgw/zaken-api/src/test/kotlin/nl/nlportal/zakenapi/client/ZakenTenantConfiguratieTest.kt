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
package nl.nlportal.zakenapi.client

import nl.nlportal.core.tenancy.TenantFileLoader
import nl.nlportal.core.tenancy.TenantFileResult
import nl.nlportal.core.tenancy.TenantKoppelingAuth
import nl.nlportal.core.tenancy.TenantKoppelingAuthType
import nl.nlportal.core.tenancy.TenantModules
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.zakenapi.ZakenTestConfiguratie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.ServiceLoader
import nl.nlportal.core.tenancy.TenantModuleConfiguratie as Bijdrage

/** De bijdrage van de zaakbronnen aan het tenantbestand (`modules.zaken`) en de opstartregels voor hun koppelingen. */
class ZakenTenantConfiguratieTest {
    @TempDir
    lateinit var dir: Path

    private val bosrand = "00000099000000000001"
    private val modules = TenantModules.van(listOf(ZakenTenantConfiguratie()))
    private val authenticatie = "authenticatie:\n  issuer: https://login.example/realms/$bosrand\n  sleutelBestand: /run/secrets/$bosrand/k.jwk\n"

    private fun koppeling(naam: String) = "  $naam:\n    url: http://localhost:8001\n    auth:\n      type: zgw-jwt\n      clientId: nl-portal\n      secret: $bosrand.$naam-secret\n"

    private val koppelingen = "koppelingen:\n" + koppeling("zakenapi") + koppeling("catalogiapi") + koppeling("documenten-api")
    private val bronKoppelingen = "        koppelingen:\n          zaken: zakenapi\n          catalogi: catalogiapi\n          documenten: documenten-api\n"

    private fun bron(sleutel: String = "zaken") = "      $sleutel:\n        label:\n          nl: Zaken\n        zgwVersie: \"1.5\"\n$bronKoppelingen"

    private val minimaleBron = bron()

    private fun laad(extra: String): TenantFileResult {
        Files.writeString(
            dir.resolve("$bosrand.yaml"),
            "oin: \"$bosrand\"\nnaam: Gemeente\ndomeinen: [bosrand.example]\nthema:\n  titel: De Bosrand\n$authenticatie" +
                "omgevingstype: test\ninlogmiddelen: [gebruikersnaam]\n$extra\n",
        )
        return TenantFileLoader(modules = modules).load(dir)
    }

    private fun metBronnen(bronnen: String) = laad(koppelingen + "modules:\n  zaken:\n    bronnen:\n" + bronnen)

    @Test
    fun `de module is geregistreerd voor ServiceLoader, zodat schema en validator-CLI hem kennen`() {
        assertThat(ServiceLoader.load(Bijdrage::class.java).map { it.naam }).contains("zaken").doesNotContain("zakenapi")
    }

    @Test
    fun `een bron wordt getypeerd gelezen met standaardwaarden voor wat ontbreekt`() {
        val resultaat = metBronnen(minimaleBron)

        assertThat(resultaat.violations).isEmpty()
        val configuratie = resultaat.tenants.single().requireModule<ZakenConfiguratie>()
        val bron = configuratie.bronnen.getValue("zaken")
        assertThat(configuratie.hoofdbronSleutel()).isEqualTo("zaken")
        assertThat(bron.koppelingen).isEqualTo(ZaakBronKoppelingen("zakenapi", "catalogiapi", "documenten-api"))
        assertThat(bron.uitgeslotenZaaktypen).isEmpty()
        assertThat(bron.nnpKvkQueryIdentificatoren).isFalse()
        assertThat(bron.deadline).isNull()
        assertThat(bron.bronorganisatie).isNull()
    }

    @Test
    fun `een volledige bron met deadline, cache-TTL, uitsluitingen en bronorganisatie wordt gelezen`() {
        val resultaat =
            metBronnen(
                minimaleBron + "        deadline: PT5S\n        cacheTtl: PT10M\n        uitgeslotenZaaktypen: [c2d3e114-bbe4-478d-80de-e8a8c8f8a948]\n" +
                    "        nnpKvkQueryIdentificatoren: true\n        bronorganisatie: \"123456782\"\n",
            )

        assertThat(resultaat.violations).isEmpty()
        val bron =
            resultaat.tenants
                .single()
                .requireModule<ZakenConfiguratie>()
                .bronnen
                .getValue("zaken")
        assertThat(bron.deadline).isEqualTo(Duration.ofSeconds(5))
        assertThat(bron.cacheTtl).isEqualTo(Duration.ofMinutes(10))
        assertThat(bron.uitgeslotenZaaktypeIds()).hasSize(1)
        assertThat(bron.nnpKvkQueryIdentificatoren).isTrue()
        assertThat(bron.bronorganisatie).isEqualTo("123456782")
    }

    @Test
    fun `het label volgt de taal met nl als terugval`() {
        val bron = ZakenTestConfiguratie.bron().second.copy(label = mapOf("nl" to "vergunningsysteem", "en" to "permit system"))

        assertThat(bron.labelVoor(java.util.Locale.forLanguageTag("en"))).isEqualTo("permit system")
        assertThat(bron.labelVoor(java.util.Locale.forLanguageTag("nl"))).isEqualTo("vergunningsysteem")
        assertThat(bron.labelVoor(java.util.Locale.forLanguageTag("de"))).isEqualTo("vergunningsysteem")
    }

    @Test
    fun `een bron die naar een niet-bestaande koppeling verwijst weigert het laden, met pad en zonder de naam (ZB-O3)`() {
        val resultaat = metBronnen(minimaleBron.replace("catalogi: catalogiapi", "catalogi: geheime-koppeling"))

        assertThat(resultaat.violations.map { it.pad }).containsExactly("modules.zaken.bronnen.zaken.koppelingen.catalogi")
        assertThat(resultaat.violations.joinToString { it.bericht }).doesNotContain("geheime-koppeling")
    }

    @Test
    fun `zonder bronnen, zonder hoofdbron bij twee bronnen, met een ongeldige sleutel, zonder nl-label en met een onbekende hoofdbron wordt het laden geweigerd`() {
        val zonder = laad(koppelingen + "modules:\n  zaken:\n    bronnen: []\n")
        val zonderHoofdbron = metBronnen(minimaleBron + bron("vergunningen"))
        val ongeldig = metBronnen(bron("RX-Mission"))
        val zonderNl = metBronnen(minimaleBron.replace("nl: Zaken", "en: Cases"))
        val hoofdbron = laad(koppelingen + "modules:\n  zaken:\n    hoofdbron: onbekend\n    bronnen:\n" + minimaleBron)

        assertThat(zonder.violations.map { it.pad }).containsExactly("modules.zaken.bronnen")
        assertThat(zonderHoofdbron.violations.map { it.pad }).containsExactly("modules.zaken.hoofdbron")
        assertThat(ongeldig.violations.map { it.pad }).containsExactly("modules.zaken.bronnen")
        assertThat(zonderNl.violations.map { it.pad }).containsExactly("modules.zaken.bronnen.zaken.label")
        assertThat(hoofdbron.violations.map { it.pad }).containsExactly("modules.zaken.hoofdbron")
    }

    @Test
    fun `een bronsleutel zaak botst met de route van de hoofdbron en weigert het laden, met een melding in domeintaal`() {
        val resultaat = metBronnen(bron("zaak"))

        assertThat(resultaat.violations.map { it.pad }).containsExactly("modules.zaken.bronnen")
        assertThat(resultaat.violations.single().bericht).contains("gereserveerd").contains("zaak")
    }

    @Test
    fun `een sleutel die met zaak begint of eindigt is geen gereserveerde sleutel`() {
        val resultaat = metBronnen(bron("zaak-vergunning") + bron("zaken") + bron("zaak2"))

        // Alleen de ontbrekende hoofdbron (meer dan een bron) valt op, geen sleutel.
        assertThat(resultaat.violations.map { it.pad }).containsExactly("modules.zaken.hoofdbron")
    }

    @Test
    fun `de limieten van de lijst worden gelezen en hebben standaardwaarden`() {
        val standaard = metBronnen(minimaleBron)
        val ingesteld = laad(koppelingen + "modules:\n  zaken:\n    maxPaginagrootte: 100\n    maxAantal: 1000\n    bronnen:\n" + minimaleBron)

        assertThat(standaard.violations).isEmpty()
        assertThat(ingesteld.violations).isEmpty()
        val config = ingesteld.tenants.single().requireModule<ZakenConfiguratie>()
        assertThat(config.maxPaginagrootte).isEqualTo(100)
        assertThat(config.maxAantal).isEqualTo(1000)
    }

    @Test
    fun `een limiet buiten het bereik wordt geweigerd`() {
        val resultaat = laad(koppelingen + "modules:\n  zaken:\n    maxPaginagrootte: 201\n    maxAantal: 0\n    bronnen:\n" + minimaleBron)

        assertThat(resultaat.violations.map { it.pad }).containsExactlyInAnyOrder("modules.zaken.maxPaginagrootte", "modules.zaken.maxAantal")
    }

    @Test
    fun `een ongeldige ZGW-versie, deadline, cache-TTL, bronorganisatie of uitsluiting wordt geweigerd zonder de waarde te noemen (ZB-C3)`() {
        val resultaat =
            metBronnen(
                minimaleBron.replace("\"1.5\"", "geheim-versie") + "        deadline: PT31S\n        cacheTtl: PT2H\n        bronorganisatie: geheim-rsin\n" +
                    "        uitgeslotenZaaktypen: [geheime-waarde]\n",
            )

        assertThat(resultaat.violations.map { it.pad }).containsExactlyInAnyOrder(
            "modules.zaken.bronnen.zaken.zgwVersie",
            "modules.zaken.bronnen.zaken.deadline",
            "modules.zaken.bronnen.zaken.cacheTtl",
            "modules.zaken.bronnen.zaken.bronorganisatie",
            "modules.zaken.bronnen.zaken.uitgeslotenZaaktypen[0]",
        )
        assertThat(resultaat.violations.joinToString { it.bericht }).doesNotContain("geheim")
    }

    @Test
    fun `een goed gevormde maar niet-ondersteunde ZGW-versie weigert het laden en noemt de ondersteunde versies`() {
        val resultaat = metBronnen(minimaleBron.replace("\"1.5\"", "\"9.9\""))

        assertThat(resultaat.violations.map { it.pad }).containsExactly("modules.zaken.bronnen.zaken.zgwVersie")
        assertThat(resultaat.violations.single().bericht).contains("1.5")
    }

    @Test
    fun `een onbekende eigenschap, ook een credential, in de bron weigert het laden (ZB-O3)`() {
        val resultaat = metBronnen(minimaleBron + "        url: https://oud.example.nl\n        secret: geheim\n")

        assertThat(resultaat.violations).isNotEmpty
    }

    @Test
    fun `het oude modules zakenapi bestaat niet meer`() {
        val resultaat = laad(koppelingen + "modules:\n  zakenapi: {}\n")

        assertThat(resultaat.violations).isNotEmpty
    }

    @Test
    fun `de uitgesloten zaaktypen komen als UUID uit de configuratie`() {
        val id = "c2d3e114-bbe4-478d-80de-e8a8c8f8a948"

        assertThat(ZakenTestConfiguratie.bron(uitgeslotenZaaktypen = listOf(id)).second.uitgeslotenZaaktypeIds()).containsExactly(java.util.UUID.fromString(id))
    }

    @Test
    fun `een ZGW-geheim korter dan 32 tekens weigert het opstarten, zonder het geheim te noemen`() {
        val auth = TenantKoppelingAuth(TenantKoppelingAuthType.ZGW_JWT, clientId = "nl-portal", secret = TestTenants.geheim("zaken-secret"))
        val tenant = TestTenants.tenant(koppelingen = mapOf("zakenapi" to TestTenants.koppeling("http://localhost:1", auth)))

        val fout = assertThrows<IllegalStateException> { TestTenants.register(tenant, geheimen = TestTenants.geheimen(TestTenants.geheim("zaken-secret") to "test-secret")) }

        assertThat(fout.message).startsWith("Tenant ${TestTenants.BOSRAND.value}: koppeling 'zakenapi': auth.secret:").doesNotContain("test-secret")
    }
}