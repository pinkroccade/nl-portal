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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource

class KoppelingExceptionTest {
    private fun fout(
        soort: KoppelingFoutsoort,
        status: Int,
    ) = KoppelingException("zaken", soort, KoppelingProblem(title = "t", status = status))

    @ParameterizedTest
    @EnumSource(value = KoppelingFoutsoort::class, names = ["NETWERK", "TIMEOUT", "ANTWOORD_ONBRUIKBAAR"])
    fun `netwerk, timeout en een onbruikbaar antwoord zijn altijd een storing`(soort: KoppelingFoutsoort) {
        assertThat(fout(soort, 400).isStoring).isTrue()
    }

    @ParameterizedTest
    @EnumSource(value = KoppelingFoutsoort::class, names = ["HOST_BINDING", "LIMIET", "CIRCUIT_OPEN"])
    fun `een weigering aan onze kant is nooit een storing van de bron`(soort: KoppelingFoutsoort) {
        assertThat(fout(soort, 599).isStoring).isFalse()
    }

    @ParameterizedTest
    @CsvSource("BRON_PROBLEEM,499,false", "BRON_PROBLEEM,500,true", "BRON_NIET_CONFORM,499,false", "BRON_NIET_CONFORM,500,true")
    fun `een bronfout is een storing vanaf status 500, een 4xx is de aanvraag`(
        soort: KoppelingFoutsoort,
        status: Int,
        verwacht: Boolean,
    ) {
        assertThat(fout(soort, status).isStoring).isEqualTo(verwacht)
    }

    @Test
    fun `een gesynthetiseerde fout draagt type, titel en status van de soort en een eigen status als die gegeven is`() {
        val standaard = KoppelingException.gesynthetiseerd("zaken", KoppelingFoutsoort.TIMEOUT)
        val eigen = KoppelingException.gesynthetiseerd("zaken", KoppelingFoutsoort.BRON_NIET_CONFORM, status = 404)

        assertThat(standaard.status).isEqualTo(504)
        assertThat(standaard.problem.type.toString()).isEqualTo("urn:nl-portal:koppeling:timeout")
        assertThat(standaard.problem.title).isEqualTo(KoppelingFoutsoort.TIMEOUT.titel)
        assertThat(eigen.status).isEqualTo(404)
        assertThat(standaard.message).contains("zaken", standaard.correlatieId)
    }
}