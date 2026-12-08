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

import com.tngtech.archunit.core.domain.JavaClass
import com.tngtech.archunit.lang.ArchCondition
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.ConditionEvents
import com.tngtech.archunit.lang.SimpleConditionEvent
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes

/**
 * De regels voor bekende fouten (ticket #1041): de GraphQL-foutafhandelaar stuurt `ex.fout.melding` rechtstreeks naar de
 * browser. Dat is alleen veilig als elke [BekendeFout] een enum is met vaste teksten: een enum kan niet tijdens runtime
 * een tekst van een bron of persoonsgegevens in een melding stoppen, een gewone klasse of een object wel.
 *
 * @param bekendeFout de volledige klassenaam van de interface waar de regel op controleert; een bewijstest geeft de naam
 * van een eigen fixture-interface mee zodat de fixtures het echte type niet nodig hebben.
 */
class BekendeFoutRegels(
    private val bekendeFout: String = BEKENDE_FOUT,
) {
    /**
     * Alleen enums implementeren de interface van bekende fouten; een gewone klasse of een object wordt geweigerd. Een
     * enumitem met een eigen body telt mee als enum: de Kotlin-compiler maakt daarvan een subklasse met de naam van het item
     * (`AfvalFout$GEEN_ADRES`) die de vlag `ACC_ENUM` niet draagt, maar waarvan de bovenklasse de enum is.
     */
    fun alleenEnumsImplementerenBekendeFout(): ArchRule =
        classes()
            .that()
            .implement(bekendeFout)
            .and()
            .areNotInterfaces()
            .should(isEnumOfEnumitemMetBody)
            .allowEmptyShould(false)
            .because(
                "de GraphQL-foutafhandelaar stuurt ex.fout.melding rechtstreeks naar de browser; alleen een enum garandeert " +
                    "vaste teksten zonder persoonsgegevens of tekst van een bron",
            )

    private val isEnumOfEnumitemMetBody =
        object : ArchCondition<JavaClass>("be an enum, or an enum item with its own body") {
            override fun check(
                item: JavaClass,
                events: ConditionEvents,
            ) {
                val bovenklasseIsEnum = item.superclass.map { it is JavaClass && it.isEnum }.orElse(false)
                events.add(SimpleConditionEvent(item, item.isEnum || bovenklasseIsEnum, "${item.name} is an enum or an enum item with its own body"))
            }
        }

    companion object {
        private const val BEKENDE_FOUT = "nl.nlportal.core.fout.BekendeFout"

        /** De regels voor de echte code. */
        val production = BekendeFoutRegels()
    }
}