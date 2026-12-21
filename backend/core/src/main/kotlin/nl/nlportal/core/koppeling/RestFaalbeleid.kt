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
import nl.nlportal.core.modulestatus.Runbook
import nl.nlportal.core.tenancy.CorrelatieMdc
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import nl.nlportal.core.koppeling.RestProbleem.probleem
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Het centrale faalbeleid (#844) voor een REST-controller: dezelfde codes en sleutel als de GraphQL-foutafhandeling, zodat de
 * beheerder de log vindt. Een controller die bestanden levert of ontvangt erft hiervan in plaats van de afhandelaars te kopiëren.
 *
 * Geen exceptiemelding naar de browser: een interne fout gaat met melding de log in, de browser krijgt alleen de vaste problem+json van [RestProbleem] (RFC 9457, #1151).
 */
abstract class RestFaalbeleid {
    /** Waar de fout optrad, voor de logregel; bijvoorbeeld "een documentupload". */
    protected abstract val foutContext: String

    @ExceptionHandler(KoppelingException::class)
    fun koppelingFout(e: KoppelingException): ResponseEntity<ProblemDetail> = probleem(HttpStatus.BAD_GATEWAY, "KOPPELING_FOUT", "Koppeling niet beschikbaar", "De gevraagde gegevens zijn tijdelijk niet beschikbaar.", e.correlatieId)

    @ExceptionHandler(GeenToegangException::class)
    fun geenToegang(e: GeenToegangException): ResponseEntity<ProblemDetail> = geenToegang(HttpStatus.FORBIDDEN)

    /** Een onbekend of vreemd object: 404 `GEEN_TOEGANG`, dezelfde uitkomst als een 404 van een bron ([statusFout]). */
    @ExceptionHandler(NietGevondenException::class)
    fun nietGevonden(e: NietGevondenException): ResponseEntity<ProblemDetail> = geenToegang(HttpStatus.NOT_FOUND)

    /**
     * Een status die de service als [ResponseStatusException] gooit (nog een ratchet in de architectuurtest). 404 is `GEEN_TOEGANG`: een onbekend
     * en een vreemd object zijn bewust niet te onderscheiden. Een 401 of 403 is geen sessiefout en geen weigering van de inwoner: alleen de eigen
     * sessie levert een 401 (ADR 0030 besluit 5, en die komt van de securityketen, niet van een service), en een eigen weigering is een
     * [GeenToegangException]. Wat hier als 401 of 403 aankomt is dus een weigering van een bron of een fout van de koppeling: `KOPPELING_FOUT`
     * (502). Elke andere status (bijvoorbeeld een ongeldige padvariabele) is `ONBEKENDE_FOUT`; de `reason` van de exceptie gaat nooit mee.
     */
    @ExceptionHandler(ResponseStatusException::class)
    fun statusFout(e: ResponseStatusException): ResponseEntity<ProblemDetail> {
        val status = HttpStatus.resolve(e.statusCode.value()) ?: HttpStatus.INTERNAL_SERVER_ERROR
        if (status == HttpStatus.NOT_FOUND) return geenToegang(status)
        if (status == HttpStatus.UNAUTHORIZED || status == HttpStatus.FORBIDDEN) {
            val correlatieId = UUID.randomUUID().toString()
            CorrelatieMdc.metCorrelatieId(correlatieId) {
                log.warn { "Bron of koppeling weigerde de toegang bij $foutContext (${status.value()}), referentie $correlatieId. ${Runbook.VERWIJZING}" }
            }
            return probleem(HttpStatus.BAD_GATEWAY, "KOPPELING_FOUT", "Koppeling niet beschikbaar", "De gevraagde gegevens zijn tijdelijk niet beschikbaar.", correlatieId)
        }
        val correlatieId = UUID.randomUUID().toString()
        CorrelatieMdc.metCorrelatieId(correlatieId) {
            log.warn { "Fout bij $foutContext (${status.value()}), referentie $correlatieId" }
        }
        return probleem(status, "ONBEKENDE_FOUT", status.reasonPhrase, "Het verzoek kon niet worden verwerkt.", correlatieId)
    }

    @ExceptionHandler(ModuleNotConfiguredException::class)
    fun moduleNietGeconfigureerd(e: ModuleNotConfiguredException) = intern(e, "MODULE_NIET_GECONFIGUREERD")

    @ExceptionHandler(TenantContextMissingException::class)
    fun tenantOntbreekt(e: TenantContextMissingException) = intern(e, "TENANT_ONTBREEKT")

    @ExceptionHandler(KoppelingConfiguratieException::class)
    fun koppelingConfiguratieFout(e: KoppelingConfiguratieException) = intern(e, "KOPPELING_FOUT")

    private fun geenToegang(status: HttpStatus): ResponseEntity<ProblemDetail> {
        val correlatieId = UUID.randomUUID().toString()
        CorrelatieMdc.metCorrelatieId(correlatieId) {
            log.info { "Toegang geweigerd bij $foutContext (${status.value()}), referentie $correlatieId" }
        }
        return probleem(status, "GEEN_TOEGANG", "Geen toegang", "U heeft geen toegang tot de gevraagde gegevens.", correlatieId)
    }

    private fun intern(
        e: Throwable,
        code: String,
    ): ResponseEntity<ProblemDetail> {
        val correlatieId = UUID.randomUUID().toString()
        CorrelatieMdc.metCorrelatieId(correlatieId) {
            log.warn { "Interne fout bij $foutContext ($code, ${e::class.simpleName}: ${e.message}), referentie $correlatieId. ${Runbook.VERWIJZING}" }
        }
        return probleem(HttpStatus.INTERNAL_SERVER_ERROR, code, "Interne fout", "Het verzoek kon niet worden verwerkt.", correlatieId)
    }

    private companion object {
        val log = KotlinLogging.logger {}
    }
}