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

import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import java.util.UUID

/**
 * De ene foutvorm van een REST-antwoord (#1151): `application/problem+json` volgens RFC 9457 met `status` (gelijk aan de HTTP-status,
 * §3.1.2), `title` en `detail`, aangevuld met de extension members `code` (uit `foutcodes.snapshot`) en `correlatieId`.
 *
 * [detail] is een vaste zin: nooit een bronwaarde, token, stacktrace of persoonsgegeven (ASVS 16.5.1). De [correlatieId] is de
 * sleutel waarmee de beheerder de logregel vindt; geef die van de fout mee als die er al is, anders komt er een nieuwe.
 */
object RestProbleem {
    fun probleem(
        status: HttpStatus,
        code: String,
        title: String,
        detail: String,
        correlatieId: String = UUID.randomUUID().toString(),
    ): ResponseEntity<ProblemDetail> {
        val probleem = ProblemDetail.forStatusAndDetail(status, detail)
        probleem.title = title
        probleem.setProperty("code", code)
        probleem.setProperty("correlatieId", correlatieId)
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(probleem)
    }
}