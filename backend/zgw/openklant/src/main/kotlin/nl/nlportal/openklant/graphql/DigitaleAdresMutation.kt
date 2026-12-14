/*
 * Copyright 2015-2024 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.openklant.graphql

import nl.nlportal.core.modulegate.ModuleEndpoint
import nl.nlportal.core.util.uitBron
import java.time.LocalDate
import java.util.UUID
import nl.nlportal.portal.authentication.domain.PortalAuthentication
import nl.nlportal.openklant.graphql.domain.DigitaleAdresRequest
import nl.nlportal.openklant.graphql.domain.DigitaleAdresResponse
import nl.nlportal.openklant.graphql.domain.DigitaleAdresType
import nl.nlportal.openklant.service.OpenKlant2Service
import nl.nlportal.verificatie.graphql.domain.VerificatieCreateInput
import nl.nlportal.verificatie.graphql.domain.VerificatieType
import nl.nlportal.verificatie.graphql.domain.VerificatieVerifyInput
import nl.nlportal.verificatie.service.VerificatieService
import org.springframework.graphql.data.method.annotation.Argument
import org.springframework.graphql.data.method.annotation.MutationMapping
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Controller
import org.springframework.web.server.ResponseStatusException

@ModuleEndpoint("openklant")
@Controller
class DigitaleAdresMutation(
    private val openklant2Service: OpenKlant2Service,
    private val verificatieService: VerificatieService?,
) {
    @MutationMapping
    suspend fun createUserDigitaleAdres(
        authentication: PortalAuthentication,
        @Argument digitaleAdresRequest: DigitaleAdresRequest,
    ): DigitaleAdresResponse? {
        var verificatieDatum: LocalDate? = null
        if (verificatieService != null &&
            verificatieService.vereistVerificatie(DigitaleAdresType.toVerificationType(digitaleAdresRequest.type))
        ) {
            // verificate flow
            val response = doVerificatie(digitaleAdresRequest)
            if (response != null) return response

            verificatieDatum = LocalDate.now()
        }

        val digitaleAdres =
            openklant2Service.createDigitaleAdres(
                authentication = authentication,
                digitaleAdres = digitaleAdresRequest.asOpenKlant2DigitaleAdres(verificatieDatum),
            )
        return digitaleAdres?.let { DigitaleAdresResponse.fromOpenKlant2DigitaleAdres(digitaleAdres, verificatieService) }
    }

    @MutationMapping
    suspend fun updateUserDigitaleAdres(
        authentication: PortalAuthentication,
        @Argument digitaleAdresRequest: DigitaleAdresRequest,
    ): DigitaleAdresResponse? {
        var verificatieDatum: LocalDate? = null
        if (verificatieService != null &&
            verificatieService.vereistVerificatie(DigitaleAdresType.toVerificationType(digitaleAdresRequest.type))
        ) {
            // Alleen de bestaande datum uit Open Klant telt, en alleen als waarde en type ongewijzigd zijn; nooit een waarde uit het request.
            verificatieDatum = bestaandeVerificatieDatum(authentication, digitaleAdresRequest)
            if (verificatieDatum == null) {
                // verificate flow
                val response = doVerificatie(digitaleAdresRequest)
                if (response != null) return response
                verificatieDatum = LocalDate.now()
            }
        }
        val digitaleAdres =
            openklant2Service
                .updateDigitaleAdresById(
                    authentication = authentication,
                    digitaleAdres = digitaleAdresRequest.asOpenKlant2DigitaleAdresUpdate(verificatieDatum),
                )

        return digitaleAdres?.let { DigitaleAdresResponse.fromOpenKlant2DigitaleAdres(digitaleAdres, verificatieService) }
    }

    private suspend fun bestaandeVerificatieDatum(
        authentication: PortalAuthentication,
        digitaleAdresRequest: DigitaleAdresRequest,
    ): LocalDate? =
        openklant2Service
            .findDigitaleAdressen(authentication)
            .singleOrNull { it.uuid != null && it.uuid == digitaleAdresRequest.uuid }
            ?.takeIf {
                it.adres == digitaleAdresRequest.waarde &&
                    it.soortDigitaalAdres.equals(digitaleAdresRequest.type.name, ignoreCase = true)
            }?.verificatieDatum

    @MutationMapping
    suspend fun deleteUserDigitaleAdres(
        authentication: PortalAuthentication,
        @Argument digitaleAdresId: UUID,
    ): Boolean? {
        openklant2Service
            .deleteDigitaleAdresById(
                authentication = authentication,
                digitaleAdresId = digitaleAdresId,
            )
        return null
    }

    suspend fun doVerificatie(
        digitaleAdresRequest: DigitaleAdresRequest,
    ): DigitaleAdresResponse? =
        if (digitaleAdresRequest.verificatieCode != null) {
            // there is a verificatie code. first we need to verify the code
            val verifyResponse =
                verificatieService.uitBron("Geen VerificatieService beschikbaar terwijl een verificatiecode is opgegeven").verify(
                    VerificatieVerifyInput(
                        uuid = digitaleAdresRequest.uuid,
                        waarde = digitaleAdresRequest.waarde,
                        type = VerificatieType.valueOf(digitaleAdresRequest.type.toString()),
                        code = digitaleAdresRequest.verificatieCode,
                    ),
                )

            if (verifyResponse.errorMessage != null) {
                throw ResponseStatusException(HttpStatus.BAD_REQUEST, verifyResponse.errorMessage)
            }

            if (!verifyResponse.verified) {
                DigitaleAdresResponse(
                    waarde = digitaleAdresRequest.waarde,
                    type = digitaleAdresRequest.type,
                    omschrijving = digitaleAdresRequest.omschrijving,
                    referentie = digitaleAdresRequest.omschrijving,
                    uuid = digitaleAdresRequest.uuid,
                    verificatieCodeVerified = false,
                )
            } else {
                null
            }
        } else {
            // create a verificatie request
            val createResponse =
                verificatieService.uitBron("Geen VerificatieService beschikbaar om een verificatie aan te maken").createVerificatie(
                    VerificatieCreateInput(
                        uuid = digitaleAdresRequest.uuid,
                        waarde = digitaleAdresRequest.waarde,
                        type = VerificatieType.valueOf(digitaleAdresRequest.type.toString()),
                    ),
                )

            if (createResponse.errorMessage != null) {
                throw ResponseStatusException(HttpStatus.BAD_REQUEST, createResponse.errorMessage)
            }

            if (!createResponse.success) {
                throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Create verificatie was not successful")
            }

            DigitaleAdresResponse(
                waarde = digitaleAdresRequest.waarde,
                type = digitaleAdresRequest.type,
                omschrijving = digitaleAdresRequest.omschrijving,
                referentie = digitaleAdresRequest.omschrijving,
                verificatieNeeded = true,
                uuid = digitaleAdresRequest.uuid,
            )
        }
}