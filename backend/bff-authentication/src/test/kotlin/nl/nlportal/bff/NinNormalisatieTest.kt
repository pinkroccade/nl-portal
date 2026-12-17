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
package nl.nlportal.bff

import nl.nlportal.bff.NinNormalisatie.Uitkomst
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class NinNormalisatieTest {
    @ParameterizedTest
    @CsvSource("999993653", "s00000000:999993653", "123456782", "s00000000:123456782")
    fun `een nin zonder of met de sectorcode van het type geeft het kale BSN`(nin: String) {
        assertThat(NinNormalisatie.normaliseer(nin, "BSN")).isEqualTo(Uitkomst.Bsn(nin.substringAfter(':')))
    }

    @ParameterizedTest
    @CsvSource("s00000001:999993653", "S00000000:999993653", "s00000000:", "':999993653'", "s00000000:s00000000:999993653", "s00000000:123456789", "123456789", "000000000", "99999365", "9999936534", "99999365a", "s00000000: 999993653", "''")
    fun `een andere of ontbrekende sectorcode, een foute elfproef of een onjuiste lengte is ongeldig`(nin: String) {
        assertThat(NinNormalisatie.normaliseer(nin, "BSN")).isEqualTo(Uitkomst.Ongeldig)
    }

    @Test
    fun `een ontbrekend of geen tekst zijnd nin is ongeldig`() {
        assertThat(NinNormalisatie.normaliseer(null, "BSN")).isEqualTo(Uitkomst.Ongeldig)
        assertThat(NinNormalisatie.normaliseer(999993653, "BSN")).isEqualTo(Uitkomst.Ongeldig)
    }

    @Test
    fun `een ontbrekend, onbekend of niet-tekstueel nin_type is onbekend, ook bij een geldig nin`() {
        listOf(null, "", "bsn", "SSN", "PSEUDONIEM", 7, listOf("BSN")).forEach { type ->
            assertThat(NinNormalisatie.normaliseer("999993653", type)).describedAs("$type").isEqualTo(Uitkomst.OnbekendType)
        }
    }

    @Test
    fun `het type wordt eerst getoetst, dus een onbekend type met een ongeldig nin blijft onbekend type`() {
        assertThat(NinNormalisatie.normaliseer("onzin", "SSN")).isEqualTo(Uitkomst.OnbekendType)
    }
}