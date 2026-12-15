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

class NotNullAssertionScanTest {
    private fun regels(bron: String) = NotNullAssertionScan.scan("X.kt", bron).map { it.regel }

    @Test
    fun `finds a not-null assertion in code and reports its line`() {
        assertThat(regels("val a = 1\nval b = x!!.length\nval c = y!!\n")).containsExactly(2, 3)
    }

    @Test
    fun `ignores comments, kdoc and text literals`() {
        val bron =
            """
            // een !! in commentaar
            /* een !! in /* geneste */ !! commentaar */
            val a = "waarschuwing!! in tekst"
            val b = '!'
            val c = ${'"'}${'"'}${'"'}meer !!
            regels !! ${'"'}${'"'}${'"'}
            """.trimIndent()
        assertThat(regels(bron)).isEmpty()
    }

    @Test
    fun `finds a not-null assertion inside a string template`() {
        assertThat(regels("val a = \"waarde \${x!!.length} en {accolade} \${if (b) { y!! } else { 0 }}\"\nval ok = \"nog !! tekst\"")).containsExactly(1, 1)
    }

    @Test
    fun `does not confuse not-equals or a negation with an assertion`() {
        assertThat(regels("if (a != b && !c) {}\nval d = !e")).isEmpty()
    }

    @Test
    fun `an escaped quote does not end a text early`() {
        assertThat(regels("val a = \"een \\\" !! nog tekst\"\nval b = x!!")).containsExactly(2)
    }
}