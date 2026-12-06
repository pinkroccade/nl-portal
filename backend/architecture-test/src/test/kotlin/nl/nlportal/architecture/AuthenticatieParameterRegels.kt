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
package nl.nlportal.architecture

import com.tngtech.archunit.base.DescribedPredicate
import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.domain.JavaMethod
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.core.annotation.AnnotationAttributes

/** Een toegestane publieke GraphQL-operatie: [operatie] is de naam van het veld op het roottype (query, mutation of subscription), [reden] waarom zij anoniem mag, [ticket] waar dat wordt opgelost. */
data class PubliekeOperatie(
    val operatie: String,
    val reden: String,
    val ticket: String,
) {
    init {
        require(operatie.isNotBlank()) { "vermelding mist een operatie" }
        require(reden.isNotBlank()) { "vermelding $operatie mist een reden" }
        require(ticket.isNotBlank()) { "vermelding $operatie mist een ticket" }
    }
}

/**
 * Elke root-handler ontvangt de identiteit ([N-ASVS-5.0 8.2.1], principe P-01): een GraphQL-rootveld of REST-handler zonder
 * `PortalAuthentication`-parameter heeft geen identiteit om de toegang tot een object mee te controleren.
 *
 * Publiek is alleen wat de beveiligingsketen ook anoniem doorlaat: een REST-handler waarvan elk volledig pad onder `/api/public`
 * valt, en een GraphQL-operatie op de [allowlist] met reden en ticket. Een vermelding waarvan de operatie niet meer bestaat of
 * inmiddels een identiteit ontvangt, laat de test falen ([verouderdeVermeldingen], ratchet). De REST-paden worden bepaald zoals
 * [EntryPointScanner] ze bepaalt, zodat het inventaris en deze regels dezelfde handlers publiek noemen.
 */
