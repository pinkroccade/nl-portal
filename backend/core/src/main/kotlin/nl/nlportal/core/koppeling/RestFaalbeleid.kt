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

import io.github.oshai.kotlinlogging.KotlinLogging
import nl.nlportal.core.tenancy.CorrelatieMdc
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import java.util.UUID

/**
 * Het centrale faalbeleid (#844) voor een REST-controller: dezelfde codes en sleutel als de GraphQL-foutafhandeling, zodat de
 * beheerder de log vindt. Een controller die bestanden levert of ontvangt erft hiervan in plaats van de afhandelaars te kopiëren.
 *
 * Geen exceptiemelding naar de browser: een interne fout gaat met melding de log in, de browser krijgt alleen code en correlatieId.
 */
abstract class RestFaalbeleid {
    /** Waar de fout optrad, voor de logregel; bijvoorbeeld "een documentupload". */
    protected abstract val foutContext: String

    @ExceptionHandler(KoppelingException::class)
    fun koppelingFout(e: KoppelingException): ResponseEntity<Map<String, String>> = ResponseEntity(mapOf("code" to "KOPPELING_FOUT", "correlatieId" to e.correlatieId), HttpStatus.BAD_GATEWAY)

    @ExceptionHandler(GeenToegangException::class)
    fun geenToegang(e: GeenToegangException): ResponseEntity<Map<String, String>> = ResponseEntity(mapOf("code" to "GEEN_TOEGANG"), HttpStatus.FORBIDDEN)

    @ExceptionHandler(ModuleNotConfiguredException::class)
    fun moduleNietGeconfigureerd(e: ModuleNotConfiguredException) = intern(e, "MODULE_NIET_GECONFIGUREERD")

    @ExceptionHandler(TenantContextMissingException::class)
    fun tenantOntbreekt(e: TenantContextMissingException) = intern(e, "TENANT_ONTBREEKT")

    @ExceptionHandler(KoppelingConfiguratieException::class)
    fun koppelingConfiguratieFout(e: KoppelingConfiguratieException) = intern(e, "KOPPELING_FOUT")

    private fun intern(
        e: Throwable,
        code: String,
    ): ResponseEntity<Map<String, String>> {
        val correlatieId = UUID.randomUUID().toString()
        CorrelatieMdc.metCorrelatieId(correlatieId) {
            log.warn { "Interne fout bij $foutContext ($code, ${e::class.simpleName}: ${e.message}), referentie $correlatieId" }
        }
        return ResponseEntity(mapOf("code" to code, "correlatieId" to correlatieId), HttpStatus.INTERNAL_SERVER_ERROR)
    }

    private companion object {
        val log = KotlinLogging.logger {}
    }
}