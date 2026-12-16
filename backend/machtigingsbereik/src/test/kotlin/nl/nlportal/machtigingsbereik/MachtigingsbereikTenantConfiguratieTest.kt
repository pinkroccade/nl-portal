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
package nl.nlportal.machtigingsbereik

import nl.nlportal.core.tenancy.TenantModuleConfiguratie
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.ServiceLoader

/** Een ongeldige configuratie weigert het opstarten: de validatie van het tenantbestand zegt waar, nooit welke waarde. */
class MachtigingsbereikTenantConfiguratieTest {
    private val spi = MachtigingsbereikTenantConfiguratie()
    private val uuid = "5d0e0a4e-3f4e-4b5b-9d1e-3b7a3f1d8a11"
    private val ander = "6e1f1b5f-4a5f-4c6c-8e2f-4c8b4a2e9b22"

    private fun bereik(
        uuid: String = this.uuid,
        naam: String = "bereik",
        zaaktypen: List<String> = emptyList(),
        taaktypen: List<String> = emptyList(),
        producttypen: List<String> = emptyList(),
        zaaktypenPerBron: Map<String, List<String>> = emptyMap(),
    ) = BereikConfiguratie(uuid, naam, zaaktypen, taaktypen, producttypen, zaaktypenPerBron)

    @Test
    fun `de SPI is geregistreerd onder de naam machtigingsbereik`() {
        val namen = ServiceLoader.load(TenantModuleConfiguratie::class.java).map { it.naam }

        assertThat(namen).contains("machtigingsbereik")
    }

    @Test
    fun `geen bereiken en een volledig bereik zijn geldig`() {
        assertThat(spi.valideer(MachtigingsbereikConfiguratie())).isEmpty()
        val volledig =
            MachtigingsbereikConfiguratie(
                alleMachtigingenUuid = ander,
                bereiken = listOf(bereik(zaaktypen = listOf(ander), taaktypen = listOf("wmo"), producttypen = listOf(ander))),
            )

        assertThat(spi.valideer(volledig)).isEmpty()
    }

    @Test
    fun `een ongeldig UUID wordt geweigerd zonder de waarde te noemen`() {
        val configuratie =
            MachtigingsbereikConfiguratie(
                alleMachtigingenUuid = "geheim-1",
                bereiken = listOf(bereik(uuid = "geheim-2", zaaktypen = listOf("geheim-3"), producttypen = listOf("1-1-1-1-1"))),
            )

        val overtredingen = spi.valideer(configuratie)

        assertThat(overtredingen.map { it.pad })
            .containsExactlyInAnyOrder("alleMachtigingenUuid", "bereiken[0].uuid", "bereiken[0].zaaktypen[0]", "bereiken[0].producttypen[0]")
        assertThat(overtredingen.map { it.bericht }).noneMatch { it.contains("geheim") || it.contains("1-1-1") }
    }

    @Test
    fun `een dubbel bereik, een leeg taaktype en een lege naam worden geweigerd`() {
        val configuratie =
            MachtigingsbereikConfiguratie(
                bereiken = listOf(bereik(), bereik(naam = " ", taaktypen = listOf(""))),
            )

        assertThat(spi.valideer(configuratie).map { it.pad })
            .containsExactlyInAnyOrder("bereiken[1].uuid", "bereiken[1].naam", "bereiken[1].taaktypen[0]")
    }

    @Test
    fun `zaaktypenPerBron met een ongeldig UUID of een lege sleutel wordt geweigerd zonder de waarde te noemen (ZB-M2)`() {
        val configuratie =
            MachtigingsbereikConfiguratie(
                bereiken = listOf(bereik(zaaktypenPerBron = mapOf("vergunningen" to listOf(ander, "geheim-1"), " " to listOf(ander)))),
            )

        val overtredingen = spi.valideer(configuratie)

        assertThat(overtredingen.map { it.pad }).containsExactlyInAnyOrder("bereiken[0].zaaktypenPerBron.vergunningen[1]", "bereiken[0].zaaktypenPerBron")
        assertThat(overtredingen.map { it.bericht }).noneMatch { it.contains("geheim") }
    }

    @Test
    fun `zaaktypenPerBron met geldige UUIDs is geldig`() {
        val configuratie = MachtigingsbereikConfiguratie(bereiken = listOf(bereik(zaaktypenPerBron = mapOf("vergunningen" to listOf(ander)))))

        assertThat(spi.valideer(configuratie)).isEmpty()
    }

    @Test
    fun `het bereik dat alles toestaat mag niet ook een bereik zijn`() {
        val configuratie = MachtigingsbereikConfiguratie(alleMachtigingenUuid = uuid, bereiken = listOf(bereik()))

        assertThat(spi.valideer(configuratie).map { it.pad }).containsExactly("alleMachtigingenUuid")
    }
}