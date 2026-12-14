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
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

/**
 * De regels voor het faalbeleid (ADR 0003, ticket #861): een bronfout wordt in core vertaald (`nietGevondenAlsNull`,
 * `lijstZonderMislukteBronnen`) of gaat door naar de foutafhandelaar; een service of client gooit geen HTTP-status maar een domeinfout
 * (`GeenToegangException`) of een `KoppelingException`.
 *
 * @param catchRatchet klassen buiten core die nog een `KoppelingException` vangen; de module-tickets maken de lijst leeg.
 * @param statusRatchet klassen in een `service`- of `client`-pakket die nog een `ResponseStatusException` gebruiken; idem.
 * Een ingang is een volledige klassenaam; ook de bijbehorende binnenklassen (`Naam$...`, zoals een suspend-lambda) vallen eronder.
 * Beide lijsten zijn een ratchet: een ingang zonder overtreding is verouderd en hoort eruit ([verouderd]).
 */
class FaalbeleidRegels(
    private val koppelingPackages: Array<String> = arrayOf("nl.nlportal.core.koppeling.."),
    private val catchRatchet: List<String> = emptyList(),
    private val statusRatchet: List<String> = emptyList(),
) {
    private fun hoortBij(
        klasse: JavaClass,
        ingang: String,
    ) = klasse.name == ingang || klasse.name.startsWith("$ingang$")

    private fun valtOnder(
        klasse: JavaClass,
        ratchet: List<String>,
    ) = ratchet.any { hoortBij(klasse, it) }

    private val buitenKoppeling =
        DescribedPredicate.describe<JavaClass>("reside outside the koppeling packages") { klasse ->
            koppelingPackages.none { pad ->
                val pakket = pad.removeSuffix("..")
                klasse.packageName == pakket || klasse.packageName.startsWith("$pakket.")
            }
        }

    private fun vangtKoppelingException(ratchet: List<String>): ArchRule =
        classes()
            .that(buitenKoppeling)
            .should(
                object : ArchCondition<JavaClass>("not catch a KoppelingException") {
                    override fun check(
                        item: JavaClass,
                        events: ConditionEvents,
                    ) {
                        if (valtOnder(item, ratchet)) return
                        item.codeUnits
                            .filter { unit -> unit.tryCatchBlocks.any { blok -> blok.caughtThrowables.any { it.name == KOPPELING_EXCEPTION } } }
                            .forEach { unit -> events.add(SimpleConditionEvent.violated(item, "${unit.fullName} catches a KoppelingException")) }
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "een bronfout gaat door naar de foutafhandelaar; alleen core vertaalt hem (nietGevondenAlsNull, lijstZonderMislukteBronnen). " +
                    "Een eigen catch maakt van een storing stilzwijgend een lege waarde",
            )

    private fun gebruiktResponseStatus(ratchet: List<String>): ArchRule =
        noClasses()
            .that()
            .resideInAnyPackage("..service..", "..client..")
            .and(DescribedPredicate.describe("are not on the ratchet list") { klasse: JavaClass -> !valtOnder(klasse, ratchet) })
            .should()
            .dependOnClassesThat()
            .haveFullyQualifiedName(RESPONSE_STATUS_EXCEPTION)
            .allowEmptyShould(false)
            .because("een service of client gooit een domeinfout of KoppelingException (bijvoorbeeld GeenToegangException); de vertaling naar een HTTP-status of GraphQL-code is aan de foutafhandelaar, en alleen de eigen sessie levert een 401 (ADR 0029, besluit 6)")

    /** Geen `catch` van `KoppelingException` buiten `core.koppeling`, behalve de klassen op de ratchet-lijst. */
    fun noCatchOfKoppelingException(): ArchRule = vangtKoppelingException(catchRatchet)

    /** Geen `ResponseStatusException` in een service of client, behalve de klassen op de ratchet-lijst. */
    fun noResponseStatusExceptionInServices(): ArchRule = gebruiktResponseStatus(statusRatchet)

    /** Alleen enums implementeren `BekendeFout`: een enum heeft per fout een vaste melding zonder persoonsgegevens of tekst van een bron. */
    fun alleenEnumsImplementerenBekendeFout(): ArchRule =
        classes()
            .that()
            .implement(BEKENDE_FOUT)
            .should()
            .beEnums()
            .allowEmptyShould(false)
            .because(
                "de foutafhandelaar stuurt de melding van een bekende fout rechtstreeks naar de browser; de vaste meldingen van een enum bevatten " +
                    "geen persoonsgegevens, terwijl een open implementatie brontekst of persoonsgegevens in de melding kan stoppen",
            )

    /** De ratchet-ingangen die geen overtreding meer hebben (of geen klasse meer) en dus uit de lijst moeten. */
    fun verouderd(classes: JavaClasses): List<String> {
        val strikCatch = vangtKoppelingException(emptyList())
        val strikStatus = gebruiktResponseStatus(emptyList())

        fun heeftOvertreding(
            regel: ArchRule,
            ingang: String,
        ): Boolean {
            val inIngang = classes.that(DescribedPredicate.describe("belong to $ingang") { klasse: JavaClass -> hoortBij(klasse, ingang) })
            return !inIngang.isEmpty() && regel.evaluate(inIngang).hasViolation()
        }
        return catchRatchet.filter { !heeftOvertreding(strikCatch, it) }.map { "catch: $it" } +
            statusRatchet.filter { !heeftOvertreding(strikStatus, it) }.map { "status: $it" }
    }

    companion object {
        private const val KOPPELING_EXCEPTION = "nl.nlportal.core.koppeling.KoppelingException"
        private const val RESPONSE_STATUS_EXCEPTION = "org.springframework.web.server.ResponseStatusException"
        private const val BEKENDE_FOUT = "nl.nlportal.core.fout.BekendeFout"

        /** De klassen die nog niet zijn gemigreerd; elk module-ticket haalt zijn klassen weg, de lijst mag alleen korter worden. */
        val CATCH_RATCHET: List<String> =
            listOf(
                // Blijft (#881): de mutatie heeft een eigen antwoordcontract (success=false met een vaste tekst, zonder bronfout of adres).
                "nl.nlportal.verificatie.service.VerificatieService",
                // Blijft (#881): vertaalt alleen een 404 van getObjectById naar ResponseStatusException (NOT_FOUND); de aanroepers (taak, berichten, openproduct) verwachten die.
                "nl.nlportal.zgw.objectenapi.client.ObjectsApiClient",
            )
        val STATUS_RATCHET: List<String> =
            listOf(
                "nl.nlportal.berichten.service.BerichtenService",
                "nl.nlportal.payment.direct.service.DirectPaymentService",
                // Blijft (#881): getObjectById vertaalt een 404 van de bron naar ResponseStatusException (NOT_FOUND), waar taak, berichten en openproduct op leunen; de regel dekt sinds #1141 ook `..client..`.
                "nl.nlportal.zgw.objectenapi.client.ObjectsApiClient",
                // Blijft (#863): een niet-gevonden taak (404 van ObjectsApiClient, of een object van een ander objecttype) en een niet-open taak zijn nog een ResponseStatusException; het gaat weg zodra objectenapi een domeinfout geeft.
                "nl.nlportal.zgw.taak.service.TaakService",
            )

        /** De regels voor de echte code. */
        val production = FaalbeleidRegels(catchRatchet = CATCH_RATCHET, statusRatchet = STATUS_RATCHET)
    }
}