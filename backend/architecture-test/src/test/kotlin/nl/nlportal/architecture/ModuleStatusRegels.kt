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
import com.tngtech.archunit.core.domain.JavaMethodCall
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes

/**
 * De regel voor de modulestatus (ADR 0030, principe P-16, ticket #1145): alleen core legt de uitkomst van een bronaanroep vast in
 * `ModuleStatusRegistry` (`KoppelingClient` en `KoppelingRegister`). Een module die `recordSuccess` of `recordFailure` zelf aanroept,
 * bepaalt zelf wat een storing is (bijvoorbeeld wel of niet een 4xx) en laat de status uit de pas lopen.
 *
 * @param corePackages de pakketten van core; daar mag alles.
 * @param ratchet klassen buiten core die nog `record*` aanroepen; een ingang is een volledige klassenaam (ook `Naam$...`) en een ingang
 * zonder overtreding is verouderd ([verouderd]).
 */
class ModuleStatusRegels(
    private val corePackages: Array<String> = arrayOf("nl.nlportal.core.."),
    private val ratchet: List<String> = emptyList(),
) {
    private fun hoortBij(
        klasse: JavaClass,
        ingang: String,
    ) = klasse.name == ingang || klasse.name.startsWith("$ingang$")

    private val buitenCore =
        DescribedPredicate.describe<JavaClass>("reside outside core") { klasse ->
            corePackages.none { pad ->
                val pakket = pad.removeSuffix("..")
                klasse.packageName == pakket || klasse.packageName.startsWith("$pakket.")
            }
        }

    private fun JavaMethodCall.legtStatusVast() = target.owner.name == MODULE_STATUS_REGISTRY && name.startsWith("record")

    private fun legtStatusVast(ratchet: List<String>): ArchRule =
        classes()
            .that(buitenCore)
            .should(
                object : ArchCondition<JavaClass>("not record the module status") {
                    override fun check(
                        item: JavaClass,
                        events: ConditionEvents,
                    ) {
                        if (ratchet.any { hoortBij(item, it) }) return
                        item.methodCallsFromSelf
                            .filter { it.legtStatusVast() }
                            .forEach { events.add(SimpleConditionEvent.violated(item, "${it.description} records the module status outside core")) }
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "de modulestatus volgt uit de uitkomst van een bronaanroep en die vertaalt core op één plek (KoppelingClient, ASVS 16.5.2); " +
                    "een module die hem zelf vastlegt, kiest een eigen definitie van 'storing'",
            )

    /** Geen aanroep van `ModuleStatusRegistry.record*` buiten core, behalve de klassen op de ratchet-lijst. */
    fun alleenCoreLegtStatusVast(): ArchRule = legtStatusVast(ratchet)

    /** De ratchet-ingangen die geen overtreding meer hebben (of geen klasse meer) en dus uit de lijst moeten. */
    fun verouderd(classes: JavaClasses): List<String> {
        val strikt = legtStatusVast(emptyList())
        return ratchet.filter { ingang ->
            val inIngang = classes.that(DescribedPredicate.describe("belong to $ingang") { klasse: JavaClass -> hoortBij(klasse, ingang) })
            inIngang.isEmpty() || !strikt.evaluate(inIngang).hasViolation()
        }
    }

    companion object {
        private const val MODULE_STATUS_REGISTRY = "nl.nlportal.core.modulestatus.ModuleStatusRegistry"

        /** Klassen buiten core die de status nog zelf vastleggen: geen meer sinds T2 (#1138) en T4 (#1140). Alleen korter worden. */
        val RATCHET: List<String> = emptyList()

        /** De regel voor de echte code. */
        val production = ModuleStatusRegels(ratchet = RATCHET)
    }
}