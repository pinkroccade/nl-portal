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
import com.tngtech.archunit.core.domain.JavaClasses
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/**
 * Bewijst dat elke regel het foute patroon vangt en de schone fixture laat staan. Een overtredende fixture wordt steeds samen met de
 * schone fixture geïmporteerd, zodat ook de regels die de fixture niet schendt een niet-lege verzameling handlers onderzoeken.
 */
class AuthenticatieParameterRegelsProofTest {
    private val base = "nl.nlportal.architecture.fixtures"
    private val regels = AuthenticatieParameterRegels()

    /** De schone fixture plus de genoemde overtredende fixtures. */
    private fun klassen(vararg pakketten: String): JavaClasses = ClassFileImporter().importPackages("$base.authparamclean", *pakketten)

    private fun clean(): JavaClasses = klassen()

    private fun assertFaalt(
        regel: () -> Unit,
        klassenaam: String,
    ) {
        assertThatThrownBy { regel() }.isInstanceOf(AssertionError::class.java).hasMessageContaining(klassenaam)
    }

    private fun assertFaaltNiet(regel: () -> Unit) {
        assertThatCode { regel() }.doesNotThrowAnyException()
    }

    @Test
    fun `a query without PortalAuthentication fails`() {
        val klassen = klassen("$base.authparamvio.queryzonder")
        assertFaalt({ regels.rootHandlersOntvangenDeIdentiteit().check(klassen) }, "ZonderIdentiteitQuery")
        assertFaaltNiet { regels.publiekePadenOntvangenGeenIdentiteit().check(klassen) }
        assertFaaltNiet { regels.genesteVeldenZonderIdentiteitKrijgenGeenArgument().check(klassen) }
    }

    @Test
    fun `a mutation without PortalAuthentication fails`() {
        val klassen = klassen("$base.authparamvio.mutationzonder")
        assertFaalt({ regels.rootHandlersOntvangenDeIdentiteit().check(klassen) }, "ZonderIdentiteitMutatie")
        assertFaaltNiet { regels.publiekePadenOntvangenGeenIdentiteit().check(klassen) }
    }

    @Test
    fun `a REST handler outside the public path without PortalAuthentication fails`() {
        val klassen = klassen("$base.authparamvio.restzonder")
        assertFaalt({ regels.rootHandlersOntvangenDeIdentiteit().check(klassen) }, "ZonderIdentiteitRestController")
        assertFaaltNiet { regels.publiekePadenOntvangenGeenIdentiteit().check(klassen) }
    }

    @Test
    fun `a REST handler below the public path with PortalAuthentication fails`() {
        val klassen = klassen("$base.authparamvio.restpubliekmetidentiteit")
        assertFaalt({ regels.publiekePadenOntvangenGeenIdentiteit().check(klassen) }, "PubliekMetIdentiteitController")
        assertFaaltNiet { regels.rootHandlersOntvangenDeIdentiteit().check(klassen) }
    }

    @Test
    fun `a SchemaMapping with an Argument but without PortalAuthentication fails`() {
        val klassen = klassen("$base.authparamvio.genestmetargument")
        assertFaalt({ regels.genesteVeldenZonderIdentiteitKrijgenGeenArgument().check(klassen) }, "GenestVeldMetArgument")
        assertFaaltNiet { regels.rootHandlersOntvangenDeIdentiteit().check(klassen) }
        assertFaaltNiet { regels.publiekePadenOntvangenGeenIdentiteit().check(klassen) }
    }

    @Test
    fun `a clean module passes all three rules`() {
        regels.rootHandlersOntvangenDeIdentiteit().check(clean())
        regels.publiekePadenOntvangenGeenIdentiteit().check(clean())
        regels.genesteVeldenZonderIdentiteitKrijgenGeenArgument().check(clean())
    }

    @Test
    fun `an allowlist entry admits a query without the identity while another query still fails`() {
        val toegestaan = PubliekeOperatie("openbareQuery", "anoniem raadpleegbaar", "#213")
        val klassen = klassen("$base.authparamvio.queryzonder")

        AuthenticatieParameterRegels(allowlist = listOf(toegestaan)).rootHandlersOntvangenDeIdentiteit().check(klassen)
        assertFaalt({ regels.rootHandlersOntvangenDeIdentiteit().check(klassen) }, "ZonderIdentiteitQuery")

        // De vermelding dekt alleen de genoemde operatie, niet de andere operaties zonder identiteit.
        val metMutatie = klassen("$base.authparamvio.queryzonder", "$base.authparamvio.mutationzonder")
        assertFaalt(
            { AuthenticatieParameterRegels(allowlist = listOf(toegestaan)).rootHandlersOntvangenDeIdentiteit().check(metMutatie) },
            "ZonderIdentiteitMutatie",
        )
    }

    @Test
    fun `an allowlist entry for an operation that does not exist or now receives the identity is reported as stale`() {
        val klassen = klassen("$base.authparamvio.queryzonder")
        val bestaatNiet = PubliekeOperatie("bestaatNiet", "reden", "#1")
        val heeftInmiddelsIdentiteit = PubliekeOperatie("zaken", "reden", "#2")
        val nogNodig = PubliekeOperatie("openbareQuery", "reden", "#3")

        val verouderd = AuthenticatieParameterRegels(listOf(bestaatNiet, heeftInmiddelsIdentiteit, nogNodig)).verouderdeVermeldingen(klassen)

        assertThat(verouderd).containsExactly(bestaatNiet, heeftInmiddelsIdentiteit)
    }

    @Test
    fun `an entry without operation, reason or ticket is refused`() {
        assertThatThrownBy { PubliekeOperatie(" ", "reden", "#1") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { PubliekeOperatie("openbaar", " ", "#1") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { PubliekeOperatie("openbaar", "reden", "") }.isInstanceOf(IllegalArgumentException::class.java)
    }
}