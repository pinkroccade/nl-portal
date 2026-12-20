/*
 * Copyright 2015-2025 Den Haag, Ritense, the Netherlands.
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
package nl.nlportal.graphql

import graphql.GraphQLError
import graphql.GraphqlErrorBuilder
import graphql.schema.DataFetchingEnvironment
import io.github.oshai.kotlinlogging.KotlinLogging
import nl.nlportal.core.fout.BekendeFoutException
import nl.nlportal.core.koppeling.GeenToegangException
import nl.nlportal.core.koppeling.KoppelingConfiguratieException
import nl.nlportal.core.koppeling.KoppelingException
import nl.nlportal.core.koppeling.NietGevondenException
import nl.nlportal.core.modulegate.EndpointNietGeregistreerdException
import nl.nlportal.core.modulegate.ModuleNotAvailableException
import nl.nlportal.core.modulestatus.Runbook
import nl.nlportal.core.tenancy.CorrelatieMdc
import nl.nlportal.core.tenancy.TenantContextMissingException
import nl.nlportal.core.util.ModuleNotConfiguredException
import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter
import org.springframework.http.HttpStatus
import org.springframework.security.core.AuthenticationException
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Zet een fout uit een data fetcher om naar een GraphQL-fout. Interne configuratiefouten (`ModuleNotConfiguredException`,
 * `TenantContextMissingException`, `KoppelingConfiguratieException`) bevatten OIN, koppeling- of headernamen en gaan dus
 * niet met hun melding naar de browser: de browser krijgt een vaste melding, een generieke code en een correlatieId. De log
 * noemt de code, het correlatieId, de klassenaam en de melding van de uitzondering (voor de beheerder), nooit de oorzaak
 * (`cause`) of een stacktrace. Elke andere (onbekende) fout krijgt de code `ONBEKENDE_FOUT`, een vaste melding en een correlatieId; alleen daar gaat de volledige uitzondering (met stacktrace) één keer op ERROR naar de log. `UNAUTHENTICATED` (geen identiteit: de sessie is verlopen of ongeldig) laat de frontend de sessie als
 * verlopen behandelen; `/graphql` geeft daarvoor geen HTTP 401 omdat anonieme queries bestaan. Een [BekendeFoutException] is een
 * verwachte weigering met een vaste melding en code zonder persoonsgegevens: die gaan naar de browser, zonder log of correlatieId.
 */
class GraphQLExceptionHandler : DataFetcherExceptionResolverAdapter() {
    override fun resolveToSingleError(
        ex: Throwable,
        env: DataFetchingEnvironment,
    ): GraphQLError? {
        val uitkomst =
            when (ex) {
                is EndpointNietGeregistreerdException -> Uitkomst(ex.message, mapOf("code" to "ENDPOINT_NIET_GEREGISTREERD"))

                is ModuleNotAvailableException -> Uitkomst(ex.message, mapOf("code" to "MODULE_NOT_AVAILABLE", "module" to ex.module))

                // Foutdetails van een bron gaan niet naar de browser: alleen een generieke code en de referentie voor de log.
                is KoppelingException -> Uitkomst(ex.message, mapOf("code" to "KOPPELING_FOUT", "correlatieId" to ex.correlatieId))

                // Wel een identiteit maar geen machtiging (403-semantiek): vaste code, geen object of gegevens van de aanvraag.
                is GeenToegangException -> Uitkomst("Geen toegang", mapOf("code" to "GEEN_TOEGANG"))

                // Een onbekend of vreemd object: dezelfde weigering als geen machtiging, zodat bestaan of niet bestaan niet verraden wordt.
                is NietGevondenException -> Uitkomst("Geen toegang", mapOf("code" to "GEEN_TOEGANG"))

                // Geen identiteit (sessie verlopen of ongeldig): de frontend behandelt deze code als verlopen sessie. Nooit de melding van de bron doorgeven.
                is AuthenticationException -> Uitkomst("Niet geauthenticeerd", mapOf("code" to "UNAUTHENTICATED"))

                // Een 404 of 403 van een bron: dezelfde weigering als geen machtiging, zodat bestaan of niet bestaan niet verraden wordt. De reden van de bron gaat nooit mee. Een 401 blijft bewust onbekend: dat zijn onze eigen credentials bij de bron, geen verlopen sessie van de inwoner.
                is ResponseStatusException -> if (ex.statusCode in GEEN_TOEGANG_STATUSSEN) Uitkomst("Geen toegang", mapOf("code" to "GEEN_TOEGANG")) else onbekend(ex, env)

                is ModuleNotConfiguredException -> intern(ex, "Module is niet beschikbaar", "MODULE_NIET_GECONFIGUREERD")

                is TenantContextMissingException -> intern(ex, "Niet geautoriseerd", "TENANT_ONTBREEKT")

                is KoppelingConfiguratieException -> intern(ex, "Koppeling is niet beschikbaar", "KOPPELING_FOUT")

                // Een verwachte weigering: de vaste melding en code mogen naar de browser, dus geen log en geen correlatieId.
                is BekendeFoutException -> Uitkomst(ex.fout.melding, mapOf("code" to ex.fout.code))

                // Onbekend: nooit de letterlijke melding naar de browser (kan een URL, query of identificatie bevatten). Vaste melding, code en referentie; de volledige uitzondering gaat één keer op ERROR naar de log.
                else -> onbekend(ex, env)
            }
        return GraphqlErrorBuilder
            .newError()
            .message(uitkomst.melding)
            .also { error -> uitkomst.extensions?.let { error.extensions(it) } }
            .path(env.executionStepInfo.path)
            .location(env.field.sourceLocation)
            .build()
    }

    private fun intern(
        ex: Throwable,
        melding: String,
        code: String,
    ): Uitkomst {
        val correlatieId = UUID.randomUUID().toString()
        CorrelatieMdc.metCorrelatieId(correlatieId) { log.warn { "Interne fout bij een GraphQL-aanroep ($code, ${ex::class.simpleName}: ${ex.message}), referentie $correlatieId. ${Runbook.VERWIJZING}" } }
        return Uitkomst(melding, mapOf("code" to code, "correlatieId" to correlatieId))
    }

    private fun onbekend(
        ex: Throwable,
        env: DataFetchingEnvironment,
    ): Uitkomst {
        val correlatieId = UUID.randomUUID().toString()
        CorrelatieMdc.metCorrelatieId(correlatieId) { log.error(ex) { "Onbekende fout bij een GraphQL-aanroep (ONBEKENDE_FOUT) op pad ${env.executionStepInfo.path}, referentie $correlatieId" } }
        return Uitkomst(ONBEKENDE_FOUT_MELDING, mapOf("code" to "ONBEKENDE_FOUT", "correlatieId" to correlatieId))
    }

    private class Uitkomst(
        val melding: String?,
        val extensions: Map<String, Any>?,
    )

    private companion object {
        val log = KotlinLogging.logger {}
        val GEEN_TOEGANG_STATUSSEN = setOf(HttpStatus.NOT_FOUND, HttpStatus.FORBIDDEN)
        const val ONBEKENDE_FOUT_MELDING = "Er ging iets mis. Probeer het later opnieuw."
    }
}