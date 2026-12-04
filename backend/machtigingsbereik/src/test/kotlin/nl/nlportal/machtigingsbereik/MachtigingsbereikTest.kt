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

import kotlinx.coroutines.test.runTest
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.testing.TestTenants
import nl.nlportal.core.testing.TestTenants.BOSRAND
import nl.nlportal.core.testing.TestTenants.WIJDE_VELD
import nl.nlportal.portal.authentication.test.JwtBuilder
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

/** Het bereik komt per tenant uit het tenantbestand en is fail-closed voor een bedrijf; een burger blijft ongemoeid. */
internal class MachtigingsbereikTest {
    private val bereikBosrand = UUID.fromString("5d0e0a4e-3f4e-4b5b-9d1e-3b7a3f1d8a11")
    private val alleMachtigingen = UUID.fromString("a2535f93-8e93-40a0-8263-80cf8e62df66")
    private val zaaktypeBosrand = UUID.fromString("7f202c60-5b60-4d7d-9f30-5d9c5b3fac33")
    private val zaaktypeWijdeVeld = UUID.fromString("80313d71-6c71-4e8e-a041-6ead6c40bd44")
    private val producttypeBosrand = UUID.fromString("91424e82-7d82-4f9f-b152-7fbe7d51ce55")

    private val directory =
        TestTenants.directory(
            TestTenants.tenant(
                BOSRAND,
                modules =
                    mapOf(
                        MachtigingsbereikTenantConfiguratie.NAAM to
                            MachtigingsbereikConfiguratie(
                                alleMachtigingenUuid = alleMachtigingen.toString(),
                                bereiken =
                                    listOf(
                                        BereikConfiguratie(
                                            uuid = bereikBosrand.toString(),
                                            naam = "bosrand",
                                            zaaktypen = listOf(zaaktypeBosrand.toString()),
                                            taaktypen = listOf("toegestaan"),
                                            producttypen = listOf(producttypeBosrand.toString()),
                                        ),
                                    ),
                            ),
                    ),
            ),
            TestTenants.tenant(
                WIJDE_VELD,
                modules =
                    mapOf(
                        MachtigingsbereikTenantConfiguratie.NAAM to
                            MachtigingsbereikConfiguratie(
                                bereiken = listOf(BereikConfiguratie(bereikBosrand.toString(), "wijde veld", zaaktypen = listOf(zaaktypeWijdeVeld.toString()))),
                            ),
                    ),
            ),
            TestTenants.tenant(
                oin =
                    nl.nlportal.core.tenancy
                        .Oin("00000099000000000003"),
            ),
        )
    private val machtigingsbereik = TenantMachtigingsbereik(directory)

    private fun bedrijf(vararg bereiken: UUID) =
        JwtBuilder()
            .vertegenwoordigdeKvk("12345678")
            .apply { bereiken.forEach { machtigingsbereikUuid(it.toString()) } }
            .buildAuthentication()

    private val burger = JwtBuilder().vertegenwoordigdeBsn("123456782").machtigingsbereikUuid(bereikBosrand.toString()).buildAuthentication()

    @Test
    fun `een bedrijf zonder bereik in het token mag niets zien`() =
        runTest {
            val bereik = TestTenants.alsTenant(BOSRAND) { machtigingsbereik.voor(bedrijf()) }

            assertThat(bereik).isEqualTo(Bereik.GEEN)
            assertThat(bereik.staatToeZaaktype(zaaktypeBosrand)).isFalse()
            assertThat(bereik.staatToeTaaktype("toegestaan")).isFalse()
            assertThat(bereik.staatToeProducttype(producttypeBosrand)).isFalse()
            assertThat(bereik.filterZaaktypen(listOf(zaaktypeBosrand))).isEmpty()
        }

    @Test
    fun `een bedrijf met een onbekend bereik in het token mag niets zien`() =
        runTest {
            assertThat(TestTenants.alsTenant(BOSRAND) { machtigingsbereik.voor(bedrijf(UUID.randomUUID())) }).isEqualTo(Bereik.GEEN)
        }

    @Test
    fun `een bedrijf bij een tenant zonder machtigingsbereik mag niets zien`() =
        runTest {
            val zonder =
                nl.nlportal.core.tenancy
                    .Oin("00000099000000000003")

            assertThat(TestTenants.alsTenant(zonder) { machtigingsbereik.voor(bedrijf(bereikBosrand)) }).isEqualTo(Bereik.GEEN)
        }

