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

import nl.nlportal.core.modulegate.ModuleFlag
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Bewijst dat de bronnencontrole een vergeten bron, een dode bron en een niet te herleiden argument vangt, en een goede koppeling laat staan. */
class KoppelingBronnenProofTest {
    private val goed =
        mapOf(
            "KvkService.kt" to
                """
                class KvkService(private val register: KoppelingRegister) {
                    suspend fun x() = register.current(KOPPELING).get<Any>("/x")
                    companion object { const val KOPPELING = "kvk" }
                }
                """.trimIndent(),
            "ZakenApiClient.kt" to
                """
                class ZakenApiClient(private val register: KoppelingRegister) {
                    private suspend fun koppeling() = register
                        .current(
                            Tenant.NAAM, MODULE)
                    companion object { const val MODULE = "zakenapi" }
                }
                object Tenant { const val NAAM = "zaken" }
                """.trimIndent(),
        )
    private val flags = listOf(ModuleFlag("kvk", bronnen = setOf("kvk")), ModuleFlag("zaken", bronnen = setOf("zaken")))

    @Test
    fun `the scan resolves local, qualified and literal first arguments and ignores comments and other current calls`() {
        val bronnen =
            goed +
                mapOf(
                    "Overig.kt" to
                        """
                        // register.current(NERGENS)
                        /** zie KoppelingRegister.current(module, koppeling) */
                        class Overig(private val register: KoppelingRegister) {
                            fun a() = TenantContext.current()
                            suspend fun b() = register.current("letterlijk")
                        }
                        """.trimIndent(),
                )

        assertThat(KoppelingBronnen.aanroepen(bronnen).map { it.module }).containsExactlyInAnyOrder("kvk", "zaken", "letterlijk")
    }

    @Test
    fun `a correct set has no violations`() {
        assertThat(KoppelingBronnen.overtredingen(KoppelingBronnen.aanroepen(goed), flags)).isEmpty()
    }

    @Test
    fun `a module name that records a status but is in no module flag is reported`() {
        val bronnen = goed + ("Nieuw.kt" to "class Nieuw(private val register: KoppelingRegister) { suspend fun a() = register.current(\"nieuw\") }")

        assertThat(KoppelingBronnen.overtredingen(KoppelingBronnen.aanroepen(bronnen), flags))
            .singleElement()
            .asString()
            .contains("'nieuw'")
            .contains("Nieuw.kt")
    }

    @Test
    fun `a source in a module flag that nothing records is reported`() {
        val metDood = flags + ModuleFlag("spook", bronnen = setOf("spookapi"))

        assertThat(KoppelingBronnen.overtredingen(KoppelingBronnen.aanroepen(goed), metDood))
            .singleElement()
            .asString()
            .contains("'spook'")
            .contains("'spookapi'")
    }

    @Test
    fun `a first argument that cannot be resolved is a violation`() {
        val bronnen = goed + ("Dyn.kt" to "class Dyn(private val register: KoppelingRegister) { suspend fun a(naam: String) = register.current(naam) }")

        assertThat(KoppelingBronnen.overtredingen(KoppelingBronnen.aanroepen(bronnen), flags)).singleElement().asString().contains("niet tot een modulenaam te herleiden")
    }

    @Test
    fun `a name on the exception list passes, and a stale entry is reported`() {
        val bronnen = goed + ("Los.kt" to "class Los(private val register: KoppelingRegister) { suspend fun a() = register.current(\"los\") }")
        val aanroepen = KoppelingBronnen.aanroepen(bronnen)

        assertThat(KoppelingBronnen.overtredingen(aanroepen, flags, mapOf("los" to "reden"))).isEmpty()
        assertThat(KoppelingBronnen.overtredingen(aanroepen, flags + ModuleFlag("los", bronnen = setOf("los")), mapOf("los" to "reden"))).singleElement().asString().contains("'los'")
        assertThat(KoppelingBronnen.overtredingen(KoppelingBronnen.aanroepen(goed), flags, mapOf("weg" to "reden"))).singleElement().asString().contains("'weg'")
    }
}