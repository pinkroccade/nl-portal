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
package nl.nlportal.berichten.web.rest

import nl.nlportal.berichten.service.BerichtenService
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingConfiguratieException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.KoppelingFoutsoort
import nl.nlportal.core.koppeling.KoppelingProblem
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.server.ResponseStatusException

class BerichtDocumentResourceFoutenTest {
    private val service: BerichtenService = mock()
    private val resource = BerichtDocumentResource(service)

    @Test
    fun `een storing van de koppeling is een 502 met KOPPELING_FOUT en het correlatieId`() {
        val fout = KoppelingException("objectenapi", KoppelingFoutsoort.NETWERK, KoppelingProblem(title = "netwerk", status = 502))

        val response = resource.koppelingFout(fout)

        assertThat(response.statusCode).isEqualTo(HttpStatus.BAD_GATEWAY)
        assertProbleem(response, 502, "KOPPELING_FOUT")
        assertThat(response.body!!.properties!!["correlatieId"]).isEqualTo(fout.correlatieId)
    }

    @Test
    fun `geen toegang is een 403 met GEEN_TOEGANG als problem+json`() {
        val response = resource.geenToegang(GeenToegangException())

        assertThat(response.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
        assertProbleem(response, 403, "GEEN_TOEGANG")
    }

    @Test
    fun `een tenant zonder module is een 500 met een vaste code en een correlatieId zonder configuratiepad`() {
        assertInterneFout(resource.moduleNietGeconfigureerd(ModuleNotConfiguredException("berichten", "geheim-pad")), "MODULE_NIET_GECONFIGUREERD")
    }

    @Test
    fun `zonder tenant is het een 500 met de code TENANT_ONTBREEKT`() {
        assertInterneFout(resource.tenantOntbreekt(TenantContextMissingException()), "TENANT_ONTBREEKT")
    }

    @Test
    fun `een configuratiefout van de koppeling is een 500 met KOPPELING_FOUT zonder de melding`() {
        assertInterneFout(resource.koppelingConfiguratieFout(KoppelingConfiguratieException("geheim-pad")), "KOPPELING_FOUT")
    }

    @Test
    fun `een onbekend bericht is een 404 problem+json met GEEN_TOEGANG zonder de reden`() {
        val response = resource.statusFout(ResponseStatusException(HttpStatus.NOT_FOUND, "Bericht not found"))

        assertProbleem(response, 404, "GEEN_TOEGANG")
        assertThat(response.body.toString()).doesNotContain("Bericht not found")
    }

    private fun assertInterneFout(
        response: ResponseEntity<ProblemDetail>,
        code: String,
    ) {
        assertProbleem(response, 500, code)
        assertThat(response.body.toString()).doesNotContain("geheim-pad")
    }

    /** Het contract van #1151: problem+json met status gelijk aan de HTTP-status, title, detail, code en correlatieId. */
    private fun assertProbleem(
        response: ResponseEntity<ProblemDetail>,
        status: Int,
        code: String,
    ) {
        assertThat(response.statusCode.value()).isEqualTo(status)
        assertThat(response.headers.contentType).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON)
        val body = response.body!!
        assertThat(body.status).isEqualTo(status)
        assertThat(body.title).isNotBlank()
        assertThat(body.detail).isNotBlank()
        assertThat(body.properties!!["code"]).isEqualTo(code)
        assertThat(body.properties!!["correlatieId"] as String).isNotBlank()
    }
}