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
import org.springframework.http.HttpStatus

class KoppelingExceptionTest {
    private fun fout(
        soort: KoppelingFoutsoort,
        status: Int,
    ) = KoppelingException.gesynthetiseerd("zaken", soort, status)

    @Test
    fun `een 404 van de bron wordt een ResponseStatusException zonder de reden van de bron`() {
        val rse = fout(KoppelingFoutsoort.BRON_NIET_CONFORM, 404).naarResponseStatus()

        assertThat(rse!!.statusCode).isEqualTo(HttpStatus.NOT_FOUND)
        assertThat(rse.reason).isNull()
    }

    @Test
    fun `een 401 van de bron wordt een ResponseStatusException`() {
        assertThat(fout(KoppelingFoutsoort.BRON_NIET_CONFORM, 401).naarResponseStatus()!!.statusCode).isEqualTo(HttpStatus.UNAUTHORIZED)
    }

    @Test
    fun `een andere bronstatus blijft een KoppelingException`() {
        assertThat(fout(KoppelingFoutsoort.BRON_NIET_CONFORM, 500).naarResponseStatus()).isNull()
        assertThat(fout(KoppelingFoutsoort.BRON_NIET_CONFORM, 403).naarResponseStatus()).isNull()
    }

    @Test
    fun `een storing onderweg met status 404 is geen antwoord van de bron en wordt niet omgezet`() {
        assertThat(fout(KoppelingFoutsoort.NETWERK, 404).naarResponseStatus()).isNull()
        assertThat(BRON_ANTWOORDT).containsExactlyInAnyOrder(KoppelingFoutsoort.BRON_PROBLEEM, KoppelingFoutsoort.BRON_NIET_CONFORM)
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
        assertThat(limiet.naarResponseStatus()).isNull()
    }
}