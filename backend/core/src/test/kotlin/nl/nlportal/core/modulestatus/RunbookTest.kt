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
package nl.nlportal.core.modulestatus

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

/** De logmeldingen verwijzen naar het runbook (#668); de pagina moet bestaan en elke foutcode en status noemen. */
class RunbookTest {
    private val pagina = Path.of("..", "..", "site", Runbook.PAGINA + ".md")

    @Test
    fun `de verwijzing noemt de pagina en de pagina bestaat in de documentatie`() {
        assertThat(Runbook.VERWIJZING).contains(Runbook.PAGINA)
        assertThat(Files.exists(pagina)).describedAs("runbookpagina $pagina").isTrue()
    }

    @Test
    fun `het runbook beschrijft elke oorzaakcode, modulestatus en foutcode`() {
        val tekst = Files.readString(pagina)
        val codes =
            Oorzaak.entries.map { it.name } +
                ModuleState.entries.map { it.name } +
                listOf(
                    "MODULE_NOT_AVAILABLE",
                    "ENDPOINT_NIET_GEREGISTREERD",
                    "KOPPELING_FOUT",
                    "MODULE_NIET_GECONFIGUREERD",
                    "TENANT_ONTBREEKT",
                    "GEEN_TOEGANG",
                    "UNAUTHENTICATED",
                    "ONBEKENDE_FOUT",
                )

        assertThat(codes.filterNot { it in tekst }).describedAs("codes die het runbook niet noemt").isEmpty()
    }
}