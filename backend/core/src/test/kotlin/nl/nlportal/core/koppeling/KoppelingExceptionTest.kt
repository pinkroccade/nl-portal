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
package nl.nlportal.core.koppeling

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class KoppelingExceptionTest {
    private fun fout(
        soort: KoppelingFoutsoort,
        status: Int,
    ) = KoppelingException.gesynthetiseerd("zaken", soort, status)

    @Test
    fun `een weigering van de bron is een eigen soort die als bronantwoord telt maar geen storing is`() {
        assertThat(BRON_ANTWOORDT).containsExactlyInAnyOrder(KoppelingFoutsoort.BRON_PROBLEEM, KoppelingFoutsoort.BRON_NIET_CONFORM, KoppelingFoutsoort.TOEGANG_GEWEIGERD)
        assertThat(fout(KoppelingFoutsoort.TOEGANG_GEWEIGERD, 401).isStoring).isFalse()
        assertThat(fout(KoppelingFoutsoort.TOEGANG_GEWEIGERD, 403).isStoring).isFalse()
    }

    @Test
    fun `een bronfout telt vanaf status 500 als storing van de bron en een 4xx niet`() {
        assertThat(fout(KoppelingFoutsoort.BRON_PROBLEEM, 500).isStoring).isTrue()
        assertThat(fout(KoppelingFoutsoort.BRON_NIET_CONFORM, 503).isStoring).isTrue()
        assertThat(fout(KoppelingFoutsoort.BRON_PROBLEEM, 499).isStoring).isFalse()
        assertThat(fout(KoppelingFoutsoort.BRON_NIET_CONFORM, 404).isStoring).isFalse()
    }

    @Test
    fun `een storing onderweg telt altijd als storing van de bron`() {
        assertThat(fout(KoppelingFoutsoort.NETWERK, 502).isStoring).isTrue()
        assertThat(fout(KoppelingFoutsoort.TIMEOUT, 504).isStoring).isTrue()
        assertThat(fout(KoppelingFoutsoort.ANTWOORD_ONBRUIKBAAR, 502).isStoring).isTrue()
    }

    @Test
    fun `een paginalimiet is een 502 maar geen storing van de bron`() {
        val limiet = fout(KoppelingFoutsoort.PAGINA_LIMIET, 502)

        assertThat(limiet.isStoring).isFalse()
    }
}