    @Test
    fun `een bedrijf mag alleen de typen van zijn bereik zien`() =
        runTest {
            val bereik = TestTenants.alsTenant(BOSRAND) { machtigingsbereik.voor(bedrijf(bereikBosrand)) }

            assertThat(bereik.staatToeZaaktype(zaaktypeBosrand)).isTrue()
            assertThat(bereik.staatToeZaaktype(zaaktypeWijdeVeld)).isFalse()
            assertThat(bereik.staatToeTaaktype("toegestaan")).isTrue()
            assertThat(bereik.staatToeTaaktype("verboden")).isFalse()
            assertThat(bereik.staatToeProducttype(producttypeBosrand)).isTrue()
            assertThat(bereik.staatToeProducttype(UUID.randomUUID())).isFalse()
            assertThat(bereik.filterZaaktypen(listOf(zaaktypeWijdeVeld, zaaktypeBosrand))).containsExactly(zaaktypeBosrand)
        }

    @Test
    fun `een bedrijf met het bereik dat alles toestaat is onbeperkt`() =
        runTest {
            val bereik = TestTenants.alsTenant(BOSRAND) { machtigingsbereik.voor(bedrijf(alleMachtigingen)) }

            assertThat(bereik).isEqualTo(Bereik.Onbeperkt)
            assertThat(bereik.staatToeZaaktype(zaaktypeWijdeVeld)).isTrue()
        }

    @Test
    fun `twee tenants met een verschillend bereik zien elk alleen het eigen bereik`() =
        runTest {
            // Hetzelfde bereik-UUID in het token; elke tenant kent er zijn eigen typen bij.
            val bosrand = TestTenants.alsTenant(BOSRAND) { machtigingsbereik.voor(bedrijf(bereikBosrand)) }
            val wijdeVeld = TestTenants.alsTenant(WIJDE_VELD) { machtigingsbereik.voor(bedrijf(bereikBosrand)) }

            assertThat(bosrand.zaaktypen).containsExactly(zaaktypeBosrand)
            assertThat(wijdeVeld.zaaktypen).containsExactly(zaaktypeWijdeVeld)
            assertThat(wijdeVeld.staatToeZaaktype(zaaktypeBosrand)).isFalse()
        }

    @Test
    fun `een burger die voor zichzelf handelt is nooit beperkt`() =
        runTest {
            val bereik = TestTenants.alsTenant(BOSRAND) { machtigingsbereik.voor(burger) }

            assertThat(bereik).isEqualTo(Bereik.Onbeperkt)
            assertThat(bereik.staatToeZaaktype(zaaktypeWijdeVeld)).isTrue()
            assertThat(bereik.staatToeTaaktype("elders")).isTrue()
            assertThat(bereik.staatToeProducttype(UUID.randomUUID())).isTrue()
        }

    @Test
    fun `zonder tenant in de context volgt een fout in plaats van een standaardbereik`() =
        runTest {
            assertThrows<TenantContextMissingException> { machtigingsbereik.voor(bedrijf(bereikBosrand)) }
        }

    @Test
    fun `de oude servicelaag volgt het bereik van de tenant`() =
        runTest {
            val service = MachtigingsbereikService(machtigingsbereik)

            TestTenants.alsTenant(BOSRAND) {
                assertThat(service.zaakTypes(bedrijf(bereikBosrand))).containsExactly(zaaktypeBosrand)
                assertThat(service.isAllowedZaakType(bedrijf(bereikBosrand), zaaktypeWijdeVeld)).isFalse()
                assertThat(service.isAllowedZaakTypes(bedrijf(bereikBosrand), listOf(zaaktypeWijdeVeld, zaaktypeBosrand))).isTrue()
                assertThat(service.isAllowedZaakTypes(bedrijf(), listOf(zaaktypeBosrand))).isFalse()
                assertThat(service.isAllowedTaakType(bedrijf(bereikBosrand), "toegestaan")).isTrue()
                assertThat(service.isAllowedProductType(bedrijf(), producttypeBosrand)).isFalse()
                assertThat(service.isAllowedProductTypes(bedrijf(bereikBosrand), listOf(producttypeBosrand))).isTrue()
                assertThat(service.filterAllowedProductTypes(bedrijf(bereikBosrand), null)).containsExactly(producttypeBosrand)
                assertThat(service.filterAllowedProductTypes(burger, listOf(producttypeBosrand))).containsExactly(producttypeBosrand)
                assertThat(service.zaakTypes(burger)).isNull()
            }
        }
}