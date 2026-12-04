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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

internal class BereikTest {
    private val toegestaan = UUID.fromString("7f202c60-5b60-4d7d-9f30-5d9c5b3fac33")
    private val anders = UUID.fromString("80313d71-6c71-4e8e-a041-6ead6c40bd44")

    @Test
    fun `een beperkt bereik staat een van de gevraagde zaaktypen toe zodra een ervan in het bereik valt`() {
        val bereik = Bereik.Beperkt(zaaktypen = setOf(toegestaan))

        assertThat(bereik.staatEenVanDeZaaktypenToe(listOf(anders, toegestaan))).isTrue()
        assertThat(bereik.staatEenVanDeZaaktypenToe(listOf(anders))).isFalse()
        assertThat(bereik.staatEenVanDeZaaktypenToe(emptyList())).isFalse()
    }

    @Test
    fun `een beperkt bereik staat een van de gevraagde producttypen toe zodra een ervan in het bereik valt`() {
        val bereik = Bereik.Beperkt(producttypen = setOf(toegestaan))

        assertThat(bereik.staatEenVanDeProducttypenToe(listOf(anders, toegestaan))).isTrue()
        assertThat(bereik.staatEenVanDeProducttypenToe(listOf(anders))).isFalse()
    }

    @Test
    fun `het lege bereik staat niets toe`() {
        assertThat(Bereik.GEEN.staatEenVanDeZaaktypenToe(listOf(toegestaan))).isFalse()
        assertThat(Bereik.GEEN.staatEenVanDeProducttypenToe(listOf(toegestaan))).isFalse()
    }

    @Test
    fun `een onbeperkt bereik staat altijd toe, ook zonder gevraagde typen`() {
        assertThat(Bereik.Onbeperkt.staatEenVanDeZaaktypenToe(emptyList())).isTrue()
        assertThat(Bereik.Onbeperkt.staatEenVanDeProducttypenToe(listOf(anders))).isTrue()
    }
}