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
import com.tngtech.archunit.core.domain.JavaCall
import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import com.tngtech.archunit.library.dependencies.SliceAssignment
import com.tngtech.archunit.library.dependencies.SliceIdentifier
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices

/** ArchUnit rules derived from a module mapping, so they can be proven against fixture mappings. */
class ArchitectureRules(
    private val mappings: List<ModuleMapping>,
    private val breedeCatchUitzonderingen: Map<String, String> = emptyMap(),
) {
    private fun mappingOf(javaClass: JavaClass): ModuleMapping? =
        mappings
            .filter { it.owns(javaClass.packageName) }
            .maxByOrNull { it.packagePrefix.length }

    private fun inLayer(layer: Layer) = DescribedPredicate.describe<JavaClass>("reside in layer $layer") { c -> mappingOf(c)?.layer == layer }

    private fun notInLayer(layer: Layer) = DescribedPredicate.describe<JavaClass>("reside outside layer $layer") { c -> mappingOf(c)?.layer != layer }

    fun coreDoesNotDependOnFeature(): ArchRule = layerDoesNotDependOn(Layer.CORE, Layer.FEATURE)

    fun sharedInfraDoesNotDependOnFeature(): ArchRule = layerDoesNotDependOn(Layer.SHARED_INFRA, Layer.FEATURE)

    private fun layerDoesNotDependOn(
        from: Layer,
        to: Layer,
    ): ArchRule =
        noClasses()
            .that(inLayer(from))
            .should()
            .dependOnClassesThat(inLayer(to))
            .allowEmptyShould(false)
            .because(
                "[N-CG-5LAGEN] laag ${from.name} (${from.label}) mag niet afhangen van laag ${to.name} (${to.label}). " +
                    "Verplaats de gedeelde code naar een laag die beide mogen gebruiken, of draai de afhankelijkheid om; " +
                    "pas niet de mapping of het filter aan om de fout te laten verdwijnen",
            )

    fun nothingDependsOnApp(): ArchRule =
        noClasses()
            .that(notInLayer(Layer.APP))
            .should()
            .dependOnClassesThat(inLayer(Layer.APP))
            .allowEmptyShould(false)
            .because(
                "[N-CG-5LAGEN] alleen app stelt de modules samen; laat gedeelde code niet van app afhangen " +
                    "maar verplaats die naar een lagere laag",
            )

    /**
     * Geen eigen coroutine-scope in productiecode: `GlobalScope`, `CoroutineScope(...)`, `MainScope()` en `runBlocking` verbreken de
     * Reactor Context, waardoor de tenant uit de aanroep valt. Gebruik de scope van de aanroeper of de Reactor-brug (`mono`, `awaitSingle`).
     */
    fun noNewCoroutineScopes(): ArchRule =
        noClasses()
            .should()
            .callMethodWhere(
                DescribedPredicate.describe("start a coroutine scope or block on a coroutine") { call: JavaCall<*> ->
                    val owner = call.targetOwner.name
                    (owner == "kotlinx.coroutines.CoroutineScopeKt" && call.name in setOf("CoroutineScope", "MainScope")) ||
                        (owner.startsWith("kotlinx.coroutines.BuildersKt") && call.name.startsWith("runBlocking"))
                },
            ).orShould()
            .dependOnClassesThat()
            .haveFullyQualifiedName("kotlinx.coroutines.GlobalScope")
            .allowEmptyShould(false)
            .because(
                "een eigen coroutine-scope draagt de Reactor Context niet mee, waardoor de tenant uit de aanroep valt; " +
                    "gebruik de scope van de aanroeper",
            )

    /**
     * Geen `java.util.Random`, `ThreadLocalRandom`, `SplittableRandom` of `Math.random()` in productiecode: ze zijn voorspelbaar. Alleen
     * `SecureRandom` voor alles wat een token, sleutel, nonce of ander geheim levert.
     */
    fun noPredictableRandom(): ArchRule =
        noClasses()
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName("java.util.Random")
            .orShould()
            .dependOnClassesThat()
            .haveFullyQualifiedName("java.util.concurrent.ThreadLocalRandom")
            .orShould()
            .dependOnClassesThat()
            .haveFullyQualifiedName("java.util.SplittableRandom")
            .orShould()
            .callMethodWhere(
                DescribedPredicate.describe("call Math.random or StrictMath.random") { call: JavaCall<*> ->
                    call.targetOwner.name in setOf("java.lang.Math", "java.lang.StrictMath") && call.name == "random"
                },
            ).allowEmptyShould(false)
            .because("een voorspelbare generator is onbruikbaar voor een token, sleutel of nonce; gebruik java.security.SecureRandom")

    /**
     * Geen `catch (Exception)` of `catch (Throwable)` in productiecode, behalve de klassen in [breedeCatchUitzonderingen] (klassenaam naar
     * reden; ook de binnenklassen `Naam$...` vallen eronder). Een brede catch verbergt een storing achter een waarde; vang het
     * specifieke type, of leg de reden vast waarom hier alles gevangen moet worden. `finally` telt niet mee.
     */
    fun noUnreviewedBroadCatch(): ArchRule = breedeCatch(breedeCatchUitzonderingen.keys)

    private fun breedeCatch(uitzonderingen: Set<String>): ArchRule =
        classes()
            .should(
                object : ArchCondition<JavaClass>("not catch Exception or Throwable") {
                    override fun check(
                        item: JavaClass,
                        events: ConditionEvents,
                    ) {
                        if (uitzonderingen.any { item.name == it || item.name.startsWith("$it$") }) return
                        item.codeUnits
                            .filter { unit -> unit.tryCatchBlocks.any { blok -> blok.caughtThrowables.any { it.name in BREDE_TYPEN } } }
                            .forEach { unit -> events.add(SimpleConditionEvent.violated(item, "${unit.fullName} catches Exception or Throwable")) }
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "een brede catch verbergt een storing achter een waarde; vang het specifieke type, of leg in " +
                    "ArchitectureRules.BREDE_CATCH_UITZONDERINGEN vast waarom hier alles gevangen moet worden",
            )

    /** De uitzonderingen die geen brede catch meer hebben (of geen klasse meer zijn) en dus uit de lijst moeten. */
    fun verouderdeCatchUitzonderingen(classes: JavaClasses): List<String> =
        breedeCatchUitzonderingen.keys.filter { ingang ->
            val inIngang = classes.that(DescribedPredicate.describe("belong to $ingang") { klasse: JavaClass -> klasse.name == ingang || klasse.name.startsWith("$ingang$") })
            inIngang.isEmpty() || !breedeCatch(emptySet()).evaluate(inIngang).hasViolation()
        }

    /** Slices per Gradle module (not per package), so modules sharing a package stay distinct. */
    fun cycleFree(): ArchRule {
        val assignment =
            object : SliceAssignment {
                override fun getIdentifierOf(javaClass: JavaClass): SliceIdentifier {
                    val mapping = mappingOf(javaClass)
                    return if (mapping != null && ModuleLayers.isCycleChecked(mapping)) {
                        SliceIdentifier.of(mapping.modules.first())
                    } else {
                        SliceIdentifier.ignore()
                    }
                }

                override fun getDescription() = "gradle modules"
            }
        return slices()
            .assignedFrom(assignment)
            .should()
            .beFreeOfCycles()
            .allowEmptyShould(false)
            .because(
                "[N-CG-5LAGEN] modules mogen elkaar niet wederzijds nodig hebben; breek de cyclus door gedeelde code " +
                    "naar een eigen module of een lagere laag te verplaatsen",
            )
    }

    /** Production classes under nl.nlportal that no mapping claims; they would escape every rule. */
    fun unmappedPackages(classes: JavaClasses): Set<String> =
        classes
            .filter { mappingOf(it) == null }
            .map { it.packageName }
            .toSortedSet()

    companion object {
        private val BREDE_TYPEN = setOf("java.lang.Exception", "java.lang.Throwable")

        /** Klassen met een brede catch die bewust blijft, met de reden. Een nieuwe ingang hoort bij een beoordeling, niet bij een haastige groene bouw. */
        val BREDE_CATCH_UITZONDERINGEN: Map<String, String> =
            mapOf(
                "nl.nlportal.afval.service.AfvalService" to
                    "toggle-evaluatie faalt naar uit (fail-to-off), CancellationException gaat eerst door, alleen de klassenaam in de log",
                "nl.nlportal.bff.JwkSetBron" to
                    "een mislukte JWKS-ophaal houdt de vorige set en probeert na de cooldown opnieuw; alleen de klassenaam in de log",
                "nl.nlportal.core.koppeling.ClientAssertion" to
                    "elke leesfout van het sleutelbestand wordt een vaste melding zonder oorzaak, zodat sleuteldetails niet lekken",
                "nl.nlportal.openproduct.service.OpenProductDmnService" to
                    "JsonPath gooit uiteenlopende runtime-fouten; de variabele blijft weg uit het DMN-verzoek (bekend en gelogd)",
                "nl.nlportal.payment.direct.service.DirectPaymentService" to
                    "logt per soort en gooit dezelfde fout opnieuw (throw ex): niets wordt ingeslikt",
                "nl.nlportal.zakenapi.service.ZakenApiService" to
                    "TODO P-17: logt en geeft een lege lijst terug, dus een stille lege lijst bij een bronfout; vervolgticket om dit te melden aan de gebruiker",
                "nl.nlportal.zgw.taak.web.rest.TaakDocumentResource" to
                    "een scanner die niet antwoordt is geen schone scan: de upload gaat niet door (fail-closed)",
            )
    }
}