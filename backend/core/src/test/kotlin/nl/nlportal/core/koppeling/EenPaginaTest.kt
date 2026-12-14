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
package nl.nlportal.core.koppeling

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/*
 * Test van de helpers voor bewust één pagina lezen (#1191). De helpers geven de items van de pagina zelf terug,
 * ook als de bron een `next` meegeeft: die wordt niet gevolgd en leidt niet tot een fout.
 */
class EenPaginaTest {
    private val pagina = ResultPage(count = 5, next = "https://bron.example/zaken?page=2", results = listOf("a", "b"))

    @Test
    fun `gebruikerPagineert returns the items of the page and leaves next alone`() {
        assertThat(pagina.gebruikerPagineert()).containsExactly("a", "b")
    }

    @Test
    fun `bewustEerstePagina returns the items of the page and leaves next alone`() {
        assertThat(pagina.bewustEerstePagina()).containsExactly("a", "b")
    }

    @Test
    fun `an empty page gives an empty list`() {
        assertThat(ResultPage<String>(count = 0).bewustEerstePagina()).isEmpty()
    }
}