class AuthenticatieParameterRegels(
    val allowlist: List<PubliekeOperatie> = emptyList(),
) {
    private val publiekeOperaties = allowlist.map { it.operatie }.toSet()

    private val isRootHandler =
        DescribedPredicate.describe<JavaMethod>("are a GraphQL root operation or a REST handler") { method ->
            method.rootOperatie() != null || method.isRestHandler()
        }

    private val isPubliekeRestHandler =
        DescribedPredicate.describe<JavaMethod>("are a REST handler whose every path is below /api/public") { method -> method.isPubliek() }

    /** Een genest veld: `@SchemaMapping` of `@BatchMapping`, dus geen rootoperatie (die zijn meta-geannoteerd met `@SchemaMapping`). */
    private val isGenestVeld =
        DescribedPredicate.describe<JavaMethod>("are a nested GraphQL field mapping") { method ->
            (method.draagt(SCHEMA_MAPPING) || method.draagt(BATCH_MAPPING)) && method.rootOperatie() == null
        }

    /** Elke GraphQL-rootoperatie en elke REST-handler buiten `/api/public` heeft een parameter van het type `PortalAuthentication`. */
    fun rootHandlersOntvangenDeIdentiteit(): ArchRule =
        methods()
            .that(isRootHandler)
            .should(
                object : ArchCondition<JavaMethod>("have a PortalAuthentication parameter, unless they are public") {
                    override fun check(
                        method: JavaMethod,
                        events: ConditionEvents,
                    ) {
                        val operatie = method.rootOperatie()
                        val toegestaan = method.heeftIdentiteit() || method.isPubliek() || (operatie != null && operatie in publiekeOperaties)
                        val soort =
                            when {
                                operatie != null -> "GraphQL-operatie '$operatie'"
                                else -> "REST-handler ${method.restPaden().joinToString(", ")}"
                            }
                        events.add(
                            SimpleConditionEvent(
                                method,
                                toegestaan,
                                "${method.description}: $soort heeft geen parameter van type $PORTAL_AUTHENTICATION [N-ASVS-5.0 8.2.1]",
                            ),
                        )
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "een root-handler zonder identiteit kan niet controleren wie de aanroeper is en namens wie hij handelt " +
                    "([N-ASVS-5.0 8.2.1]; P-01: alleen wat op de allowlist staat met reden en ticket is publiek)",
            )

    /** Een publieke REST-handler (elk pad onder `/api/public`) heeft geen `PortalAuthentication`-parameter: anoniem is die leeg. */
    fun publiekePadenOntvangenGeenIdentiteit(): ArchRule =
        methods()
            .that(isPubliekeRestHandler)
            .should(
                object : ArchCondition<JavaMethod>("have no PortalAuthentication parameter") {
                    override fun check(
                        method: JavaMethod,
                        events: ConditionEvents,
                    ) {
                        events.add(
                            SimpleConditionEvent(
                                method,
                                !method.heeftIdentiteit(),
                                "${method.description}: publieke REST-handler ${method.restPaden().joinToString(", ")} heeft een parameter van " +
                                    "type $PORTAL_AUTHENTICATION; anoniem is die leeg ([N-ASVS-5.0 8.2.1])",
                            ),
                        )
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "een identiteitsparameter op een pad dat de beveiligingsketen anoniem doorlaat is leeg of wordt genegeerd, " +
                    "en suggereert een controle die er niet is ([N-ASVS-5.0 8.2.1]; P-01)",
            )

    /** Een genest veld (`@SchemaMapping` of `@BatchMapping`) zonder identiteit heeft geen `@Argument`- of `@Arguments`-parameter. */
    fun genesteVeldenZonderIdentiteitKrijgenGeenArgument(): ArchRule =
        methods()
            .that(isGenestVeld)
            .should(
                object : ArchCondition<JavaMethod>("have no @Argument or @Arguments parameter without a PortalAuthentication parameter") {
                    override fun check(
                        method: JavaMethod,
                        events: ConditionEvents,
                    ) {
                        events.add(
                            SimpleConditionEvent(
                                method,
                                method.heeftIdentiteit() || method.argumentParameters().isEmpty(),
                                "${method.description}: genest veld zonder parameter van type $PORTAL_AUTHENTICATION heeft een client-argument " +
                                    "(${method.argumentParameters().joinToString(", ")}); het argument is dan niet gekoppeld aan een identiteit " +
                                    "([N-ASVS-5.0 8.2.1])",
                            ),
                        )
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "een client-argument in een genest veld zonder identiteit omzeilt de toegangscontrole van het rootveld: de aanroeper " +
                    "kiest het argument, maar niets controleert of hij het mag zien ([N-ASVS-5.0 8.2.1]; P-01)",
            )

    /** De vermeldingen waarvan de operatie niet bestaat of inmiddels overal een identiteit ontvangt: die horen van de allowlist af (ratchet). */
    fun verouderdeVermeldingen(classes: JavaClasses): List<PubliekeOperatie> {
        val zonderIdentiteit = classes.flatMap { it.methods }.filter { it.rootOperatie() != null && !it.heeftIdentiteit() }
        return allowlist.filter { vermelding -> zonderIdentiteit.none { it.rootOperatie() == vermelding.operatie } }
    }

    companion object {
        private const val ARGUMENT = "org.springframework.graphql.data.method.annotation.Argument"
        private const val ARGUMENTS = "org.springframework.graphql.data.method.annotation.Arguments"
        private const val BATCH_MAPPING = "org.springframework.graphql.data.method.annotation.BatchMapping"
        private const val CONTROLLER = "org.springframework.stereotype.Controller"
        private const val MUTATION_MAPPING = "org.springframework.graphql.data.method.annotation.MutationMapping"
        private const val QUERY_MAPPING = "org.springframework.graphql.data.method.annotation.QueryMapping"
        private const val REQUEST_MAPPING = "org.springframework.web.bind.annotation.RequestMapping"
        private const val SCHEMA_MAPPING = "org.springframework.graphql.data.method.annotation.SchemaMapping"
        private const val SUBSCRIPTION_MAPPING = "org.springframework.graphql.data.method.annotation.SubscriptionMapping"
        const val PORTAL_AUTHENTICATION = "nl.nlportal.portal.authentication.domain.PortalAuthentication"

        /** `/api/public` en alles daaronder laat de beveiligingsketen anoniem door. */
        private const val PUBLIEK_PREFIX = "/api/public/"
        private const val PUBLIEK_ROOT = "/api/public"

        private val ROOT_ANNOTATIES = listOf(QUERY_MAPPING, MUTATION_MAPPING, SUBSCRIPTION_MAPPING)
        private val ARGUMENT_ANNOTATIES = listOf(ARGUMENT, ARGUMENTS)

        /** De regels voor de echte code; er is geen publieke GraphQL-operatie. */
        val production = AuthenticatieParameterRegels()

        private fun JavaClass.isController() = isAnnotatedWith(CONTROLLER) || isMetaAnnotatedWith(CONTROLLER)

        private fun JavaMethod.draagt(annotatie: String) = isAnnotatedWith(annotatie) || isMetaAnnotatedWith(annotatie)

        private fun JavaMethod.heeftIdentiteit() = parameters.any { it.rawType.name == PORTAL_AUTHENTICATION }

        private fun JavaMethod.isRestHandler() = draagt(REQUEST_MAPPING) && owner.isController()

        /** De naam van de GraphQL-rootoperatie van deze methode, of `null` als zij er geen heeft. */
        private fun JavaMethod.rootOperatie(): String? {
            val annotatie = ROOT_ANNOTATIES.firstOrNull { draagt(it) } ?: return null
            val naam =
                AnnotatedElementUtils
                    .findMergedAnnotationAttributes(reflect(), annotatie, false, false)
                    ?.get("name")
                    ?.toString()
                    .orEmpty()
            return naam.ifEmpty { name }
        }

        /** De REST-paden van een handler: elk klassepad uitgebreid met elk methodepad, samengevoegd zoals [EntryPointScanner] dat doet. */
        private fun JavaMethod.restPaden(): List<String> {
            val methode = AnnotatedElementUtils.findMergedAnnotationAttributes(reflect(), REQUEST_MAPPING, false, false) ?: return emptyList()
            val klasse = AnnotatedElementUtils.findMergedAnnotationAttributes(owner.reflect(), REQUEST_MAPPING, false, false)
            return paden(klasse)
                .ifEmpty { listOf("") }
                .flatMap { prefix -> paden(methode).ifEmpty { listOf("") }.map { suffix -> EntryPointScanner.joinPath(prefix, suffix) } }
        }

        /** De `path`-waarden van een samengevoegde `@RequestMapping`: leeg wanneer de annotatie geen pad noemt. */
        private fun paden(attributes: AnnotationAttributes?): List<String> = attributes?.getStringArray("path")?.toList().orEmpty()

        /** Publiek: elk volledig pad begint met `/api/public/` of is gelijk aan `/api/public`. */
        private fun JavaMethod.isPubliek() = isRestHandler() && restPaden().let { paden -> paden.isNotEmpty() && paden.all(::isPubliekPad) }

        private fun isPubliekPad(pad: String) = pad.startsWith(PUBLIEK_PREFIX) || pad == PUBLIEK_ROOT

        private fun JavaMethod.argumentParameters() = parameters.filter { parameter -> parameter.annotations.any { it.type.name in ARGUMENT_ANNOTATIES } }
    }
}