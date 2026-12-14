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
 * De regels voor paginering in koppelingen (ADR 0029, principes P-16 en P-17, ticket #1145): de paginavorm, het volgen van `next` en de
 * limiet horen bij de pager in core (`KoppelingClient`). Een module kiest de pager en vertaalt de uitkomst; hij bouwt zelf geen paginavorm
 * of lus.
 *
 * @param corePackages de pakketten van core; daar mag alles.
 * @param resultPageRatchet klassen buiten core die een eigen `ResultPage` (of een kopie onder andere naam) zijn.
 * @param nextRatchet klassen buiten core die `next` van een `Pagina` lezen en dus een eigen lus kunnen bouwen.
 * @param afgekaptRatchet klassen buiten core die de items van een `BegrensdeLijst` lezen zonder te weten of hij afgekapt is
 * (P-17: een afgekapte lijst is geen volledige lijst).
 * Een ingang is een volledige klassenaam; ook de binnenklassen (`Naam$...`) vallen eronder. De lijsten zijn een ratchet: een ingang zonder
 * overtreding is verouderd en hoort eruit ([verouderd]).
 */
class PagineringRegels(
    private val corePackages: Array<String> = arrayOf("nl.nlportal.core.."),
    private val resultPageRatchet: List<String> = emptyList(),
    private val nextRatchet: List<String> = emptyList(),
    private val afgekaptRatchet: List<String> = emptyList(),
) {
    private fun hoortBij(
        klasse: JavaClass,
        ingang: String,
    ) = klasse.name == ingang || klasse.name.startsWith("$ingang$")

    private fun valtOnder(
        klasse: JavaClass,
        ratchet: List<String>,
    ) = ratchet.any { hoortBij(klasse, it) }

    private val buitenCore =
        DescribedPredicate.describe<JavaClass>("reside outside core") { klasse ->
            corePackages.none { pad ->
                val pakket = pad.removeSuffix("..")
                klasse.packageName == pakket || klasse.packageName.startsWith("$pakket.")
            }
        }

    private fun isPaginaVorm(klasse: JavaClass): Boolean {
        val methoden = klasse.methods.map { it.name }.toSet()
        return klasse.simpleName == RESULT_PAGE || methoden.containsAll(PAGINA_VORM)
    }

    private fun eigenResultPage(ratchet: List<String>): ArchRule =
        classes()
            .that(buitenCore)
            .should(
                object : ArchCondition<JavaClass>("not be an own ResultPage") {
                    override fun check(
                        item: JavaClass,
                        events: ConditionEvents,
                    ) {
                        if (!valtOnder(item, ratchet) && isPaginaVorm(item)) {
                            events.add(SimpleConditionEvent.violated(item, "${item.name} is an own ResultPage (a class named ResultPage, or one with count, next, previous and results)"))
                        }
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "de paginavorm van de ZGW-bronnen is er één, in core (ADR 0029, besluit 7); een kopie loopt uit de pas met het gedrag van de pager " +
                    "(limiet, 404 op de eerste pagina, host-binding van next)",
            )

    private fun leestNext(ratchet: List<String>): ArchRule =
        classes()
            .that(buitenCore)
            .should(
                object : ArchCondition<JavaClass>("not read next of a Pagina") {
                    override fun check(
                        item: JavaClass,
                        events: ConditionEvents,
                    ) {
                        if (valtOnder(item, ratchet)) return
                        item.methodCallsFromSelf
                            .filter { it.isNextVanPagina() }
                            .forEach { events.add(SimpleConditionEvent.violated(item, "${it.description} reads next of a Pagina outside core")) }
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "next volgen is de pager (pagesTotGrens, volledigOfFout): die houdt de limiet bij, vangt een 404 op de eerste pagina af en volgt " +
                    "alleen een next binnen de basis-URL van de koppeling. Een module die next zelf leest, bouwt een eigen lus (P-16)",
            )

    private fun leestItemsVanAfgekapteLijst(ratchet: List<String>): ArchRule =
        classes()
            .that(buitenCore)
            .should(
                object : ArchCondition<JavaClass>("not read the items of a BegrensdeLijst that may be truncated") {
                    override fun check(
                        item: JavaClass,
                        events: ConditionEvents,
                    ) {
                        if (valtOnder(item, ratchet)) return
                        item.methodCallsFromSelf
                            .filter { it.isItemsVanMogelijkAfgekapteLijst() }
                            .forEach { events.add(SimpleConditionEvent.violated(item, "${it.description} reads items of a BegrensdeLijst without telling Volledig from Afgekapt")) }
                    }
                },
            ).allowEmptyShould(false)
            .because(
                "een afgekapte lijst is nooit een volledige lijst (P-17): de inwoner krijgt een fout (volledigOfFout) of de gegevens met een " +
                    "onvolledig-veld; de items lees je alleen in een when-tak op Volledig",
            )

    /**
     * Een implementatie van `next` (een override, of de door Kotlin gegenereerde delegatie naar een standaardgetter van een interface) leest
     * niet: alleen een aanroeper die `next` gebruikt is een overtreding.
     */
    private fun JavaMethodCall.isNextVanPagina() = name == GET_NEXT && target.owner.isAssignableTo(PAGINA) && origin.name != GET_NEXT && !origin.name.startsWith("access\$getNext")

    private fun JavaMethodCall.isItemsVanMogelijkAfgekapteLijst() = name == GET_ITEMS && target.owner.name in setOf(BEGRENSDE_LIJST, AFGEKAPT)

    /** Geen klasse buiten core die zelf een `ResultPage` is: een klasse met die naam, of een kopie onder een andere naam. */
    fun geenEigenResultPage(): ArchRule = eigenResultPage(resultPageRatchet)

    /** Geen klasse buiten core die `next` van een `Pagina` leest: next volgen is aan de pager. */
    fun nextAlleenInCore(): ArchRule = leestNext(nextRatchet)

    /** Geen klasse buiten core die de items van een `BegrensdeLijst` of `Afgekapt` leest: alleen `Volledig.items` en `volledigOfFout`. */
    fun geenItemsVanAfgekapteLijst(): ArchRule = leestItemsVanAfgekapteLijst(afgekaptRatchet)

    /** De ratchet-ingangen die geen overtreding meer hebben (of geen klasse meer) en dus uit de lijst moeten. */
    fun verouderd(classes: JavaClasses): List<String> {
        fun heeftOvertreding(
            regel: ArchRule,
            ingang: String,
        ): Boolean {
            val inIngang = classes.that(DescribedPredicate.describe("belong to $ingang") { klasse: JavaClass -> hoortBij(klasse, ingang) })
            return !inIngang.isEmpty() && regel.evaluate(inIngang).hasViolation()
        }
        val strikResultPage = eigenResultPage(emptyList())
        val strikNext = leestNext(emptyList())
        val strikAfgekapt = leestItemsVanAfgekapteLijst(emptyList())
        return resultPageRatchet.filter { !heeftOvertreding(strikResultPage, it) }.map { "resultpage: $it" } +
            nextRatchet.filter { !heeftOvertreding(strikNext, it) }.map { "next: $it" } +
            afgekaptRatchet.filter { !heeftOvertreding(strikAfgekapt, it) }.map { "afgekapt: $it" }
    }

    companion object {
        private const val RESULT_PAGE = "ResultPage"
        private const val PAGINA = "nl.nlportal.core.koppeling.Pagina"
        private const val BEGRENSDE_LIJST = "nl.nlportal.core.koppeling.BegrensdeLijst"
        private const val AFGEKAPT = "nl.nlportal.core.koppeling.BegrensdeLijst\$Afgekapt"
        private const val GET_NEXT = "getNext"
        private const val GET_ITEMS = "getItems"
        private val PAGINA_VORM = setOf("getCount", "getNext", "getPrevious", "getResults")

        /** Klassen met een eigen paginavorm; core heeft de enige. Alleen korter worden. */
        val RESULT_PAGE_RATCHET: List<String> = emptyList()

        /** Klassen die `next` zelf lezen. Alleen korter worden. */
        val NEXT_RATCHET: List<String> = emptyList()

        /**
         * Klassen die items van een mogelijk afgekapte lijst als volledige lijst gebruiken.
         * Blijft tot #1142 (T6): catalogi en besluiten lezen `getPagesTotGrens(...).items` en melden een afkapping alleen in de log.
         */
        val AFGEKAPT_RATCHET: List<String> =
            listOf(
                "nl.nlportal.besluiten.client.BesluitenApiClient",
                "nl.nlportal.catalogiapi.client.CatalogiApiClient",
            )

        /** De regels voor de echte code. */
        val production = PagineringRegels(resultPageRatchet = RESULT_PAGE_RATCHET, nextRatchet = NEXT_RATCHET, afgekaptRatchet = AFGEKAPT_RATCHET)
    }
}