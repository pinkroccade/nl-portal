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

import com.tngtech.archunit.core.importer.ClassFileImporter
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** Bewijst dat elke pagineringsregel een overtreding vangt, een nette klasse laat staan en dat de ratchet klopt. */
class PagineringRegelsProofTest {
    private val base = "nl.nlportal.architecture.fixtures"
    private val core = arrayOf("$base.pagclean.core..")
    private val regels = PagineringRegels(corePackages = core)

    private fun violating() = ClassFileImporter().importPackages("$base.pagvio")

    private fun clean() = ClassFileImporter().importPackages("$base.pagclean")

    @Test
    fun `the ResultPage rule fails on a class named ResultPage and on a copy under another name`() {
        assertThatThrownBy { regels.geenEigenResultPage().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("pagvio.ResultPage")
            .hasMessageContaining("EigenKopie")
    }

    @Test
    fun `the ResultPage rule passes for core and for a module type that implements Pagina`() {
        regels.geenEigenResultPage().check(clean())
    }

    @Test
    fun `the next rule fails on a class that reads next of a ResultPage or of a Pagina`() {
        assertThatThrownBy { regels.nextAlleenInCore().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("LeestNext")
            .hasMessageContaining("volgendeVanPagina")
    }

    @Test
    fun `the next rule passes for core and for a class that does not read next`() {
        regels.nextAlleenInCore().check(clean())
    }

    @Test
    fun `the truncation rule fails on a class that reads the items of a BegrensdeLijst or of an Afgekapt list`() {
        assertThatThrownBy { regels.geenItemsVanAfgekapteLijst().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("LeestAfgekapt")
            .hasMessageContaining("itemsVanAfgekapt")
    }

    @Test
    fun `the truncation rule passes for core and for items read in the Volledig branch`() {
        regels.geenItemsVanAfgekapteLijst().check(clean())
    }

    @Test
    fun `the results rule fails on a class that reads results or items of a ResultPage directly`() {
        assertThatThrownBy { regels.resultsAlleenViaHelper().check(violating()) }
            .isInstanceOf(AssertionError::class.java)
            .hasMessageContaining("LeestResults")
            .hasMessageContaining("getResults")
            .hasMessageContaining("getItems")
    }

    @Test
    fun `the results rule passes for core and for a class that reads through the helper`() {
        regels.resultsAlleenViaHelper().check(clean())
    }

    @Test
    fun `a class on a ratchet list is exempt`() {
        val klasse = "$base.pagvio.OpDeRatchet"
        val ratchet = PagineringRegels(corePackages = core, nextRatchet = listOf(klasse, "$base.pagvio.LeestNext"), afgekaptRatchet = listOf(klasse, "$base.pagvio.LeestAfgekapt"))

        ratchet.nextAlleenInCore().check(violating())
        ratchet.geenItemsVanAfgekapteLijst().check(violating())
    }

    @Test
    fun `a results ratchet entry exempts the class and carries a reason`() {
        val ratchet =
            PagineringRegels(
                corePackages = core,
                resultsRatchet = mapOf("$base.pagvio.LeestResults" to "reden", "$base.pagvio.OpDeRatchet" to "reden"),
            )

        ratchet.resultsAlleenViaHelper().check(violating())
    }

    @Test
    fun `the ResultPage ratchet exempts the listed class`() {
        val ratchet = PagineringRegels(corePackages = core, resultPageRatchet = listOf("$base.pagvio.ResultPage", "$base.pagvio.EigenKopie"))

        ratchet.geenEigenResultPage().check(violating())
    }

    @Test
    fun `an entry without a violation or without a class is reported as stale`() {
        val ratchet =
            PagineringRegels(
                corePackages = core,
                resultPageRatchet = listOf("$base.pagvio.ResultPage", "$base.pagclean.Schoon"),
                nextRatchet = listOf("$base.pagvio.LeestNext", "$base.pagclean.Schoon", "$base.bestaat.niet.Meer"),
                afgekaptRatchet = listOf("$base.pagvio.LeestAfgekapt", "$base.pagclean.Schoon"),
                resultsRatchet = mapOf("$base.pagvio.LeestResults" to "reden", "$base.pagclean.Schoon" to "reden"),
            )
        val alles = ClassFileImporter().importPackages("$base.pagvio", "$base.pagclean")

        assertThat(ratchet.verouderd(alles))
            .containsExactlyInAnyOrder(
                "resultpage: $base.pagclean.Schoon",
                "next: $base.pagclean.Schoon",
                "next: $base.bestaat.niet.Meer",
                "afgekapt: $base.pagclean.Schoon",
                "results: $base.pagclean.Schoon",
            )
    }
}