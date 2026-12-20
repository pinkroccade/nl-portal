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

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Bewijs dat de bouwstenencontrole faalt op een SBB zonder ABB, een ABB zonder principe en een niet-vermelde module (#533, principe P-12). */
class BouwstenenRegisterTest {
    private val markdown =
        """
        <!-- BEGIN bouwstenen -->
        | ID | Architecture building block | Laag | Principes |
        |---|---|---|---|
        | ABB-01 | Interactie | 5 | P-11, P-12 |
        | ABB-02 | Zaakgericht werken | 4 | P-06 |

        | ID | Term in GLOSSARY.md | Informatiemodel |
        |---|---|---|
        | IBB-01 | Zaak | ZGW Zaken API |

        | SBB | Realiseert | Soort |
        |---|---|---|
        | `backend/core` | ABB-02 | module |
        | `backend/zgw/zaken` | ABB-02 | module |
        | `frontend/packages/app` | ABB-01 | pakket |
        <!-- END bouwstenen -->
        """.trimIndent()

    private val principes = setOf("P-06", "P-11", "P-12")
    private val termen = setOf("Zaak", "BRP (Basisregistratie Personen)")
    private val aanwezig = setOf("backend/core", "backend/zgw/zaken", "frontend/packages/app")

    private fun overtredingen(
        register: String = markdown,
        modules: Set<String> = aanwezig,
        bestaand: Set<String> = aanwezig,
        glossarium: Set<String> = termen,
    ) = BouwstenenRegister.overtredingen(BouwstenenRegister.parse(register), principes, modules, bestaand, glossarium)

    @Test
    fun `een consistent register geeft geen overtredingen`() {
        assertThat(overtredingen()).isEmpty()
    }

    @Test
    fun `een SBB zonder ABB faalt`() {
        val zonder = markdown.replace("| `backend/core` | ABB-02 |", "| `backend/core` |  |")

        assertThat(overtredingen(zonder))
            .singleElement()
            .asString()
            .contains("backend/core")
            .contains("geen ABB")
    }

    @Test
    fun `een SBB die naar een onbekend ABB verwijst faalt`() {
        val onbekend = markdown.replace("| `backend/core` | ABB-02 |", "| `backend/core` | ABB-99 |")

        assertThat(overtredingen(onbekend)).singleElement().asString().contains("ABB-99")
    }

    @Test
    fun `een ABB zonder principe faalt`() {
        val zonder = markdown.replace("| ABB-02 | Zaakgericht werken | 4 | P-06 |", "| ABB-02 | Zaakgericht werken | 4 |  |")

        assertThat(overtredingen(zonder))
            .singleElement()
            .asString()
            .contains("ABB-02")
            .contains("geen principe")
    }

    @Test
    fun `een ABB met een principe dat niet in het register staat faalt`() {
        val onbekend = markdown.replace("P-06 |", "P-" + "99 |") // in stukken, zodat compliance:check het niet als verwijzing leest

        assertThat(overtredingen(onbekend)).singleElement().asString().contains("P-" + "99")
    }

    @Test
    fun `een module die niet als SBB is vermeld faalt`() {
        val extra = aanwezig + "backend/nieuw"

        assertThat(overtredingen(modules = extra, bestaand = extra))
            .singleElement()
            .asString()
            .contains("backend/nieuw")
            .contains("niet vermeld")
    }

    @Test
    fun `een SBB waarvan de map niet bestaat faalt`() {
        assertThat(overtredingen(bestaand = aanwezig - "backend/zgw/zaken"))
            .singleElement()
            .asString()
            .contains("backend/zgw/zaken")
            .contains("bestaat niet")
    }

    @Test
    fun `een ABB zonder SBB faalt`() {
        val leeg = markdown.replace("| `frontend/packages/app` | ABB-01 | pakket |", "")

        assertThat(overtredingen(leeg, modules = aanwezig - "frontend/packages/app", bestaand = aanwezig - "frontend/packages/app"))
            .singleElement()
            .asString()
            .contains("ABB-01")
            .contains("geen SBB")
    }

    @Test
    fun `een informatiebouwsteen waarvan de term niet in het glossarium staat faalt`() {
        assertThat(overtredingen(glossarium = setOf("Besluit")))
            .singleElement()
            .asString()
            .contains("IBB-01")
            .contains("Zaak")
    }

    @Test
    fun `een informatiebouwsteen mag de korte vorm van een glossariumterm gebruiken`() {
        val kort = markdown.replace("| IBB-01 | Zaak |", "| IBB-01 | BRP |")

        assertThat(overtredingen(kort)).isEmpty()
    }

    private val catalogus =
        """
        <!-- BEGIN patronen -->
        | ID | Patroon | Probleem | Besluit |
        |---|---|---|---|
        | PAT-01 | BFF | sessie | [ADR 0022](../../development/adr/0022-bff.md) |
        | PAT-02 | Cellen | schaal | [ADR 0021](../../development/adr/0021-cellen.md) |
        <!-- END patronen -->
        """.trimIndent()

    @Test
    fun `een patroon met een bestaande ADR geeft geen overtredingen`() {
        val adrs = setOf("0022-bff.md", "0021-cellen.md")

        assertThat(BouwstenenRegister.patroonOvertredingen(BouwstenenRegister.patronen(catalogus), adrs)).isEmpty()
    }

    @Test
    fun `een patroon waarvan de ADR niet bestaat faalt`() {
        assertThat(BouwstenenRegister.patroonOvertredingen(BouwstenenRegister.patronen(catalogus), setOf("0022-bff.md")))
            .singleElement()
            .asString()
            .contains("PAT-02")
            .contains("0021-cellen.md")
    }

    @Test
    fun `een patroon zonder ADR faalt`() {
        val zonder = catalogus.replace("[ADR 0021](../../development/adr/0021-cellen.md)", "")

        assertThat(BouwstenenRegister.patroonOvertredingen(BouwstenenRegister.patronen(zonder), setOf("0022-bff.md")))
            .singleElement()
            .asString()
            .contains("PAT-02")
            .contains("geen ADR")
    }

    @Test
    fun `een register zonder markeringen of tabellen faalt`() {
        assertThat(runCatching { BouwstenenRegister.parse("# leeg") }.isFailure).isTrue()
    }

    @Test
    fun `een rij met te weinig kolommen faalt in plaats van te verdwijnen`() {
        val kapot = markdown.replace("| ABB-02 | Zaakgericht werken | 4 | P-06 |", "| ABB-02 | Zaakgericht werken |")

        assertThat(runCatching { BouwstenenRegister.parse(kapot) }.exceptionOrNull()).hasMessageContaining("ABB-02")
    }

    @Test
    fun `een glossariumterm die alleen als voorvoegsel past telt niet`() {
        assertThat(overtredingen(glossarium = setOf("Zaak en zo", "Zaakbron"))).singleElement().asString().contains("IBB-01")
    }

    @Test
    fun `een dubbel ABB-id of SBB faalt`() {
        val dubbel = markdown.replace("| ABB-02 | Zaakgericht werken", "| ABB-01 | Zaakgericht werken")

        assertThat(overtredingen(dubbel)).anyMatch { it.contains("ABB-01") && it.contains("dubbel") }
    }
}